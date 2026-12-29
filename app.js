'use strict';
/* ---------- ฐานข้อมูลในเครื่อง (IndexedDB) ---------- */
let db;
const openDB = () => new Promise((ok, no) => {
  const r = indexedDB.open('money', 1);
  r.onupgradeneeded = () => ['tx', 'rec', 'cat', 'img', 'kv'].forEach(s => r.result.createObjectStore(s, { keyPath: 'id' }));
  r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error);
});
const all = s => new Promise((ok, no) => { const r = db.transaction(s).objectStore(s).getAll(); r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error); });
const get = (s, id) => new Promise((ok, no) => { const r = db.transaction(s).objectStore(s).get(id); r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error); });
// ops: [store, 'put'|'delete'|'clear', value]  เขียนพร้อมกันทั้งชุด สำเร็จหมดหรือไม่เขียนเลย
const write = ops => new Promise((ok, no) => {
  if (!ops.length) return ok();
  const t = db.transaction([...new Set(ops.map(o => o[0]))], 'readwrite');
  ops.forEach(([s, op, v]) => op === 'clear' ? t.objectStore(s).clear() : t.objectStore(s)[op](v));
  t.oncomplete = ok; t.onerror = t.onabort = () => no(t.error);
});

/* ---------- ตัวช่วย ---------- */
const $ = (s, el = document) => el.querySelector(s);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => `&#${c.charCodeAt()};`);
const p2 = n => String(n).padStart(2, '0');
const isoOf = d => `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`;
const dOf = s => new Date(s + 'T12:00');
const addDays = (s, n) => { const d = dOf(s); d.setDate(d.getDate() + n); return isoOf(d); };
const addMonths = (m, n) => { const d = new Date(+m.slice(0, 4), +m.slice(5) - 1 + n, 1, 12); return isoOf(d).slice(0, 7); };
const today = () => isoOf(new Date());
const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
const r2 = n => Math.round(n * 100) / 100;
const baht = n => r2(n).toLocaleString('en-US', { minimumFractionDigits: r2(n) % 1 ? 2 : 0, maximumFractionDigits: 2 });
const thDate = (s, o = { weekday: 'short', day: 'numeric', month: 'short', year: '2-digit' }) => dOf(s).toLocaleDateString('th-TH', o);
const thMonth = m => dOf(m + '-01').toLocaleDateString('th-TH', { month: 'long', year: 'numeric' });
const DAYS = ['อา', 'จ', 'อ', 'พ', 'พฤ', 'ศ', 'ส'];
const TYPES = { expense: 'รายจ่าย', income: 'รายรับ', transfer: 'ย้ายเงิน' };
const sum = (list, type) => r2(list.reduce((a, t) => a + (t.type === type ? t.amount : 0), 0));
let toastT;
const toast = m => { const e = $('#toast'); e.textContent = m; e.classList.add('show'); clearTimeout(toastT); toastT = setTimeout(() => e.classList.remove('show'), 2600); };

/* ---------- สถานะ ---------- */
const S = { tx: [], rec: [], cat: [], kv: {}, tab: 'day', day: today(), month: today().slice(0, 7), seenToday: today() };
const DEFAULT_CATS = [
  ['food', '🍚', 'อาหาร'], ['travel', '🚆', 'เดินทาง'], ['shop', '🛍️', 'ของใช้'], ['bill', '🧾', 'บิล/ค่าบ้าน'],
  ['health', '💊', 'สุขภาพ'], ['fun', '🎬', 'บันเทิง'], ['family', '👪', 'ครอบครัว'], ['other', '📦', 'อื่นๆ'],
  ['salary', '💼', 'เงินเดือน', 'income'], ['extra', '💰', 'รายได้อื่น', 'income'],
].map(([id, icon, name, type = 'expense'], i) => ({ id, icon, name, type, order: i }));
const catOf = id => S.cat.find(c => c.id === id) || { icon: '❔', name: 'ไม่ระบุหมวด' };
const catsFor = type => S.cat.filter(c => c.type === type).sort((a, b) => a.order - b.order);
const kvSet = (id, v) => { S.kv[id] = v; return write([['kv', 'put', { id, v }]]); };

async function load() {
  [S.tx, S.rec, S.cat] = await Promise.all([all('tx'), all('rec'), all('cat')]);
  S.kv = Object.fromEntries((await all('kv')).map(x => [x.id, x.v]));
}

/* ---------- รายการประจำ: เติมให้ครบถึงวันนี้ ---------- */
function dueRecurring(recs, now) {
  const ops = []; let n = 0;
  for (const r of recs) {
    if (!r.active || r.last >= now) continue;
    for (let d = addDays(r.last, 1); d <= now; d = addDays(d, 1)) {
      if (!r.days.includes(dOf(d).getDay())) continue;
      ops.push(['tx', 'put', { id: `rec-${r.id}-${d}`, type: r.type, amount: r.amount, cat: r.cat, payee: r.name, note: '', date: d, time: '', source: 'rec', recId: r.id }]); n++;
    }
    ops.push(['rec', 'put', { ...r, last: now }]);
  }
  return { ops, n };
}
async function runRecurring() {
  const { ops, n } = dueRecurring(S.rec, today());
  if (!ops.length) return;
  await write(ops); await load();
  if (n) toast(`ลงรายการประจำให้แล้ว ${n} รายการ`);
}

/* ---------- เดาหมวดจากผู้รับ ---------- */
const HINTS = [[/BTS|MRT|BEM|GRAB|BOLT|PTT|ปตท|บางจาก|ทางด่วน/i, 'travel'], [/7-?ELEVEN|CP ?ALL|LOTUS|BIG ?C|MAKRO|SHOPEE|LAZADA/i, 'shop'],
  [/การไฟฟ้า|การประปา|AIS|TRUE|DTAC|MEA|PEA|MWA|PWA/i, 'bill'], [/อาหาร|ข้าว|ก๋วยเตี๋ยว|กาแฟ|CAFE|COFFEE|FOOD/i, 'food'], [/ยา|คลินิก|โรงพยาบาล/i, 'health']];
function guessCat(payee, type) {
  if (type === 'transfer') return '';
  const known = (S.kv.payees || {})[type + '|' + Slip.norm(payee)];
  if (known && S.cat.some(c => c.id === known)) return known;
  const id = type === 'income' ? 'salary' : (HINTS.find(([re]) => re.test(payee)) || [])[1] || 'other';
  return S.cat.some(c => c.id === id) ? id : (catsFor(type)[0] || {}).id || '';
}
function learnOps(list) {
  const p = { ...(S.kv.payees || {}) };
  list.forEach(t => { const k = Slip.norm(t.payee); if (k && t.cat) p[t.type + '|' + k] = t.cat; });
  S.kv.payees = p; return [['kv', 'put', { id: 'payees', v: p }]];
}
const findDup = t => S.tx.find(x => x.source === 'slip' &&
  (t.ref && x.ref ? x.ref === t.ref : t.time && x.time === t.time && x.date === t.date && x.amount === t.amount));

/* ---------- หน้าจอ ---------- */
function txRow(t) {
  const c = catOf(t.cat), sign = { expense: '−', income: '+', transfer: '' }[t.type];
  const sub = [t.type === 'transfer' ? 'ย้ายเงิน (ไม่นับยอด)' : c.name, t.time, { slip: 'สลิป', rec: 'ประจำ' }[t.source]].filter(Boolean).join(' · ');
  return `<button class="row" data-act="edit" data-id="${esc(t.id)}"><span class="ic">${t.type === 'transfer' ? '🔁' : esc(c.icon)}</span>
    <span class="tx"><span>${esc(t.payee || t.note || c.name)}</span><span class="dim">${esc(sub)}</span></span>
    <b class="num ${{ expense: 'out', income: 'in' }[t.type] || 'dim'}">${sign}${baht(t.amount)}</b></button>`;
}
function viewDay() {
  const list = S.tx.filter(t => t.date === S.day).sort((a, b) => (b.time || '').localeCompare(a.time || '') || b.id.localeCompare(a.id));
  const m = S.tx.filter(t => t.date.startsWith(S.day.slice(0, 7))), inc = sum(m, 'income'), out = sum(m, 'expense'), isT = S.day === today();
  const old = S.tx.length >= 20 && (!S.kv.lastBackup || S.kv.lastBackup < addDays(today(), -30));
  return `<div class="pager"><button data-act="day" data-n="-1" aria-label="วันก่อนหน้า">‹</button>
    <label>${isT ? 'วันนี้ ' : ''}${thDate(S.day)}<input type="date" data-pick="day" value="${S.day}" max="${today()}" aria-label="เลือกวัน"></label>
    <button data-act="day" data-n="1" aria-label="วันถัดไป" ${isT ? 'disabled' : ''}>›</button></div>
  <div class="big"><span class="dim">ใช้ไป (บาท)</span><b class="num">${baht(sum(list, 'expense'))}</b>${sum(list, 'income') ? `<span class="in num">รับ +${baht(sum(list, 'income'))}</span>` : ''}</div>
  ${old ? `<div class="note">ไม่ได้สำรองข้อมูลเกิน 30 วันแล้ว <button data-act="backup">สำรองตอนนี้</button></div>` : ''}
  <div class="two"><button class="btn" data-act="slips">อ่านสลิป</button><button class="btn alt" data-act="add">จดเอง</button></div>
  <h2>รายการ</h2><div class="card">${list.map(txRow).join('') || '<p class="empty">ยังไม่มีรายการของวันนี้<br>เลือกสลิป หรือกดจดเอง</p>'}</div>
  <h2>${thMonth(S.day.slice(0, 7))}</h2>${trio(inc, out)}`;
}
const trio = (inc, out) => `<div class="card three num"><span class="dim">รับ<b class="in">${baht(inc)}</b></span><span class="dim">จ่าย<b class="out">${baht(out)}</b></span><span class="dim">คงเหลือ<b style="color:var(--ink)">${baht(inc - out)}</b></span></div>`;
function viewMonth() {
  const M = S.month, list = S.tx.filter(t => t.date.startsWith(M)), out = sum(list, 'expense'), inc = sum(list, 'income');
  const cur = M === today().slice(0, 7), dim = new Date(+M.slice(0, 4), +M.slice(5), 0).getDate(), upto = cur ? +today().slice(8) : dim;
  // เทียบเดือนก่อนในช่วงวันเท่ากัน จะได้ไม่เอาครึ่งเดือนไปเทียบเต็มเดือน
  const pm = addMonths(M, -1), prevList = S.tx.filter(t => t.date.startsWith(pm) && (!cur || +t.date.slice(8) <= upto)), prev = sum(prevList, 'expense');
  const per = Array.from({ length: dim }, (_, i) => sum(list.filter(t => +t.date.slice(8) === i + 1), 'expense')), max = Math.max(...per, 1);
  const cats = type => { const g = {}; list.filter(t => t.type === type).forEach(t => g[t.cat] = r2((g[t.cat] || 0) + t.amount)); return Object.entries(g).sort((a, b) => b[1] - a[1]); };
  const block = (type, tot) => cats(type).map(([id, v]) => `<div class="cat"><div><span>${esc(catOf(id).icon)} ${esc(catOf(id).name)}</span><span class="num">${baht(v)} <span class="dim">${Math.round(v / tot * 100)}%</span></span></div><div class="meter"><i style="width:${v / tot * 100}%"></i></div></div>`).join('');
  const diff = r2(out - prev);
  return `<div class="pager"><button data-act="month" data-n="-1" aria-label="เดือนก่อน">‹</button><label>${thMonth(M)}</label><button data-act="month" data-n="1" aria-label="เดือนถัดไป" ${cur ? 'disabled' : ''}>›</button></div>
  <div class="big"><span class="dim">จ่ายทั้งเดือน (บาท)</span><b class="num">${baht(out)}</b>
  <span class="dim">${prev ? (diff > 0 ? `มากกว่าเดือนก่อน ${baht(diff)}` : diff < 0 ? `น้อยกว่าเดือนก่อน ${baht(-diff)}` : 'เท่ากับเดือนก่อน') + (cur ? ` (ช่วงวันที่ 1-${upto})` : '') : 'ยังไม่มีข้อมูลเดือนก่อนให้เทียบ'}</span></div>
  ${trio(inc, out)}
  <h2>จ่ายแต่ละวัน</h2><div class="card pad"><div class="bars">${per.map((v, i) => `<button class="${v ? '' : 'zero'}" data-act="goday" data-d="${M}-${p2(i + 1)}" ${i + 1 > upto ? 'disabled' : ''} aria-label="วันที่ ${i + 1} จ่าย ${baht(v)} บาท"><i style="height:${v / max * 100}%"></i></button>`).join('')}</div>
  <div class="axis"><span>1</span><span>${Math.round(dim / 2)}</span><span>${dim}</span></div>
  <p class="dim">เฉลี่ยวันละ ${baht(out / upto)} · สูงสุด ${baht(Math.max(...per))} · แตะแท่งเพื่อดูวันนั้น</p></div>
  <h2>จ่ายตามหมวด</h2><div class="card">${block('expense', out) || '<p class="empty">เดือนนี้ยังไม่มีรายจ่าย</p>'}</div>
  ${inc ? `<h2>รับตามหมวด</h2><div class="card">${block('income', inc)}</div>` : ''}`;
}
const daysText = d => d.length === 7 ? 'ทุกวัน' : [1, 2, 3, 4, 5, 6, 0].filter(x => d.includes(x)).map(x => DAYS[x]).join(' ');
function viewRec() {
  return `<h1>รายการประจำ</h1><p class="dim">ลงให้อัตโนมัติเมื่อเปิดแอพ ถ้าไม่ได้เปิดหลายวันจะเติมย้อนหลังให้ วันไหนไม่ได้จ่ายก็ลบรายการของวันนั้นได้</p>
  <h2></h2><div class="card">${S.rec.map(r => `<button class="row" data-act="editrec" data-id="${r.id}" ${r.active ? '' : 'style="opacity:.55"'}><span class="ic">${esc(catOf(r.cat).icon)}</span><span class="tx"><span>${esc(r.name)}</span><span class="dim">${r.active ? daysText(r.days) : 'หยุดไว้'}</span></span><b class="num ${r.type === 'income' ? 'in' : 'out'}">${baht(r.amount)}</b></button>`).join('') || '<p class="empty">ยังไม่มีรายการประจำ<br>เช่น ค่าข้าวเที่ยง 50 บาท จ-ศ</p>'}</div>
  <h2></h2><button class="btn" data-act="newrec">เพิ่มรายการประจำ</button>`;
}
function viewSet() {
  const group = type => `<h2>หมวด${TYPES[type]}</h2><div class="chips">${catsFor(type).map(c => `<button data-act="editcat" data-id="${esc(c.id)}">${esc(c.icon)} ${esc(c.name)}</button>`).join('')}<button data-act="newcat" data-type="${type}">+ เพิ่ม</button></div>`;
  return `<h1>ตั้งค่า</h1><h2>ชื่อของฉัน</h2>
  <label class="f">ชื่อ นามสกุล ตามสลิป<input id="me" value="${esc(S.kv.me)}" placeholder="เช่น สมชาย ใจดี" autocomplete="off"></label>
  <p class="dim">ใช้ดูว่าสลิปไหนเป็นเงินเข้าบัญชีคุณ จะนับเป็นรายรับ เก็บในเครื่องนี้เท่านั้น</p>
  ${group('expense')}${group('income')}
  <h2>สำรองข้อมูล</h2><p class="dim">ข้อมูลอยู่ในมือถือเครื่องนี้เท่านั้น ควรสำรองเดือนละครั้ง ${S.kv.lastBackup ? 'ล่าสุด ' + thDate(S.kv.lastBackup) : 'ยังไม่เคยสำรอง'}</p><p class="dim">ไฟล์สำรองมีรายการทั้งหมด แต่ไม่รวมรูปสลิป</p>
  <h2></h2><div class="two"><button class="btn" data-act="backup">สำรอง</button><button class="btn alt" data-act="restore">กู้คืน</button></div>`;
}
function render() {
  $('#view').innerHTML = { day: viewDay, month: viewMonth, rec: viewRec, set: viewSet }[S.tab]();
  document.querySelectorAll('#tabs [data-tab]').forEach(b => { b.classList.toggle('on', b.dataset.tab === S.tab); b.setAttribute('aria-current', b.dataset.tab === S.tab ? 'page' : 'false'); });
}

/* ---------- แผ่นฟอร์ม ---------- */
const sheet = $('#sheet');
let F = null, review = null, imgURL = null;
const show = html => { sheet.innerHTML = html; if (!sheet.open) sheet.showModal(); sheet.scrollTop = 0; };
const closeSheet = () => sheet.open && sheet.close();
sheet.addEventListener('close', () => { F = null; if (review) { review.items.forEach(i => i.url && URL.revokeObjectURL(i.url)); review = null; } if (imgURL) URL.revokeObjectURL(imgURL); imgURL = null; });
const head = t => `<div class="head"><h1>${t}</h1><button type="button" data-act="close">ปิด</button></div>`;
const segs = (types, cur, act, i = '') => `<div class="seg">${types.map(t => `<button type="button" class="${t === cur ? 'on' : ''}" data-act="${act}" data-v="${t}" data-i="${i}">${TYPES[t]}</button>`).join('')}</div>`;
const chips = (type, cur) => type === 'transfer' ? '<p class="dim">ย้ายเงินระหว่างบัญชีตัวเอง ไม่นับทั้งรับและจ่าย</p>' : `<div class="chips">${catsFor(type).map(c => `<button type="button" class="${c.id === cur ? 'on' : ''}" data-act="fcat" data-v="${esc(c.id)}">${esc(c.icon)} ${esc(c.name)}</button>`).join('')}</div>`;

async function txForm() {
  const t = F.v, img = t.source === 'slip' && await get('img', t.id);
  if (img) imgURL = imgURL || URL.createObjectURL(img.blob);
  show(`<form data-form="tx">${head(F.isNew ? 'จดรายการ' : 'แก้รายการ')}${segs(['expense', 'income', 'transfer'], t.type, 'ftype')}
  <label class="f">จำนวนเงิน (บาท)<input class="money num" name="amount" type="number" inputmode="decimal" step="0.01" min="0.01" required value="${t.amount || ''}"></label>
  ${chips(t.type, t.cat)}
  <label class="f">จ่ายให้ / รายละเอียด<input name="payee" value="${esc(t.payee)}" autocomplete="off"></label>
  <label class="f">วันที่<input name="date" type="date" required max="${today()}" value="${t.date}"></label>
  <button class="btn">บันทึก</button>${F.isNew ? '' : '<button type="button" class="btn del" data-act="deltx">ลบรายการนี้</button>'}
  ${img ? `<img class="full" src="${imgURL}" alt="รูปสลิป">` : ''}</form>`);
}
function recForm() {
  const r = F.v;
  show(`<form data-form="rec">${head(F.isNew ? 'เพิ่มรายการประจำ' : 'แก้รายการประจำ')}${segs(['expense', 'income'], r.type, 'ftype')}
  <label class="f">ชื่อรายการ<input name="name" required value="${esc(r.name)}" placeholder="เช่น ค่าข้าวเที่ยง" autocomplete="off"></label>
  <label class="f">จำนวนเงินต่อครั้ง (บาท)<input class="money num" name="amount" type="number" inputmode="decimal" step="0.01" min="0.01" required value="${r.amount || ''}"></label>
  <div class="f">ลงในวัน<div class="days">${[1, 2, 3, 4, 5, 6, 0].map(d => `<button type="button" class="${r.days.includes(d) ? 'on' : ''}" aria-pressed="${r.days.includes(d)}" data-act="fday" data-v="${d}">${DAYS[d]}</button>`).join('')}</div></div>
  <div class="two"><button type="button" class="btn alt" data-act="fdays" data-v="1,2,3,4,5">จ-ศ</button><button type="button" class="btn alt" data-act="fdays" data-v="0,1,2,3,4,5,6">ทุกวัน</button></div>
  ${chips(r.type, r.cat)}<button class="btn">บันทึก</button>
  ${F.isNew ? '' : `<button type="button" class="btn alt" data-act="pauserec">${r.active ? 'หยุดไว้ก่อน' : 'เริ่มใช้อีกครั้ง'}</button><button type="button" class="btn del" data-act="delrec">ลบ (รายการที่ลงไปแล้วยังอยู่)</button>`}</form>`);
}
function catForm() {
  const c = F.v;
  show(`<form data-form="cat">${head(F.isNew ? 'เพิ่มหมวด' + TYPES[c.type] : 'แก้หมวด')}
  <label class="f">ชื่อหมวด<input name="name" required value="${esc(c.name)}" autocomplete="off"></label>
  <label class="f">ไอคอน (ใส่อีโมจิ)<input name="icon" value="${esc(c.icon)}" maxlength="8"></label>
  <button class="btn">บันทึก</button>${F.isNew ? '' : '<button type="button" class="btn del" data-act="delcat">ลบหมวด</button>'}</form>`);
}
// เก็บค่าที่พิมพ์ค้างไว้ก่อนวาดฟอร์มใหม่
function keep() {
  const f = $('form', sheet); if (!f || !F) return;
  for (const [k, v] of new FormData(f)) F.v[k] = k === 'amount' ? (v ? r2(+v) : '') : v.trim();
}
const redraw = () => ({ tx: txForm, rec: recForm })[F.kind]();
const newTx = () => { F = { kind: 'tx', isNew: true, v: { id: uid(), type: 'expense', amount: '', cat: 'food', payee: '', note: '', date: S.tab === 'day' ? S.day : today(), time: '', source: 'manual' } }; txForm(); };

/* ---------- อ่านสลิป ---------- */
async function readSlips(files) {
  files = [...files].filter(f => f.type.startsWith('image/'));
  if (!files.length) return;
  const R = review = { items: [], n: files.length }; F = null;
  drawReview();
  for (const f of files) {
    if (review !== R) return;                       // ปิดหน้าต่างไปแล้ว
    let it;
    try {
      const r = await Slip.read(f, { today: today(), me: S.kv.me });
      it = { ...r, id: uid(), cat: guessCat(r.payee, r.type), url: URL.createObjectURL(r.image) };
      it.noSlip = !r.amount && !r.ref;
    } catch (e) { console.error(e); it = { id: uid(), failed: true, name: f.name }; }
    if (review !== R) return;
    keepReview();
    it.dup = !it.failed && !!(findDup(it) || R.items.find(x => !x.failed && (it.ref && x.ref ? x.ref === it.ref : it.time && x.time === it.time && x.date === it.date && x.amount === it.amount)));
    it.on = !it.failed && !it.dup && !it.noSlip;
    R.items.push(it); drawReview();
  }
}
function drawReview() {
  const R = review, done = R.items.length, busy = done < R.n, ready = R.items.filter(i => i.on).length, y = sheet.scrollTop;
  show(`<form class="sheet" data-form="review">${head('ตรวจก่อนบันทึก')}
  ${busy ? `<p class="dim" role="status">กำลังอ่านใบที่ ${done + 1} จาก ${R.n}…${localStorage.ocrReady ? '' : ' ครั้งแรกใช้เวลาโหลดตัวอ่านสักครู่'}</p>` : ''}
  ${!S.kv.me && !busy ? '<div class="note">ใส่ชื่อของคุณในหน้าตั้งค่า แล้วแอพจะแยกเงินเข้าเป็นรายรับให้</div>' : ''}
  ${R.items.map((t, i) => t.failed ? `<div class="note">อ่านรูปไม่ได้: ${esc(t.name)}</div>` : `<div class="slip"><div class="top"><img src="${t.url}" alt="สลิปใบที่ ${i + 1}"><div>
    <label class="f ${t.amountOk ? '' : 'bad'}">จำนวนเงิน<input class="num" name="amount${i}" type="number" inputmode="decimal" step="0.01" min="0.01" value="${t.amount || ''}"></label>
    <label class="f ${t.dateOk ? '' : 'bad'}">วันที่<input name="date${i}" type="date" max="${today()}" value="${t.date}"></label></div></div>
    ${t.dup ? '<div class="note">สลิปใบนี้บันทึกไปแล้ว จึงข้ามให้</div>' : t.noSlip ? '<div class="note">รูปนี้ดูไม่เหมือนสลิป จึงข้ามให้</div>' : !t.amountOk || !t.dateOk ? `<div class="note">อ่าน${[!t.amountOk && 'ยอดเงิน', !t.dateOk && 'วันที่'].filter(Boolean).join('และ')}ได้ไม่ชัด ช่วยเช็กช่องที่มีกรอบ</div>` : ''}
    ${segs(['expense', 'income', 'transfer'], t.type, 'rtype', i)}
    <label class="f">จ่ายให้ / รายละเอียด<input name="payee${i}" value="${esc(t.payee)}" autocomplete="off"></label>
    ${t.type === 'transfer' ? '' : `<label class="f">หมวด<select name="cat${i}">${catsFor(t.type).map(c => `<option value="${esc(c.id)}" ${c.id === t.cat ? 'selected' : ''}>${esc(c.icon)} ${esc(c.name)}</option>`).join('')}</select></label>`}
    <button type="button" class="btn ${t.on ? 'del' : 'alt'}" data-act="rtoggle" data-i="${i}">${t.on ? 'ไม่บันทึกใบนี้' : 'บันทึกใบนี้ด้วย'}</button></div>`).join('')}
  ${busy ? '' : `<button class="btn" ${ready ? '' : 'disabled style="opacity:.5"'}>บันทึก ${ready} รายการ</button>`}</form>`);
  sheet.scrollTop = y;
  if (!busy && R.items.some(i => !i.failed)) localStorage.ocrReady = 1;
}
function keepReview() {
  const f = $('form', sheet); if (!f || !review) return;
  const d = new FormData(f);
  review.items.forEach((t, i) => {
    if (!d.has('amount' + i)) return;
    const a = d.get('amount' + i); t.amount = a ? r2(+a) : null; t.date = d.get('date' + i) || t.date; t.payee = d.get('payee' + i).trim();
    if (d.has('cat' + i)) t.cat = d.get('cat' + i);
  });
}
async function saveReview() {
  keepReview();
  const on = review.items.filter(i => i.on);
  if (on.some(t => !(t.amount > 0))) return toast('มีใบที่ยังไม่ได้ใส่จำนวนเงิน');
  const list = on.map(t => ({ id: t.id, type: t.type, amount: r2(t.amount + (t.type === 'expense' ? t.fee || 0 : 0)), fee: t.fee || 0, cat: t.type === 'transfer' ? '' : t.cat, payee: t.payee, note: '', date: t.date, time: t.time, ref: t.ref, source: 'slip' }));
  await write([...list.map(t => ['tx', 'put', t]), ...on.map(t => ['img', 'put', { id: t.id, blob: t.image }]), ...learnOps(list)]);
  await load(); S.tab = 'day'; S.day = list.map(t => t.date).sort().pop();
  closeSheet(); render(); toast(`บันทึกแล้ว ${list.length} รายการ`);
}

/* ---------- สำรอง / กู้คืน ---------- */
async function backup() {
  const kv = Object.entries(S.kv).filter(([k]) => k !== 'lastBackup').map(([id, v]) => ({ id, v }));
  const file = new File([JSON.stringify({ app: 'jodngern', version: 1, tx: S.tx, rec: S.rec, cat: S.cat, kv })], `jodngern-${today()}.json`, { type: 'application/json' });
  const a = document.createElement('a'); a.href = URL.createObjectURL(file); a.download = file.name; a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 1e4);
  await kvSet('lastBackup', today()); render(); toast('บันทึกไฟล์สำรองไว้ในโฟลเดอร์ดาวน์โหลดแล้ว');
}
async function restore(file) {
  let d; try { d = JSON.parse(await file.text()); } catch { }
  const ok = d && d.app === 'jodngern' && ['tx', 'rec', 'cat', 'kv'].every(k => Array.isArray(d[k]) && d[k].every(x => x && x.id)) &&
    d.tx.every(t => typeof t.amount === 'number' && TYPES[t.type] && /^\d{4}-\d\d-\d\d$/.test(t.date)) &&
    d.rec.every(r => typeof r.amount === 'number' && Array.isArray(r.days) && /^\d{4}-\d\d-\d\d$/.test(r.last));
  if (!ok) return toast('ไฟล์นี้ไม่ใช่ไฟล์สำรองของแอพ');
  if (!confirm(`กู้คืน ${d.tx.length} รายการ?\nข้อมูลในเครื่องตอนนี้ (${S.tx.length} รายการ) จะถูกแทนที่`)) return;
  await write(['tx', 'rec', 'cat', 'kv'].flatMap(s => [[s, 'clear'], ...d[s].map(v => [s, 'put', v])]));
  await load(); await runRecurring(); render(); toast('กู้คืนเรียบร้อย');
}

/* ---------- ปุ่มทั้งหมด ---------- */
const ACT = {
  close: closeSheet,
  add: newTx,
  slips: () => $('#pickSlips').click(),
  day: b => { S.day = addDays(S.day, +b.dataset.n); render(); },
  month: b => { S.month = addMonths(S.month, +b.dataset.n); render(); },
  goday: b => { S.day = b.dataset.d; S.tab = 'day'; render(); scrollTo(0, 0); },
  edit: b => { F = { kind: 'tx', v: { ...S.tx.find(t => t.id === b.dataset.id) } }; txForm(); },
  newrec: () => { F = { kind: 'rec', isNew: true, v: { id: uid(), type: 'expense', name: '', amount: '', cat: 'food', days: [1, 2, 3, 4, 5], active: true, last: addDays(today(), -1) } }; recForm(); },
  editrec: b => { const r = S.rec.find(x => x.id === b.dataset.id); F = { kind: 'rec', v: { ...r, days: [...r.days] } }; recForm(); },
  newcat: b => { F = { kind: 'cat', isNew: true, v: { id: uid(), type: b.dataset.type, name: '', icon: '🏷️', order: Date.now() } }; catForm(); },
  editcat: b => { F = { kind: 'cat', v: { ...S.cat.find(c => c.id === b.dataset.id) } }; catForm(); },
  ftype: b => { keep(); F.v.type = b.dataset.v; F.v.cat = F.v.type === 'transfer' ? '' : (catsFor(F.v.type)[0] || {}).id || ''; redraw(); },
  fcat: b => { keep(); F.v.cat = b.dataset.v; redraw(); },
  fday: b => { keep(); const d = +b.dataset.v, a = F.v.days; F.v.days = a.includes(d) ? a.filter(x => x !== d) : [...a, d]; recForm(); },
  fdays: b => { keep(); F.v.days = b.dataset.v.split(',').map(Number); recForm(); },
  rtype: b => { keepReview(); const t = review.items[b.dataset.i]; t.type = b.dataset.v; t.cat = guessCat(t.payee, t.type); drawReview(); },
  rtoggle: b => { keepReview(); const t = review.items[b.dataset.i]; t.on = !t.on; drawReview(); },
  deltx: async () => { if (!confirm('ลบรายการนี้?')) return; await write([['tx', 'delete', F.v.id], ['img', 'delete', F.v.id]]); await done('ลบแล้ว'); },
  delrec: async () => { if (!confirm('ลบรายการประจำนี้?')) return; await write([['rec', 'delete', F.v.id]]); await done('ลบแล้ว'); },
  pauserec: async () => { const r = S.rec.find(x => x.id === F.v.id), on = !r.active; await write([['rec', 'put', { ...r, active: on, last: on && r.last < addDays(today(), -1) ? addDays(today(), -1) : r.last }]]); await load(); await runRecurring(); await done(on ? 'เริ่มใช้แล้ว' : 'หยุดไว้แล้ว'); },
  delcat: async () => {
    if (S.tx.some(t => t.cat === F.v.id) || S.rec.some(r => r.cat === F.v.id)) return toast('หมวดนี้มีรายการใช้อยู่ เปลี่ยนชื่อแทนได้');
    if (!confirm('ลบหมวดนี้?')) return; await write([['cat', 'delete', F.v.id]]); await done('ลบแล้ว');
  },
  backup, restore: () => $('#pickBackup').click(),
};
async function done(msg) { closeSheet(); await load(); render(); toast(msg); }
const SAVE = {
  review: saveReview,
  tx: async () => { const t = { ...F.v }; if (t.date !== undefined && t.type !== 'transfer' && !t.cat) return toast('เลือกหมวดก่อน'); await write([['tx', 'put', t], ...learnOps([t])]); if (S.tab === 'day') S.day = t.date; await done('บันทึกแล้ว'); },
  rec: async () => { if (!F.v.days.length) return toast('เลือกอย่างน้อย 1 วัน'); await write([['rec', 'put', { ...F.v }]]); await load(); const { n } = dueRecurring(S.rec, today()); await runRecurring(); await done(n ? 'บันทึกแล้ว และลงของวันนี้ให้เลย' : 'บันทึกแล้ว'); },
  cat: async () => { await write([['cat', 'put', { ...F.v, icon: F.v.icon || '🏷️' }]]); await done('บันทึกแล้ว'); },
};
const guard = fn => Promise.resolve().then(fn).catch(e => { console.error(e); toast('ทำไม่สำเร็จ ลองอีกครั้ง'); });
document.addEventListener('click', e => {
  const b = e.target.closest('[data-act],[data-tab]');
  if (!b) { if (e.target === sheet && !review) closeSheet(); return; }
  if (b.dataset.tab) { S.tab = b.dataset.tab; if (S.tab === 'day') S.day = today(); render(); scrollTo(0, 0); return; }
  guard(() => ACT[b.dataset.act](b));
});
document.addEventListener('submit', e => { e.preventDefault(); if (F) keep(); guard(SAVE[e.target.dataset.form]); });
document.addEventListener('change', e => {
  const t = e.target;
  if (t.dataset.pick === 'day' && t.value && t.value <= today()) { S.day = t.value; render(); }
  if (t.id === 'me') guard(async () => { await kvSet('me', t.value.trim()); toast('บันทึกชื่อแล้ว'); });
  if (t.id === 'pickSlips') { const f = [...t.files]; t.value = ''; guard(() => readSlips(f)); }
  if (t.id === 'pickBackup') { const f = t.files[0]; t.value = ''; if (f) guard(() => restore(f)); }
});

/* ---------- เริ่มทำงาน ---------- */
async function takeShared() {
  if (!new URLSearchParams(location.search).has('shared')) return;
  history.replaceState(null, '', './');
  const c = await caches.open('shared'), files = [];
  for (const k of await c.keys()) { const b = await (await c.match(k)).blob(); files.push(new File([b], 'slip', { type: b.type })); await c.delete(k); }
  await readSlips(files);
}
(async () => {
  db = await openDB(); await load();
  if (!S.cat.length) { await write(DEFAULT_CATS.map(c => ['cat', 'put', c])); await load(); }
  await runRecurring(); render();
  if (navigator.storage && navigator.storage.persist) navigator.storage.persist();
  document.addEventListener('visibilitychange', () => {
    if (document.hidden || S.seenToday === today()) return;
    if (S.day === S.seenToday) S.day = today();
    S.seenToday = today(); guard(async () => { await runRecurring(); if (!sheet.open) render(); });
  });
  if ('serviceWorker' in navigator) {
    await navigator.serviceWorker.register('sw.js'); await navigator.serviceWorker.ready;
    guard(takeShared);
    // โหลดตัวอ่านสลิปเก็บไว้ล่วงหน้า ครั้งต่อไปใช้ได้แม้ไม่มีเน็ต
    if (!localStorage.ocrReady) setTimeout(() => Slip.warm().then(() => { localStorage.ocrReady = 1; }).catch(() => { }), 1500);
  }
})().catch(e => { console.error(e); $('#view').innerHTML = '<p class="empty">เปิดแอพไม่สำเร็จ ลองปิดโหมดไม่ระบุตัวตนแล้วเปิดใหม่</p>'; });
