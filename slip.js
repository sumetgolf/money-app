// อ่านสลิปในเครื่อง: รูป -> ปรับขาวดำ -> OCR + QR -> ข้อมูลรายการ (ไม่ส่งรูปออกไปไหน)
const Slip = (() => {
  const W = 1168;
  let workerP = null;
  const base = new URL('vendor/', document.baseURI).href;

  function getWorker() {
    if (!workerP) {
      workerP = Tesseract.createWorker(['tha', 'eng'], 1, {
        workerPath: base + 'worker.min.js', corePath: base, langPath: base, workerBlobURL: false,
      });
      workerP.catch(() => { workerP = null; });
    }
    return workerP;
  }

  function draw(src, w, h) {
    const c = document.createElement('canvas'); c.width = w; c.height = h;
    const x = c.getContext('2d', { willReadFrequently: true });
    x.fillStyle = '#fff'; x.fillRect(0, 0, w, h); x.drawImage(src, 0, 0, w, h);
    return c;
  }
  function binarize(c, limit) {
    const x = c.getContext('2d'), d = x.getImageData(0, 0, c.width, c.height), p = d.data;
    for (let i = 0; i < p.length; i += 4) {
      const v = (p[i] * .299 + p[i + 1] * .587 + p[i + 2] * .114) > limit ? 255 : 0;
      p[i] = p[i + 1] = p[i + 2] = v;
    }
    x.putImageData(d, 0, 0); return c;
  }

  function readQR(img, w, h) {
    for (const s of [1, 1.5, .7]) {
      const c = draw(img, Math.round(w * s), Math.round(h * s));
      const d = c.getContext('2d').getImageData(0, 0, c.width, c.height);
      const r = jsQR(d.data, c.width, c.height);
      if (r) return r.data;
    }
    return '';
  }
  // QR บนสลิปไทยเก็บเป็น [รหัส 2][ความยาว 2][ค่า] ซ้อนกัน
  function tlv(s) {
    const o = {}; let i = 0;
    while (i + 4 <= s.length) { const n = +s.substr(i + 2, 2); if (isNaN(n)) break; o[s.substr(i, 2)] = s.substr(i + 4, n); i += 4 + n; }
    return o;
  }
  function parseQR(q) {
    if (!q) return {};
    const inner = tlv(tlv(q)['00'] || '');
    return { bank: inner['01'] || '', ref: inner['02'] || '' };
  }

  const pad = n => String(n).padStart(2, '0');
  const iso = (y, m, d) => `${y}-${pad(m)}-${pad(d)}`;
  const MONTHS = ['มค', 'กพ', 'มีค', 'เมย', 'พค', 'มิย', 'กค', 'สค', 'กย', 'ตค', 'พย', 'ธค'];

  function parseDate(text, qr, today) {
    const time = (text.match(/\b([01]\d|2[0-3])[:.]([0-5]\d)\b(?!\s*บาท)/) || []);
    const hhmm = time[1] ? `${time[1]}:${time[2]}` : '';
    // สลิป K+: เลขรายการ = 3 หลัก + วันที่เท่าไรของปี + เวลา  ใช้เมื่อเวลาตรงกับที่อ่านได้เท่านั้น
    const k = qr.bank === '004' && qr.ref.match(/^\d{3}(\d{3})(\d{2})(\d{2})(\d{2})/);
    if (k && +k[1] >= 1 && +k[1] <= 366 && hhmm === `${k[2]}:${k[3]}`) {
      const now = new Date(today + 'T12:00');
      const at = y => new Date(y, 0, +k[1], 12);
      let d = at(now.getFullYear()); if (d > now) d = at(now.getFullYear() - 1);
      return { date: iso(d.getFullYear(), d.getMonth() + 1, d.getDate()), time: hhmm, dateOk: true };
    }
    const flat = text.replace(/[.\s,]/g, '');
    const m = flat.match(new RegExp(`(\\d{1,2})(${MONTHS.join('|')})(25\\d{2}|20\\d{2}|\\d{2})`));
    if (m) {
      let y = +m[3]; if (y < 100) y += 2500; if (y > 2400) y -= 543;
      const date = iso(y, MONTHS.indexOf(m[2]) + 1, +m[1]);
      if (+m[1] >= 1 && +m[1] <= 31 && date <= today) return { date, time: hhmm, dateOk: true };
    }
    return { date: today, time: hhmm, dateOk: false };
  }

  const MONEY = /\d{1,3}(?:,\d{3})+\.\d{2}|\d+\.\d{2}/g;
  const MASK = /[xX*]{2,}[-\s]*[xX\d]/;
  const toNum = s => parseFloat(s.replace(/,/g, ''));

  const norm = s => (s || '').replace(/^\W*(นางสาว|นาย|นาง|น\.ส\.|MR\.?|MRS\.?|MISS|MS\.?)\s*/i, '')
    .replace(/[\u0E31\u0E34-\u0E3A\u0E47-\u0E4E\s.*"“”'-]/g, '').toUpperCase();
  function isMe(name, me) {
    if (!me || !name) return false;
    const p = me.trim().replace(/^(นางสาว|นาย|นาง|น\.ส\.)\s*/, '').split(/\s+/);
    // ชื่อตรงกัน + นามสกุลขึ้นต้นตรงกัน (บางสลิปย่อนามสกุลเหลือตัวเดียว)
    return norm(p[0]).length > 1 && norm(name).includes(norm(p[0]) + norm(p[1] || '').slice(0, 1));
  }

  function parseText(text, qr, opt) {
    const lines = text.split('\n').map(s => s.trim()).filter(Boolean);
    const out = { ref: qr.ref || '', fee: 0, ...parseDate(text, qr, opt.today) };

    const feeAt = lines.findIndex(l => /ธรรมเน/.test(l));
    const amounts = [];
    lines.forEach((l, i) => (l.match(MONEY) || []).forEach(s => { if (toNum(s) > 0) amounts.push({ s, i, v: toNum(s) }); }));
    const main = amounts.find(a => feeAt < 0 || a.i < feeAt) || amounts[0];
    out.amount = main ? main.v : null; out.amountText = main ? main.s : '';
    if (feeAt >= 0) {
      const f = (lines.slice(feeAt, feeAt + 2).join(' ').match(MONEY) || [])[0];
      if (f && main && f !== main.s) out.fee = toNum(f);
    }

    const m1 = lines.findIndex(l => MASK.test(l));
    const before = m1 > 0 ? lines.slice(Math.max(0, m1 - 2), m1) : [];
    const clean = s => s.replace(/^[^ก-๙A-Za-z0-9]+/, '').replace(/[^ก-๙A-Za-z0-9)]+$/, '').trim();
    const sender = before.length ? clean(before[0]) : '';
    const fromK = qr.bank ? qr.bank === '004' : /ส[ิี]กร/.test(before.join(' '));
    let payee = '';
    if (m1 >= 0) for (const l of lines.slice(m1 + 1, m1 + 5)) {
      if (/ยัง\s*$|^ถึง$/.test(l)) continue;
      const c = clean(l);
      if ((c.match(/[ก-ฮA-Za-z]/g) || []).length >= 3 && !MASK.test(c)) { payee = c; break; }
    }
    out.payee = payee;
    if (isMe(payee, opt.me)) out.type = isMe(sender, opt.me) && fromK ? 'transfer' : 'income';
    else out.type = 'expense';
    return out;
  }

  async function read(file, opt) {
    const img = await createImageBitmap(file);
    const w = W, h = Math.round(img.height * W / img.width);
    const qr = parseQR(readQR(img, w, h));
    const c = binarize(draw(img, w, h), 130);
    const x = c.getContext('2d'); x.fillStyle = '#fff';
    x.fillRect(0, 0, w * .175, h * .55);             // ลบไอคอนด้านซ้ายที่รบกวนการอ่าน
    const worker = await getWorker();
    await worker.setParameters({ tessedit_pageseg_mode: '6' });
    const { data } = await worker.recognize(c, {}, { text: true, blocks: true });
    const r = parseText(data.text, qr, opt);
    r.text = data.text;

    // อ่านยอดซ้ำเฉพาะจุดด้วยค่าปรับภาพอีกแบบ ถ้าสองรอบไม่ตรงกันให้เตือน
    r.amountOk = false;
    if (r.amountText) {
      const words = (data.blocks || []).flatMap(b => b.paragraphs).flatMap(p => p.lines).flatMap(l => l.words);
      const hit = words.find(o => o.text.includes(r.amountText));
      if (hit) {
        const b = hit.bbox, p = 24, sw = b.x1 - b.x0 + p * 2, sh = b.y1 - b.y0 + p * 2;
        const full = draw(img, w, h), z = document.createElement('canvas');
        z.width = sw * 1.5; z.height = sh * 1.5;
        z.getContext('2d', { willReadFrequently: true }).drawImage(full, b.x0 - p, b.y0 - p, sw, sh, 0, 0, z.width, z.height);
        await worker.setParameters({ tessedit_pageseg_mode: '7' });
        const again = (await worker.recognize(binarize(z, 110))).data.text;
        r.amountOk = (again.match(MONEY) || []).some(s => toNum(s) === r.amount);
      }
    }
    // เก็บรูปย่อไว้ดูย้อนหลัง
    const tw = Math.min(720, img.width), th = Math.round(img.height * tw / img.width);
    r.image = await new Promise(ok => draw(img, tw, th).toBlob(ok, 'image/jpeg', .72));
    return r;
  }
  return { read, parseText, parseQR, isMe, norm, warm: getWorker };
})();
