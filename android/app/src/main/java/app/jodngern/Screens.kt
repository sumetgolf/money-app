package app.jodngern

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

class Pickers(val slips: () -> Unit, val backup: () -> Unit, val restore: () -> Unit)

@Composable
fun AppScreen(vm: AppVm) {
    val p = LocalPal.current
    val d = vm.data
    val slips = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { vm.readSlips(it) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::backup) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::openBackup) }
    val pick = remember {
        Pickers(
            { slips.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            { save.launch("jodngern-${today()}.json") },
            { open.launch(arrayOf("*/*")) },
        )
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        if (d == null) return@Box
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            key(vm.tab) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    when (vm.tab) {
                        Tab.DAY -> DayView(vm, d, pick)
                        Tab.MONTH -> MonthView(vm, d)
                        Tab.REC -> RecView(vm, d)
                        Tab.SET -> SettingsView(vm, d, pick)
                    }
                }
            }
            TabBar(vm)
        }
        vm.page?.let { PageHost(vm, d, it) }
        vm.pendingRestore?.let {
            Confirm(
                "กู้คืน ${it.tx.size} รายการ?", "ข้อมูลในเครื่องตอนนี้ (${d.tx.size} รายการ) จะถูกแทนที่", "กู้คืน",
                { vm.pendingRestore = null }, vm::confirmRestore,
            )
        }
    }
}

@Composable
fun Confirm(title: String, text: String, yes: String, onNo: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onNo,
    title = { Txt(title, size = 18, bold = true) },
    text = { Txt(text) },
    confirmButton = { TextButton(onYes) { Txt(yes, color = LocalPal.current.out, bold = true) } },
    dismissButton = { TextButton(onNo) { Txt("ยกเลิก") } },
)

@Composable
private fun TabBar(vm: AppVm) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().background(p.card).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Tab.entries.forEachIndexed { i, t ->
            if (i == 2) Box(
                Modifier.padding(horizontal = 8.dp).size(56.dp).clip(RoundedCornerShape(18.dp)).background(p.main)
                    .clickable(role = Role.Button) { vm.newTx() }.semantics { contentDescription = "เพิ่มรายการ" },
                contentAlignment = Alignment.Center,
            ) { Txt("+", color = p.onMain, size = 30) }
            val on = vm.tab == t
            Box(
                Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Tab) { vm.tab = t; if (t == Tab.DAY) vm.day = vm.now }.semantics { selected = on },
                contentAlignment = Alignment.Center,
            ) { Txt(t.label, color = if (on) p.main else p.dim, size = 14, bold = on) }
        }
    }
}

@Composable
private fun Pager(label: String, canNext: Boolean, onLabel: (() -> Unit)?, move: (Long) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton({ move(-1) }, Modifier.size(52.dp).semantics { contentDescription = "ก่อนหน้า" }) { Txt("‹", color = p.main, size = 26) }
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).then(if (onLabel != null) Modifier.clickable(onClick = onLabel) else Modifier),
            contentAlignment = Alignment.Center,
        ) { Txt(label, bold = true) }
        TextButton({ move(1) }, Modifier.size(52.dp).alpha(if (canNext) 1f else .25f).semantics { contentDescription = "ถัดไป" }, canNext) {
            Txt("›", color = p.main, size = 26)
        }
    }
}

@Composable
private fun Big(label: String, value: String, below: String?, belowIncome: Boolean = false) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Dim(label)
        Txt(value, size = if (value.length > 11) 36 else 48, bold = true, maxLines = 1)
        if (below != null) Txt(below, color = if (belowIncome) p.income else p.dim, size = 14, align = TextAlign.Center)
    }
}

@Composable
private fun Trio(inc: Long, out: Long) {
    val p = LocalPal.current
    Card {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 4.dp)) {
            listOf(Triple("รับ", inc, p.income), Triple("จ่าย", out, p.out), Triple("คงเหลือ", inc - out, p.ink)).forEach { (l, v, c) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Dim(l); Txt(baht(v), color = c, bold = true, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun ItemRow(icon: String, title: String, sub: String, amount: String, color: androidx.compose.ui.graphics.Color, first: Boolean, faded: Boolean = false, onClick: () -> Unit) {
    if (!first) HorizontalDivider(color = LocalPal.current.line)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).alpha(if (faded) .55f else 1f).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Txt(icon, Modifier.width(32.dp), size = 22, align = TextAlign.Center)
        Column(Modifier.weight(1f)) { Txt(title, maxLines = 1); Txt(sub, color = LocalPal.current.dim, size = 14, maxLines = 1) }
        Txt(amount, color = color, bold = true, maxLines = 1)
    }
}

@Composable
private fun Empty(s: String) = Dim(s, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), TextAlign.Center)

@Composable
private fun DayView(vm: AppVm, d: Data, pick: Pickers) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val isToday = vm.day == vm.now
    val list = remember(d, vm.day) { d.tx.filter { it.date == vm.day }.sortedWith(compareByDescending<Tx> { it.time }.thenByDescending { it.id }) }
    val m = remember(d, vm.day) { d.tx.filter { it.date.startsWith(vm.day.take(7)) } }
    val income = list.sum(INCOME)

    Pager((if (isToday) "วันนี้ " else "") + thDate(vm.day), !isToday, { pickDate(ctx, vm.day, vm.now) { vm.day = it } }) { vm.day = addDays(vm.day, it) }
    Big("ใช้ไป (บาท)", baht(list.sum(EXPENSE)), if (income > 0) "รับ +${baht(income)}" else null, true)
    if (d.tx.size >= 20 && (d.lastBackup.isEmpty() || d.lastBackup < addDays(vm.now, -30))) {
        Note("ไม่ได้สำรองข้อมูลเกิน 30 วันแล้ว", "สำรองตอนนี้", pick.backup)
        Spacer(Modifier.height(12.dp))
    }
    Two({ Btn("อ่านสลิป", it, onClick = pick.slips) }, { Btn("จดเอง", it, Kind.SOFT, onClick = vm::newTx) })
    H2("รายการ")
    Card {
        if (list.isEmpty()) Empty("ยังไม่มีรายการของวันนี้\nเลือกสลิป หรือกดจดเอง")
        list.forEachIndexed { i, t ->
            val c = d.catOf(t.cat)
            val move = t.type == TRANSFER
            val from = when (t.source) { "slip" -> "สลิป"; "rec" -> "ประจำ"; else -> "" }
            ItemRow(
                if (move) "🔁" else c.icon, t.payee.ifEmpty { t.note.ifEmpty { if (move) "ย้ายเงิน" else c.name } },
                listOf(if (move) "ย้ายเงิน (ไม่นับยอด)" else c.name, t.time, from).filter { it.isNotEmpty() }.joinToString(" · "),
                when (t.type) { EXPENSE -> "−"; INCOME -> "+"; else -> "" } + baht(t.amount),
                when (t.type) { EXPENSE -> p.out; INCOME -> p.income; else -> p.dim }, i == 0,
            ) { vm.page = Page.EditTx(t, false) }
        }
    }
    H2(thMonth(vm.day.take(7)))
    Trio(m.sum(INCOME), m.sum(EXPENSE))
}

@Composable
private fun MonthView(vm: AppVm, d: Data) {
    val p = LocalPal.current
    val cur = vm.month == vm.now.take(7)
    val s = remember(d, vm.month, vm.now) { monthSummary(d.tx, vm.month, vm.now) }
    val diff = s.out - s.prevOut
    val compare = if (s.prevOut == 0L) "ยังไม่มีข้อมูลเดือนก่อนให้เทียบ" else when {
        diff > 0 -> "มากกว่าเดือนก่อน ${baht(diff)}"
        diff < 0 -> "น้อยกว่าเดือนก่อน ${baht(-diff)}"
        else -> "เท่ากับเดือนก่อน"
    } + if (cur) " (ช่วงวันที่ 1-${s.upTo})" else ""

    Pager(thMonth(vm.month), !cur, null) { vm.month = addMonths(vm.month, it) }
    Big("จ่ายทั้งเดือน (บาท)", baht(s.out), compare)
    Trio(s.income, s.out)

    H2("จ่ายแต่ละวัน")
    val max = maxOf(s.perDay.max(), 1L)
    Card {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth().height(120.dp), Arrangement.spacedBy(2.dp)) {
                s.perDay.forEachIndexed { i, v ->
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clickable(enabled = i < s.upTo) {
                            vm.day = "${vm.month}-${(i + 1).toString().padStart(2, '0')}"
                            vm.tab = Tab.DAY
                        }.semantics { contentDescription = "วันที่ ${i + 1} จ่าย ${baht(v)} บาท" },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(maxOf(2f, 120f * v / max).dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(if (v > 0) p.main else p.line),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
                listOf(1, (s.perDay.size + 1) / 2, s.perDay.size).forEach { Txt("$it", color = p.dim, size = 12) }
            }
            Dim("เฉลี่ยวันละ ${baht(s.out / s.upTo)} · สูงสุด ${baht(s.perDay.max())} · แตะแท่งเพื่อดูวันนั้น")
        }
    }
    H2("จ่ายตามหมวด")
    Card { if (s.outCats.isEmpty()) Empty("เดือนนี้ยังไม่มีรายจ่าย") else CatBars(d, s.outCats, s.out) }
    if (s.income > 0) {
        H2("รับตามหมวด")
        Card { CatBars(d, s.inCats, s.income) }
    }
}

@Composable
private fun CatBars(d: Data, list: List<Pair<String, Long>>, total: Long) {
    val p = LocalPal.current
    list.forEach { (id, v) ->
        val c = d.catOf(id)
        val share = if (total > 0) v.toFloat() / total else 0f
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row {
                Txt("${c.icon} ${c.name}", Modifier.weight(1f), maxLines = 1)
                Txt("${baht(v)}  ")
                Dim("${Math.round(share * 100)}%")
            }
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.line)) {
                Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().background(p.main))
            }
        }
    }
}

@Composable
private fun RecView(vm: AppVm, d: Data) {
    val p = LocalPal.current
    Txt("รายการประจำ", size = 22, bold = true)
    Dim("ลงให้อัตโนมัติทุกวันแม้ไม่ได้เปิดแอพ วันไหนไม่ได้จ่ายก็ลบรายการของวันนั้นได้", Modifier.padding(bottom = 16.dp))
    Card {
        if (d.rec.isEmpty()) Empty("ยังไม่มีรายการประจำ\nเช่น ค่าข้าวเที่ยง 50 บาท จ-ศ")
        d.rec.forEachIndexed { i, r ->
            ItemRow(
                d.catOf(r.cat).icon, r.name, if (r.active) daysText(r.days) else "หยุดไว้", baht(r.amount),
                if (r.type == INCOME) p.income else p.out, i == 0, !r.active,
            ) { vm.page = Page.EditRec(r, false) }
        }
    }
    Spacer(Modifier.height(16.dp))
    Btn("เพิ่มรายการประจำ", onClick = vm::newRec)
}

@Composable
private fun SettingsView(vm: AppVm, d: Data, pick: Pickers) {
    var me by remember(d.me) { mutableStateOf(d.me) }
    Txt("ตั้งค่า", size = 22, bold = true)
    H2("ชื่อของฉัน")
    Field("ชื่อ นามสกุล ตามสลิป", me, placeholder = "เช่น สมชาย ใจดี") { me = it }
    Dim("ใช้ดูว่าสลิปไหนเป็นเงินเข้าบัญชีคุณ จะนับเป็นรายรับ เก็บในเครื่องนี้เท่านั้น", Modifier.padding(vertical = 6.dp))
    if (me.trim() != d.me) Btn("บันทึกชื่อ") { vm.saveMe(me) }
    listOf(EXPENSE, INCOME).forEach { type ->
        H2("หมวด${TYPE_NAMES[type]}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            d.catsFor(type).forEach { c -> Chip("${c.icon} ${c.name}", false) { vm.page = Page.EditCat(c, false) } }
            Chip("+ เพิ่ม", false) { vm.newCat(type) }
        }
    }
    H2("สำรองข้อมูล")
    Dim("ข้อมูลอยู่ในมือถือเครื่องนี้เท่านั้น ควรสำรองเดือนละครั้ง " + if (d.lastBackup.isEmpty()) "ยังไม่เคยสำรอง" else "ล่าสุด ${thDate(d.lastBackup)}")
    Dim("ไฟล์สำรองมีรายการทั้งหมด แต่ไม่รวมรูปสลิป และใช้ไฟล์จากเว็บแอพเดิมได้", Modifier.padding(top = 6.dp, bottom = 16.dp))
    Two({ Btn("สำรอง", it, onClick = pick.backup) }, { Btn("กู้คืน", it, Kind.SOFT, onClick = pick.restore) })
}
