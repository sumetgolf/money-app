package app.jodngern

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PageHost(vm: AppVm, d: Data, page: Page) {
    val close: () -> Unit = {
        if (page is Page.Review) {
            vm.closeReview()
        } else {
            vm.page = null
        }
    }
    BackHandler(onBack = close)
    when (page) {
        is Page.EditTx -> key(page.v.id) { TxForm(vm, d, page, close) }
        is Page.EditRec -> key(page.v.id) { RecForm(vm, d, page, close) }
        is Page.EditCat -> key(page.v.id) { CatForm(vm, page, close) }
        Page.Review -> ReviewForm(vm, d, close)
    }
}

/** หน้าเต็มจอทับหน้าหลัก */
@Composable
private fun Sheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Box(
        Modifier.fillMaxSize().background(p.bg)
            // กันการแตะทะลุไปหน้าหลังฟอร์ม
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(title, Modifier.weight(1f), size = 22, bold = true)
                TextButton(close) { Txt("ปิด", color = p.main) }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                Arrangement.spacedBy(14.dp), content = content,
            )
        }
    }
}

@Composable
private fun TxForm(vm: AppVm, d: Data, page: Page.EditTx, close: () -> Unit) {
    var t by remember { mutableStateOf(page.v) }
    var amount by remember { mutableStateOf(amountText(page.v.amount)) }
    var asking by remember { mutableStateOf(false) }
    val img by produceState<ImageBitmap?>(null, t.id) {
        if (t.source == "slip") value = withContext(Dispatchers.IO) {
            val f = vm.slipFile(page.v.id)
            if (f.exists()) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null
        }
    }
    Sheet(if (page.isNew) "จดรายการ" else "แก้รายการ", close) {
        TypePicker(TYPE_NAMES.keys.toList(), t.type) { v ->
            if (v != t.type) t = t.copy(type = v, cat = d.catsFor(v).firstOrNull()?.id ?: "")
        }
        Field("จำนวนเงิน (บาท)", amount, number = true, big = true) { amount = it }
        if (t.fee > 0) Dim("รวมค่าธรรมเนียม ${baht(t.fee)} บาท")
        CatPicker(d, t.type, t.cat) { t = t.copy(cat = it) }
        Field("จ่ายให้ / รายละเอียด", t.payee) { t = t.copy(payee = it) }
        DateField("วันที่", t.date, vm.now) { t = t.copy(date = it) }
        Btn("บันทึก") {
            val a = parseBaht(amount)
            if (a == null) vm.toast("ใส่จำนวนเงินก่อน")
            else vm.saveTx(t.copy(amount = a, payee = t.payee.trim(), cat = if (t.type == TRANSFER) "" else t.cat))
        }
        if (!page.isNew) Btn("ลบรายการนี้", kind = Kind.DANGER) { asking = true }
        img?.let { Image(it, "รูปสลิป", Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth) }
    }
    if (asking) Confirm("ลบรายการนี้?", "ลบแล้วเอากลับมาไม่ได้", "ลบ", { asking = false }) { asking = false; vm.deleteTx(t.id) }
}

@Composable
private fun RecForm(vm: AppVm, d: Data, page: Page.EditRec, close: () -> Unit) {
    var r by remember { mutableStateOf(page.v) }
    var amount by remember { mutableStateOf(amountText(page.v.amount)) }
    var asking by remember { mutableStateOf(false) }
    Sheet(if (page.isNew) "เพิ่มรายการประจำ" else "แก้รายการประจำ", close) {
        TypePicker(listOf(EXPENSE, INCOME), r.type) { v ->
            if (v != r.type) r = r.copy(type = v, cat = d.catsFor(v).firstOrNull()?.id ?: "")
        }
        Field("ชื่อรายการ", r.name, placeholder = "เช่น ค่าข้าวเที่ยง") { r = r.copy(name = it) }
        Field("จำนวนเงินต่อครั้ง (บาท)", amount, number = true, big = true) { amount = it }
        Dim("ลงในวัน")
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            WEEK_ORDER.forEach { w ->
                Chip(DAY_SHORT[w], w in r.days, Modifier.weight(1f), true) { r = r.copy(days = if (w in r.days) r.days - w else r.days + w) }
            }
        }
        Two(
            { Btn("จ-ศ", it, Kind.SOFT) { r = r.copy(days = setOf(1, 2, 3, 4, 5)) } },
            { Btn("ทุกวัน", it, Kind.SOFT) { r = r.copy(days = (0..6).toSet()) } },
        )
        CatPicker(d, r.type, r.cat) { r = r.copy(cat = it) }
        Btn("บันทึก") {
            val a = parseBaht(amount)
            when {
                r.name.isBlank() -> vm.toast("ใส่ชื่อรายการก่อน")
                a == null -> vm.toast("ใส่จำนวนเงินก่อน")
                else -> vm.saveRec(r.copy(amount = a, name = r.name.trim()))
            }
        }
        if (!page.isNew) {
            Btn(if (page.v.active) "หยุดไว้ก่อน" else "เริ่มใช้อีกครั้ง", kind = Kind.SOFT) { vm.toggleRec(r.id) }
            Btn("ลบ (รายการที่ลงไปแล้วยังอยู่)", kind = Kind.DANGER) { asking = true }
        }
    }
    if (asking) Confirm("ลบรายการประจำนี้?", "รายการที่ลงไปแล้วยังอยู่", "ลบ", { asking = false }) { asking = false; vm.deleteRec(r.id) }
}

@Composable
private fun CatForm(vm: AppVm, page: Page.EditCat, close: () -> Unit) {
    var c by remember { mutableStateOf(page.v) }
    var asking by remember { mutableStateOf(false) }
    Sheet(if (page.isNew) "เพิ่มหมวด${TYPE_NAMES[c.type]}" else "แก้หมวด", close) {
        Field("ชื่อหมวด", c.name) { c = c.copy(name = it) }
        Field("ไอคอน (ใส่อีโมจิ)", c.icon) { c = c.copy(icon = it.take(8)) }
        Btn("บันทึก") { if (c.name.isBlank()) vm.toast("ใส่ชื่อหมวดก่อน") else vm.saveCat(c.copy(name = c.name.trim(), icon = c.icon.trim())) }
        if (!page.isNew) Btn("ลบหมวด", kind = Kind.DANGER) {
            if (vm.catInUse(c.id)) vm.toast("หมวดนี้มีรายการใช้อยู่ เปลี่ยนชื่อแทนได้") else asking = true
        }
    }
    if (asking) Confirm("ลบหมวดนี้?", "ลบแล้วเอากลับมาไม่ได้", "ลบ", { asking = false }) { asking = false; vm.deleteCat(c.id) }
}

@Composable
private fun ReviewForm(vm: AppVm, d: Data, close: () -> Unit) {
    val list = vm.review
    val busy = list.size < vm.reviewTotal
    val ready = list.count { it.on }
    Sheet("ตรวจก่อนบันทึก", close) {
        if (busy) {
            Dim("กำลังอ่านใบที่ ${list.size + 1} จาก ${vm.reviewTotal}…")
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (d.me.isEmpty()) Note("ใส่ชื่อของคุณในหน้าตั้งค่า แล้วแอพจะแยกเงินเข้าเป็นรายรับให้")
        list.forEachIndexed { i, t ->
            key(t.id) { if (t.failed) Note("อ่านรูปใบที่ ${i + 1} ไม่ได้") else SlipCard(vm, d, t) }
        }
        if (!busy) Btn("บันทึก $ready รายการ", enabled = ready > 0) { vm.saveReview() }
    }
}

@Composable
private fun SlipCard(vm: AppVm, d: Data, t: ReviewItem) {
    fun edit(f: (ReviewItem) -> ReviewItem) = vm.editReview(t.id, f)
    val img = remember(t.id) { BitmapFactory.decodeByteArray(t.jpeg, 0, t.jpeg.size, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() }
    Card {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                img?.let {
                    Image(it, "รูปสลิป", Modifier.size(84.dp, 132.dp).clip(RoundedCornerShape(8.dp)), Alignment.TopCenter, ContentScale.Crop)
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                    Field("จำนวนเงิน", t.amount, number = true, warn = !t.amountOk) { v -> edit { it.copy(amount = v) } }
                    DateField("วันที่", t.date, vm.now, warn = !t.dateOk) { v -> edit { it.copy(date = v) } }
                }
            }
            val unclear = listOfNotNull(if (t.amountOk) null else "ยอดเงิน", if (t.dateOk) null else "วันที่").joinToString("และ")
            when {
                t.dup -> Note("สลิปใบนี้บันทึกไปแล้ว จึงข้ามให้")
                t.noSlip -> Note("รูปนี้ดูไม่เหมือนสลิป จึงข้ามให้")
                unclear.isNotEmpty() -> Note("อ่าน${unclear}ได้ไม่ชัด ช่วยเช็กช่องที่มีกรอบ")
            }
            if (t.fee > 0 && t.type == EXPENSE) Dim("จะบวกค่าธรรมเนียม ${baht(t.fee)} บาทให้ตอนบันทึก")
            TypePicker(TYPE_NAMES.keys.toList(), t.type) { v -> edit { it.copy(type = v, cat = guessCat(d, it.payee, v)) } }
            Field("จ่ายให้ / รายละเอียด", t.payee) { v -> edit { it.copy(payee = v) } }
            CatPicker(d, t.type, t.cat) { v -> edit { it.copy(cat = v) } }
            Btn(if (t.on) "ไม่บันทึกใบนี้" else "บันทึกใบนี้ด้วย", kind = if (t.on) Kind.DANGER else Kind.SOFT) { edit { it.copy(on = !it.on) } }
        }
    }
}
