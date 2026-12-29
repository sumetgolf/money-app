package app.jodngern

import android.app.Application
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

enum class Tab(val label: String) { DAY("รายวัน"), MONTH("ภาพรวม"), REC("ประจำ"), SET("ตั้งค่า") }

sealed interface Page {
    data class EditTx(val v: Tx, val isNew: Boolean) : Page
    data class EditRec(val v: Rec, val isNew: Boolean) : Page
    data class EditCat(val v: Cat, val isNew: Boolean) : Page
    data object Review : Page
}

data class ReviewItem(
    val id: String, val failed: Boolean = false, val type: String = EXPENSE, val amount: String = "", val fee: Long = 0,
    val payee: String = "", val cat: String = "", val date: String = "", val time: String = "", val ref: String = "",
    val amountOk: Boolean = false, val dateOk: Boolean = false, val dup: Boolean = false, val noSlip: Boolean = false,
    val on: Boolean = false, val jpeg: ByteArray = ByteArray(0),
)

fun newId(): String = UUID.randomUUID().toString()

class AppVm(private val app: Application) : AndroidViewModel(app) {
    private val store = Store.get(app)
    private val reader = SlipReader(app)

    var data by mutableStateOf<Data?>(null); private set
    var tab by mutableStateOf(Tab.DAY)
    var now by mutableStateOf(today()); private set
    var day by mutableStateOf(now)
    var month by mutableStateOf(now.take(7))
    var page by mutableStateOf<Page?>(null)
    var review by mutableStateOf<List<ReviewItem>>(emptyList()); private set
    var reviewTotal by mutableStateOf(0); private set
    var pendingRestore by mutableStateOf<Data?>(null)
    private var reading: Job? = null
    private var saving = false

    fun toast(m: String) = Toast.makeText(app, m, Toast.LENGTH_SHORT).show()

    private fun act(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("jodngern", "action failed", e)
            toast("ทำไม่สำเร็จ ลองอีกครั้ง")
        }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
    private suspend fun reload() { data = io { store.load() } }

    /** เรียกทุกครั้งที่กลับเข้าแอพ */
    fun resume() {
        val t = today()
        if (t != now) {
            if (day == now) day = t
            if (month == now.take(7)) month = t.take(7)
            now = t
        }
        act {
            val n = io { store.runRecurring() }
            reload()
            if (n > 0) toast("ลงรายการประจำให้แล้ว $n รายการ")
        }
    }

    /** บันทึกแล้วปิดหน้า กันกดซ้ำระหว่างบันทึก */
    private fun commit(msg: String, block: () -> Unit) {
        if (saving) return
        saving = true
        act {
            try {
                io(block)
                reload()
                page = null
                toast(msg)
            } finally {
                saving = false
            }
        }
    }

    /* ---------- รายการ ---------- */
    fun newTx() {
        page = Page.EditTx(Tx(newId(), EXPENSE, 0, data?.catsFor(EXPENSE)?.firstOrNull()?.id ?: "", date = if (tab == Tab.DAY) day else now), true)
    }

    fun saveTx(t: Tx) {
        val d = data ?: return
        if (t.type != TRANSFER && t.cat.isEmpty()) return toast("เลือกหมวดก่อน")
        if (tab == Tab.DAY) day = t.date
        commit("บันทึกแล้ว") { store.saveTx(listOf(t), learn(d.payees, listOf(t))) }
    }

    fun deleteTx(id: String) = commit("ลบแล้ว") { store.deleteTx(id) }
    fun slipFile(id: String) = store.slip(id)

    /* ---------- รายการประจำ ---------- */
    fun newRec() {
        val cat = data?.catsFor(EXPENSE)?.firstOrNull()?.id ?: ""
        page = Page.EditRec(Rec(newId(), EXPENSE, "", 0, cat, setOf(1, 2, 3, 4, 5), true, addDays(now, -1)), true)
    }

    fun saveRec(r: Rec) {
        if (r.days.isEmpty()) return toast("เลือกอย่างน้อย 1 วัน")
        // ใช้วันที่ลงล่าสุดจากฐานข้อมูล เผื่อระบบลงให้ระหว่างที่เปิดหน้านี้ค้างไว้
        val last = data?.rec?.find { it.id == r.id }?.last ?: r.last
        commit("บันทึกแล้ว") { store.saveRec(r.copy(last = maxOf(last, r.last))); store.runRecurring() }
    }

    fun toggleRec(id: String) {
        val r = data?.rec?.find { it.id == id } ?: return
        val on = !r.active
        // ช่วงที่หยุดไว้ไม่ต้องเติมย้อนหลัง
        val last = if (on) maxOf(r.last, addDays(now, -1)) else r.last
        commit(if (on) "เริ่มใช้แล้ว" else "หยุดไว้แล้ว") { store.saveRec(r.copy(active = on, last = last)); store.runRecurring() }
    }

    fun deleteRec(id: String) = commit("ลบแล้ว") { store.deleteRec(id) }

    /* ---------- หมวด / ชื่อ ---------- */
    fun newCat(type: String) { page = Page.EditCat(Cat(newId(), "🏷️", "", type, System.currentTimeMillis()), true) }
    fun saveCat(c: Cat) = commit("บันทึกแล้ว") { store.saveCat(c.copy(icon = c.icon.ifBlank { "🏷️" })) }
    fun catInUse(id: String) = data?.let { d -> d.tx.any { it.cat == id } || d.rec.any { it.cat == id } } ?: true
    fun deleteCat(id: String) = commit("ลบแล้ว") { store.deleteCat(id) }
    fun saveMe(name: String) { act { io { store.setKv("me", name.trim()) }; reload(); toast("บันทึกชื่อแล้ว") } }

    /* ---------- อ่านสลิป ---------- */
    fun readSlips(uris: List<Uri>) {
        if (uris.isEmpty()) return
        reading?.cancel()
        review = emptyList()
        reviewTotal = uris.size
        page = Page.Review
        reading = act {
            for (u in uris) {
                val d = data ?: io { store.load() }
                val item = try {
                    val r = withContext(Dispatchers.Default) { reader.read(u, now, d.me) }
                    val s = r.slip
                    val dup = d.tx.any { it.source == "slip" && sameSlip(it, s.ref, s.date, s.time, s.amount ?: 0) } ||
                        review.any { !it.failed && if (it.ref.isNotEmpty() && s.ref.isNotEmpty()) it.ref == s.ref
                            else s.time.isNotEmpty() && it.time == s.time && it.date == s.date && parseBaht(it.amount) == s.amount }
                    val noSlip = s.amount == null && s.ref.isEmpty()
                    ReviewItem(
                        newId(), false, s.type, amountText(s.amount ?: 0), s.fee, s.payee, guessCat(d, s.payee, s.type),
                        s.date, s.time, s.ref, r.amountOk, s.dateOk, dup, noSlip, !dup && !noSlip, r.jpeg,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) { // รวมหน่วยความจำไม่พอ: ใบนี้อ่านไม่ได้ แต่ใบอื่นอ่านต่อ
                    Log.e("jodngern", "slip failed", e)
                    ReviewItem(newId(), failed = true)
                }
                review = review + item
            }
        }
    }

    fun editReview(id: String, f: (ReviewItem) -> ReviewItem) { review = review.map { if (it.id == id) f(it) else it } }

    fun closeReview() {
        reading?.cancel()
        review = emptyList()
        reviewTotal = 0
        page = null
    }

    fun saveReview() {
        val d = data ?: return
        val on = review.filter { it.on }
        if (on.isEmpty()) return
        if (on.any { parseBaht(it.amount) == null }) return toast("มีใบที่ยังไม่ได้ใส่จำนวนเงิน")
        if (on.any { it.type != TRANSFER && it.cat.isEmpty() }) return toast("เลือกหมวดก่อน")
        val list = on.map {
            val fee = if (it.type == EXPENSE) it.fee else 0L
            Tx(it.id, it.type, parseBaht(it.amount)!! + fee, if (it.type == TRANSFER) "" else it.cat, it.payee.trim(), "", it.date, it.time, "slip", it.ref, fee)
        }
        commit("บันทึกแล้ว ${list.size} รายการ") {
            on.forEach { store.slip(it.id).writeBytes(it.jpeg) }
            store.saveTx(list, learn(d.payees, list))
            // กลับหน้ารายวันที่วันล่าสุดของสลิปชุดนี้
            viewModelScope.launch { tab = Tab.DAY; day = list.maxOf { it.date }; review = emptyList(); reviewTotal = 0 }
        }
    }

    /* ---------- สำรอง / กู้คืน ---------- */
    fun backup(to: Uri) {
        act {
            io {
                val text = Backup.export(store.load())
                app.contentResolver.openOutputStream(to, "wt")?.use { it.write(text.toByteArray()) } ?: throw IOException("no output")
                store.setKv("lastBackup", today())
            }
            reload()
            toast("สำรองข้อมูลแล้ว")
        }
    }

    fun openBackup(from: Uri) {
        act {
            val d = io { app.contentResolver.openInputStream(from)?.use { Backup.parse(it.readBytes().toString(Charsets.UTF_8)) } }
            if (d == null) toast("ไฟล์นี้ไม่ใช่ไฟล์สำรองของแอพ") else pendingRestore = d
        }
    }

    fun confirmRestore() {
        val d = pendingRestore ?: return
        pendingRestore = null
        commit("กู้คืนเรียบร้อย") { store.replaceAll(d); store.runRecurring() }
    }

    override fun onCleared() {
        // รอให้ใบที่กำลังอ่านจบก่อนจึงปิดตัวอ่าน
        Thread { synchronized(reader) { reader.close() } }.start()
    }
}
