package app.jodngern

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/* ส่วนคำนวณล้วน ไม่แตะระบบ Android จึงทดสอบได้ทันที */

/* ---------- วันที่ (เก็บเป็น yyyy-MM-dd) ---------- */
val DAY_SHORT = listOf("อา", "จ", "อ", "พ", "พฤ", "ศ", "ส")
val WEEK_ORDER = listOf(1, 2, 3, 4, 5, 6, 0)
private val MONTH_SHORT = listOf("ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.", "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค.")
private val MONTH_LONG = listOf(
    "มกราคม", "กุมภาพันธ์", "มีนาคม", "เมษายน", "พฤษภาคม", "มิถุนายน",
    "กรกฎาคม", "สิงหาคม", "กันยายน", "ตุลาคม", "พฤศจิกายน", "ธันวาคม",
)

fun today(): String = LocalDate.now().toString()
fun isDate(s: String) = Regex("\\d{4}-\\d\\d-\\d\\d").matches(s) && runCatching { LocalDate.parse(s) }.isSuccess
fun addDays(s: String, n: Long): String = LocalDate.parse(s).plusDays(n).toString()
fun addMonths(m: String, n: Long): String = YearMonth.parse(m).plusMonths(n).toString()
fun weekday(d: LocalDate) = d.dayOfWeek.value % 7
fun thDate(s: String): String = LocalDate.parse(s).let {
    "${DAY_SHORT[weekday(it)]}. ${it.dayOfMonth} ${MONTH_SHORT[it.monthValue - 1]} ${(it.year + 543) % 100}"
}
fun thMonth(m: String): String = YearMonth.parse(m).let { "${MONTH_LONG[it.monthValue - 1]} ${it.year + 543}" }
fun daysText(d: Set<Int>) = if (d.size == 7) "ทุกวัน" else WEEK_ORDER.filter { it in d }.joinToString(" ") { DAY_SHORT[it] }

/* ---------- เงิน ---------- */
fun baht(satang: Long): String =
    if (satang % 100 == 0L) String.format(Locale.US, "%,d", satang / 100)
    else String.format(Locale.US, "%,.2f", BigDecimal.valueOf(satang, 2))

/** ข้อความในช่องกรอก */
fun amountText(satang: Long): String = when {
    satang <= 0 -> ""
    satang % 100 == 0L -> (satang / 100).toString()
    else -> BigDecimal.valueOf(satang, 2).toPlainString()
}

/** คืนสตางค์ หรือ null ถ้าไม่ใช่จำนวนเงินที่มากกว่า 0 */
fun parseBaht(s: String): Long? {
    val t = s.replace(",", "").trim()
    if (!Regex("\\d{1,10}(\\.\\d*)?|\\.\\d+").matches(t)) return null
    return BigDecimal(if (t.endsWith(".")) t.dropLast(1) else t).movePointRight(2)
        .setScale(0, RoundingMode.HALF_UP).toLong().takeIf { it > 0 }
}

fun List<Tx>.sum(type: String) = sumOf { if (it.type == type) it.amount else 0L }

/* ---------- รายการประจำ: เติมให้ครบถึงวันนี้ ---------- */
fun dueRecurring(recs: List<Rec>, now: String): Pair<List<Tx>, List<Rec>> {
    val tx = mutableListOf<Tx>()
    val moved = mutableListOf<Rec>()
    val end = LocalDate.parse(now)
    for (r in recs) {
        if (!r.active || r.last >= now) continue
        var d = LocalDate.parse(r.last).plusDays(1)
        while (!d.isAfter(end)) {
            if (weekday(d) in r.days) {
                tx += Tx("rec-${r.id}-$d", r.type, r.amount, r.cat, r.name, date = d.toString(), source = "rec", recId = r.id)
            }
            d = d.plusDays(1)
        }
        moved += r.copy(last = now)
    }
    return tx to moved
}

/* ---------- เดาหมวดจากผู้รับ ---------- */
private fun re(s: String) = Regex(s, RegexOption.IGNORE_CASE)
private val HINTS = listOf(
    re("BTS|MRT|BEM|GRAB|BOLT|PTT|ปตท|บางจาก|ทางด่วน") to "travel",
    re("7-?ELEVEN|CP ?ALL|LOTUS|BIG ?C|MAKRO|SHOPEE|LAZADA") to "shop",
    re("การไฟฟ้า|การประปา|AIS|TRUE|DTAC|MEA|PEA|MWA|PWA") to "bill",
    re("อาหาร|ข้าว|ก๋วยเตี๋ยว|กาแฟ|CAFE|COFFEE|FOOD") to "food",
    re("ยา|คลินิก|โรงพยาบาล") to "health",
)

fun guessCat(d: Data, payee: String, type: String): String {
    if (type == TRANSFER) return ""
    d.payees["$type|${SlipParser.norm(payee)}"]?.let { known -> if (d.cat.any { it.id == known }) return known }
    val id = if (type == INCOME) "salary" else HINTS.find { it.first.containsMatchIn(payee) }?.second ?: "other"
    return if (d.cat.any { it.id == id }) id else d.catsFor(type).firstOrNull()?.id ?: ""
}

/** จำว่าผู้รับคนนี้ใช้หมวดไหน ครั้งหน้าจะเลือกให้ */
fun learn(payees: Map<String, String>, list: List<Tx>): Map<String, String> = payees + list.mapNotNull { t ->
    val k = SlipParser.norm(t.payee)
    if (k.isNotEmpty() && t.cat.isNotEmpty()) "${t.type}|$k" to t.cat else null
}

/** amount ของรายจ่ายที่บันทึกแล้วรวมค่าธรรมเนียม จึงหักออกก่อนเทียบกับยอดบนสลิป */
fun sameSlip(saved: Tx, ref: String, date: String, time: String, slipAmount: Long): Boolean =
    if (ref.isNotEmpty() && saved.ref.isNotEmpty()) saved.ref == ref
    else time.isNotEmpty() && saved.time == time && saved.date == date &&
        (if (saved.type == EXPENSE) saved.amount - saved.fee else saved.amount) == slipAmount

/* ---------- สรุปรายเดือน ---------- */
class MonthSummary(
    val out: Long, val income: Long, val prevOut: Long, val perDay: List<Long>, val upTo: Int,
    val outCats: List<Pair<String, Long>>, val inCats: List<Pair<String, Long>>,
)

fun monthSummary(all: List<Tx>, month: String, now: String): MonthSummary {
    val list = all.filter { it.date.startsWith(month) }
    val cur = month == now.take(7)
    val len = YearMonth.parse(month).lengthOfMonth()
    val upTo = if (cur) now.takeLast(2).toInt() else len
    // เทียบเดือนก่อนในช่วงวันเท่ากัน จะได้ไม่เอาครึ่งเดือนไปเทียบเต็มเดือน
    val pm = addMonths(month, -1)
    val prev = all.filter { it.date.startsWith(pm) && (!cur || it.date.takeLast(2).toInt() <= upTo) }.sum(EXPENSE)
    val days = LongArray(len)
    list.forEach { if (it.type == EXPENSE) days[it.date.takeLast(2).toInt() - 1] += it.amount }
    fun cats(type: String) = list.filter { it.type == type }.groupBy { it.cat }
        .map { (k, v) -> k to v.sumOf { it.amount } }.sortedByDescending { it.second }
    return MonthSummary(list.sum(EXPENSE), list.sum(INCOME), prev, days.toList(), upTo, cats(EXPENSE), cats(INCOME))
}
