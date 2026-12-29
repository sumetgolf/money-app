package app.jodngern

import java.math.BigDecimal
import java.time.LocalDate

/** แปลงข้อความที่อ่านจากสลิปเป็นข้อมูลรายการ กติกาเดียวกับ slip.js ของเว็บแอพ */
object SlipParser {
    data class Qr(val bank: String = "", val ref: String = "")
    data class Result(
        val type: String, val amount: Long?, val amountText: String, val fee: Long, val payee: String,
        val date: String, val time: String, val dateOk: Boolean, val ref: String,
    )

    // QR บนสลิปไทยเก็บเป็น [รหัส 2][ความยาว 2][ค่า] ซ้อนกัน
    private fun tlv(s: String): Map<String, String> {
        val o = mutableMapOf<String, String>()
        var i = 0
        while (i + 4 <= s.length) {
            val n = s.substring(i + 2, i + 4).toIntOrNull()?.takeIf { it >= 0 } ?: break
            o[s.substring(i, i + 2)] = s.substring(i + 4, minOf(s.length, i + 4 + n))
            i += 4 + n
        }
        return o
    }

    fun parseQr(q: String): Qr {
        val inner = tlv(tlv(q)["00"] ?: "")
        return Qr(inner["01"] ?: "", inner["02"] ?: "")
    }

    private val MONTHS = listOf("มค", "กพ", "มีค", "เมย", "พค", "มิย", "กค", "สค", "กย", "ตค", "พย", "ธค")
    private val TIME = Regex("(?<![A-Za-z0-9_])([01]\\d|2[0-3])[:.]([0-5]\\d)(?![A-Za-z0-9_])(?!\\s*บาท)")
    private val K_REF = Regex("^\\d{3}(\\d{3})(\\d{2})(\\d{2})(\\d{2})")
    private val THAI_DATE = Regex("(\\d{1,2})(${MONTHS.joinToString("|")})(25\\d{2}|20\\d{2}|\\d{2})")

    private fun parseDate(text: String, qr: Qr, today: String): Triple<String, String, Boolean> {
        val time = TIME.find(text)?.let { "${it.groupValues[1]}:${it.groupValues[2]}" } ?: ""
        // สลิป K+: เลขรายการ = 3 หลัก + วันที่เท่าไรของปี + เวลา  ใช้เมื่อเวลาตรงกับที่อ่านได้เท่านั้น
        val k = if (qr.bank == "004") K_REF.find(qr.ref)?.groupValues else null
        if (k != null && k[1].toInt() in 1..366 && time == "${k[2]}:${k[3]}") {
            val now = LocalDate.parse(today)
            fun at(y: Int) = LocalDate.of(y, 1, 1).plusDays(k[1].toLong() - 1)
            val d = at(now.year).let { if (it.isAfter(now)) at(now.year - 1) else it }
            return Triple(d.toString(), time, true)
        }
        THAI_DATE.find(text.replace(Regex("[.\\s,]"), ""))?.let { m ->
            var y = m.groupValues[3].toInt()
            if (y < 100) y += 2500
            if (y > 2400) y -= 543
            val d = runCatching {
                LocalDate.of(y, MONTHS.indexOf(m.groupValues[2]) + 1, m.groupValues[1].toInt()).toString()
            }.getOrNull()
            if (d != null && d <= today) return Triple(d, time, true)
        }
        return Triple(today, time, false)
    }

    private val MONEY = Regex("\\d{1,3}(?:,\\d{3})+\\.\\d{2}|\\d+\\.\\d{2}")
    private val MASK = Regex("[xX*]{2,}[-\\s]*[xX\\d]")
    private val PREFIX = Regex("^[^ก-๙A-Za-z0-9_]*(นางสาว|นาย|นาง|น\\.ส\\.|MR\\.?|MRS\\.?|MISS|MS\\.?)\\s*", RegexOption.IGNORE_CASE)
    private val MARKS = Regex("[\\u0E31\\u0E34-\\u0E3A\\u0E47-\\u0E4E\\s.*\"“”'\\-]")
    private val NOT_NAME = Regex("ยัง\\s*$|^ถึง$")

    private fun satang(s: String) = BigDecimal(s.replace(",", "")).movePointRight(2).toLong()
    fun amountsIn(s: String): List<Long> = MONEY.findAll(s).map { satang(it.value) }.toList()

    /** ตัดคำนำหน้า สระบนล่าง และวรรณยุกต์ออก เพราะ OCR มักอ่านผิดตรงนี้ */
    fun norm(s: String) = s.replace(PREFIX, "").replace(MARKS, "").uppercase()

    fun isMe(name: String, me: String): Boolean {
        if (me.isBlank() || name.isEmpty()) return false
        val p = me.trim().replace(Regex("^(นางสาว|นาย|นาง|น\\.ส\\.)\\s*"), "").split(Regex("\\s+"))
        // ชื่อตรงกัน + นามสกุลขึ้นต้นตรงกัน (บางสลิปย่อนามสกุลเหลือตัวเดียว)
        return norm(p[0]).length > 1 && norm(name).contains(norm(p[0]) + norm(p.getOrElse(1) { "" }).take(1))
    }

    private fun clean(s: String) =
        s.replace(Regex("^[^ก-๙A-Za-z0-9]+"), "").replace(Regex("[^ก-๙A-Za-z0-9)]+$"), "").trim()

    fun parse(text: String, qr: Qr, today: String, me: String): Result {
        val lines = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        val (date, time, dateOk) = parseDate(text, qr, today)

        val feeAt = lines.indexOfFirst { it.contains("ธรรมเน") }
        val amounts = lines.flatMapIndexed { i, l -> MONEY.findAll(l).map { it.value to i }.toList() }.filter { satang(it.first) > 0 }
        val main = (amounts.firstOrNull { feeAt < 0 || it.second < feeAt } ?: amounts.firstOrNull())?.first
        var fee = 0L
        if (feeAt >= 0 && main != null) {
            val f = MONEY.find(lines.subList(feeAt, minOf(lines.size, feeAt + 2)).joinToString(" "))?.value
            if (f != null && f != main) fee = satang(f)
        }

        val m1 = lines.indexOfFirst { MASK.containsMatchIn(it) }
        val before = if (m1 > 0) lines.subList(maxOf(0, m1 - 2), m1) else emptyList()
        val sender = before.firstOrNull()?.let(::clean) ?: ""
        val fromK = if (qr.bank.isNotEmpty()) qr.bank == "004" else Regex("ส[ิี]กร").containsMatchIn(before.joinToString(" "))
        val payee = if (m1 < 0) "" else lines.subList(m1 + 1, minOf(lines.size, m1 + 5))
            .filterNot { NOT_NAME.containsMatchIn(it) }.map(::clean)
            .firstOrNull { c -> c.count { it in 'ก'..'ฮ' || it in 'A'..'Z' || it in 'a'..'z' } >= 3 && !MASK.containsMatchIn(c) } ?: ""

        val type = when {
            !isMe(payee, me) -> EXPENSE
            isMe(sender, me) && fromK -> TRANSFER
            else -> INCOME
        }
        return Result(type, main?.let(::satang), main ?: "", fee, payee, date, time, dateOk, qr.ref)
    }
}
