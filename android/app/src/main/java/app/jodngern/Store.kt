package app.jodngern

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import java.io.File

/** ฐานข้อมูลในเครื่อง เรียกจาก background thread เท่านั้น */
class Store private constructor(private val ctx: Context) : SQLiteOpenHelper(ctx, "money.db", null, 1) {
    companion object {
        @Volatile private var one: Store? = null
        fun get(c: Context) = one ?: synchronized(this) { one ?: Store(c.applicationContext).also { one = it } }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE doc(store TEXT NOT NULL, id TEXT NOT NULL, json TEXT NOT NULL, PRIMARY KEY(store, id))")
        DEFAULT_CATS.forEach { put(db, "cat", it.id, it.toJson()) }
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit

    private fun put(db: SQLiteDatabase, store: String, id: String, o: JSONObject) {
        val v = ContentValues().apply { put("store", store); put("id", id); put("json", o.toString()) }
        db.insertWithOnConflict("doc", null, v, SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) }
    }

    private fun del(db: SQLiteDatabase, store: String, id: String) {
        db.delete("doc", "store=? AND id=?", arrayOf(store, id))
    }

    /** เขียนพร้อมกันทั้งชุด สำเร็จหมดหรือไม่เขียนเลย */
    private fun <T> write(block: (SQLiteDatabase) -> T): T = synchronized(this) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    private fun docs(db: SQLiteDatabase, store: String): List<JSONObject> =
        db.rawQuery("SELECT json FROM doc WHERE store=?", arrayOf(store)).use { c ->
            buildList { while (c.moveToNext()) add(JSONObject(c.getString(0))) }
        }

    fun load(): Data = synchronized(this) {
        val db = writableDatabase
        val kv = docs(db, "kv").associateBy { it.getString("id") }
        val p = kv["payees"]?.optJSONObject("v")
        Data(
            docs(db, "tx").map(::txFrom), docs(db, "rec").map(::recFrom), docs(db, "cat").map(::catFrom),
            kv["me"]?.optString("v") ?: "", p?.keys()?.asSequence()?.associateWith { p.getString(it) } ?: emptyMap(),
            kv["lastBackup"]?.optString("v") ?: "",
        )
    }

    private fun kv(db: SQLiteDatabase, id: String, v: Any) = put(db, "kv", id, JSONObject().put("id", id).put("v", v))
    fun setKv(id: String, v: String) = write { kv(it, id, v) }

    fun saveTx(list: List<Tx>, payees: Map<String, String>) = write { db ->
        list.forEach { put(db, "tx", it.id, it.toJson()) }
        kv(db, "payees", JSONObject(payees))
    }

    fun deleteTx(id: String) {
        write { del(it, "tx", id) }
        slip(id).delete()
    }

    fun saveRec(r: Rec) = write { put(it, "rec", r.id, r.toJson()) }
    fun deleteRec(id: String) = write { del(it, "rec", id) }
    fun saveCat(c: Cat) = write { put(it, "cat", c.id, c.toJson()) }
    fun deleteCat(id: String) = write { del(it, "cat", id) }

    /** ลงรายการประจำที่ถึงกำหนด คืนจำนวนที่ลง เรียกซ้ำกี่ครั้งก็ไม่ลงซ้ำ */
    fun runRecurring(now: String = today()): Int = write { db ->
        val (tx, moved) = dueRecurring(docs(db, "rec").map(::recFrom), now)
        tx.forEach { put(db, "tx", it.id, it.toJson()) }
        moved.forEach { put(db, "rec", it.id, it.toJson()) }
        tx.size
    }

    /** กู้คืน: แทนที่ข้อมูลทั้งหมด */
    fun replaceAll(d: Data) = write { db ->
        db.delete("doc", null, null)
        d.tx.forEach { put(db, "tx", it.id, it.toJson()) }
        d.rec.forEach { put(db, "rec", it.id, it.toJson()) }
        d.cat.forEach { put(db, "cat", it.id, it.toJson()) }
        kv(db, "me", d.me)
        kv(db, "payees", JSONObject(d.payees))
    }

    /* ---------- รูปสลิป ---------- */
    fun slip(id: String) = File(File(ctx.filesDir, "slips").apply { mkdirs() }, id.replace(Regex("[^A-Za-z0-9-]"), "_") + ".jpg")
}
