package app.jodngern

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode

const val EXPENSE = "expense"
const val INCOME = "income"
const val TRANSFER = "transfer"
val TYPE_NAMES = linkedMapOf(EXPENSE to "รายจ่าย", INCOME to "รายรับ", TRANSFER to "ย้ายเงิน")

/** จำนวนเงินทุกที่ในแอพเก็บเป็นสตางค์ (จำนวนเต็ม) เพื่อไม่ให้ทศนิยมเพี้ยน */
data class Tx(
    val id: String, val type: String, val amount: Long, val cat: String = "", val payee: String = "",
    val note: String = "", val date: String, val time: String = "", val source: String = "manual",
    val ref: String = "", val fee: Long = 0, val recId: String = "",
)

/** days: 0 = อาทิตย์ ... 6 = เสาร์, last = ลงรายการถึงวันไหนแล้ว */
data class Rec(
    val id: String, val type: String, val name: String, val amount: Long, val cat: String,
    val days: Set<Int>, val active: Boolean, val last: String,
)

data class Cat(val id: String, val icon: String, val name: String, val type: String, val order: Long)

data class Data(
    val tx: List<Tx> = emptyList(), val rec: List<Rec> = emptyList(), val cat: List<Cat> = emptyList(),
    val me: String = "", val payees: Map<String, String> = emptyMap(), val lastBackup: String = "",
) {
    fun catOf(id: String) = cat.find { it.id == id } ?: Cat(id, "❔", "ไม่ระบุหมวด", EXPENSE, 0)
    fun catsFor(type: String) = cat.filter { it.type == type }.sortedBy { it.order }
}

val DEFAULT_CATS = listOf(
    Cat("food", "🍚", "อาหาร", EXPENSE, 0), Cat("travel", "🚆", "เดินทาง", EXPENSE, 1),
    Cat("shop", "🛍️", "ของใช้", EXPENSE, 2), Cat("bill", "🧾", "บิล/ค่าบ้าน", EXPENSE, 3),
    Cat("health", "💊", "สุขภาพ", EXPENSE, 4), Cat("fun", "🎬", "บันเทิง", EXPENSE, 5),
    Cat("family", "👪", "ครอบครัว", EXPENSE, 6), Cat("other", "📦", "อื่นๆ", EXPENSE, 7),
    Cat("salary", "💼", "เงินเดือน", INCOME, 8), Cat("extra", "💰", "รายได้อื่น", INCOME, 9),
)

/* ---------- JSON: รูปแบบเดียวกับไฟล์สำรองของเว็บแอพ (จำนวนเงินเป็นบาท) ---------- */

private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k, "")
private fun JSONObject.satang(k: String): Long =
    BigDecimal(get(k).toString()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
private fun inBaht(satang: Long) = BigDecimal.valueOf(satang, 2).toDouble()

fun Tx.toJson(): JSONObject = JSONObject().put("id", id).put("type", type).put("amount", inBaht(amount))
    .put("cat", cat).put("payee", payee).put("note", note).put("date", date).put("time", time)
    .put("source", source).put("ref", ref).put("fee", inBaht(fee)).put("recId", recId)

fun txFrom(o: JSONObject) = Tx(
    o.getString("id"), o.getString("type"), o.satang("amount"), o.str("cat"), o.str("payee"), o.str("note"),
    o.getString("date"), o.str("time"), o.str("source").ifEmpty { "manual" }, o.str("ref"),
    if (o.isNull("fee")) 0 else o.satang("fee"), o.str("recId"),
)

fun Rec.toJson(): JSONObject = JSONObject().put("id", id).put("type", type).put("name", name)
    .put("amount", inBaht(amount)).put("cat", cat).put("days", JSONArray(days.sorted()))
    .put("active", active).put("last", last)

fun recFrom(o: JSONObject): Rec {
    val d = o.getJSONArray("days")
    return Rec(
        o.getString("id"), o.getString("type"), o.str("name"), o.satang("amount"), o.str("cat"),
        (0 until d.length()).map { d.getInt(it) }.toSet(), o.optBoolean("active", true), o.getString("last"),
    )
}

fun Cat.toJson(): JSONObject = JSONObject().put("id", id).put("icon", icon).put("name", name)
    .put("type", type).put("order", order)

fun catFrom(o: JSONObject) =
    Cat(o.getString("id"), o.str("icon"), o.str("name"), o.str("type").ifEmpty { EXPENSE }, o.optLong("order"))

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

object Backup {
    fun export(d: Data): String {
        val kv = JSONArray()
            .put(JSONObject().put("id", "me").put("v", d.me))
            .put(JSONObject().put("id", "payees").put("v", JSONObject(d.payees)))
        return JSONObject().put("app", "jodngern").put("version", 1)
            .put("tx", JSONArray(d.tx.map { it.toJson() })).put("rec", JSONArray(d.rec.map { it.toJson() }))
            .put("cat", JSONArray(d.cat.map { it.toJson() })).put("kv", kv).toString()
    }

    /** คืน null ถ้าไม่ใช่ไฟล์สำรองของแอพ หรือมีข้อมูลเสียแม้แต่รายการเดียว */
    fun parse(text: String): Data? = runCatching {
        val o = JSONObject(text)
        require(o.getString("app") == "jodngern")
        val tx = o.getJSONArray("tx").objects().map(::txFrom)
        val rec = o.getJSONArray("rec").objects().map(::recFrom)
        val cat = o.getJSONArray("cat").objects().map(::catFrom)
        require(tx.all { it.id.isNotEmpty() && it.type in TYPE_NAMES && it.amount >= 0 && isDate(it.date) })
        require(rec.all { r -> r.id.isNotEmpty() && r.type in TYPE_NAMES && r.amount >= 0 && isDate(r.last) && r.days.all { it in 0..6 } })
        require(cat.all { it.id.isNotEmpty() })
        val kv = o.getJSONArray("kv").objects().associateBy { it.getString("id") }
        val p = kv["payees"]?.optJSONObject("v")
        Data(
            tx, rec, cat.ifEmpty { DEFAULT_CATS }, kv["me"]?.str("v") ?: "",
            p?.keys()?.asSequence()?.associateWith { p.getString(it) } ?: emptyMap(),
        )
    }.getOrNull()
}
