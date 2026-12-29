package app.jodngern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private fun tx(date: String, amount: Long, type: String = EXPENSE, cat: String = "food", source: String = "manual") =
        Tx("$date-$amount-$type", type, amount, cat, date = date, source = source)

    @Test fun money() {
        assertEquals("1,250.50", baht(125050))
        assertEquals("20,000", baht(2000000))
        assertEquals("-5", baht(-500))
        assertEquals(125050L, parseBaht("1,250.50"))
        assertEquals(5000L, parseBaht("50."))
        listOf("", "0", "-5", "abc", "1.2.3").forEach { assertNull(it, parseBaht(it)) }
        assertEquals("50", amountText(5000))
        assertEquals("50.25", amountText(5025))
    }

    @Test fun thaiDates() {
        assertEquals("อ. 29 ธ.ค. 69", thDate("2026-12-29"))
        assertEquals("ธันวาคม 2569", thMonth("2026-12"))
        assertEquals("2026-12", addMonths("2027-01", -1))
        assertEquals("จ พ อา", daysText(setOf(0, 1, 3)))
    }

    @Test fun recurringFillsMissedDaysOnce() {
        // 2026-12-24 = พฤหัส ถึง 2026-12-29 = อังคาร: จ-ศ จึงได้ ศุกร์ จันทร์ อังคาร
        val r = Rec("a", EXPENSE, "ข้าวเที่ยง", 5000, "food", setOf(1, 2, 3, 4, 5), true, "2026-12-24")
        val (list, moved) = dueRecurring(listOf(r), "2026-12-29")
        assertEquals(listOf("2026-12-25", "2026-12-28", "2026-12-29"), list.map { it.date })
        assertEquals("rec-a-2026-12-25", list[0].id)
        assertEquals("2026-12-29", moved.single().last)
        assertTrue(dueRecurring(moved, "2026-12-29").first.isEmpty())
        assertTrue(dueRecurring(listOf(r.copy(active = false)), "2026-12-29").first.isEmpty())
    }

    @Test fun monthComparesSameDays() {
        val s = monthSummary(
            listOf(tx("2026-12-01", 10000), tx("2026-12-05", 5000, cat = "travel"), tx("2026-12-05", 90000, INCOME, "salary"),
                tx("2026-12-05", 70000, TRANSFER, ""), tx("2026-11-03", 2000), tx("2026-11-20", 99900)),
            "2026-12", "2026-12-10",
        )
        assertEquals(15000L, s.out)
        assertEquals(90000L, s.income)
        assertEquals(2000L, s.prevOut)
        assertEquals(31, s.perDay.size)
        assertEquals(5000L, s.perDay[4])
        assertEquals(listOf("food" to 10000L, "travel" to 5000L), s.outCats)
    }

    @Test fun categoryGuessAndLearning() {
        val d = Data(cat = DEFAULT_CATS)
        assertEquals("travel", guessCat(d, "BTS สยาม", EXPENSE))
        assertEquals("other", guessCat(d, "ไม่รู้จัก", EXPENSE))
        assertEquals("salary", guessCat(d, "สมชาย", INCOME))
        val learned = learn(emptyMap(), listOf(tx("2026-12-01", 1).copy(payee = "ป้าแดง", cat = "family")))
        assertEquals("family", guessCat(d.copy(payees = learned), "ป้าแดง", EXPENSE))
    }

    @Test fun duplicateSlip() {
        val t = tx("2026-12-01", 51000, source = "slip").copy(time = "10:00", fee = 1000)
        assertTrue(sameSlip(t, "", "2026-12-01", "10:00", 50000))
        assertFalse(sameSlip(t, "", "2026-12-01", "10:01", 50000))
        assertTrue(sameSlip(t.copy(ref = "X"), "X", "2026-12-02", "", 1))
        assertFalse(sameSlip(t.copy(ref = "X"), "Y", "2026-12-01", "10:00", 50000))
    }

    @Test fun backupRoundTrip() {
        val d = Data(
            listOf(tx("2026-12-01", 125050).copy(payee = "ร้าน \"ก\"", ref = "R1", fee = 1000)),
            listOf(Rec("a", INCOME, "ค่าเช่า", 100, "extra", setOf(0, 6), false, "2026-12-01")),
            DEFAULT_CATS, "สมชาย ใจดี", mapOf("expense|กข" to "food"),
        )
        assertEquals(d, Backup.parse(Backup.export(d)))
    }

    @Test fun readsWebAppBackup() {
        val web = """{"app":"jodngern","version":1,
          "tx":[{"id":"m1","type":"expense","amount":50.25,"cat":"food","payee":"ข้าว","note":"","date":"2026-12-28","time":"","source":"manual"},
                {"id":"m2","type":"expense","amount":510,"fee":10,"cat":"other","payee":"ก","note":"","date":"2026-12-28","time":"09:05","ref":"","source":"slip"}],
          "rec":[{"id":"r1","type":"expense","name":"ข้าวเที่ยง","amount":50,"cat":"food","days":[1,2,3],"active":true,"last":"2026-12-28"}],
          "cat":[{"id":"food","icon":"🍚","name":"อาหาร","type":"expense","order":0}],
          "kv":[{"id":"me","v":"สมชาย ใจดี"},{"id":"payees","v":{"expense|ขาว":"food"}}]}"""
        val d = Backup.parse(web)!!
        assertEquals(listOf(5025L, 51000L), d.tx.map { it.amount })
        assertEquals(1000L, d.tx[1].fee)
        assertEquals(setOf(1, 2, 3), d.rec.single().days)
        assertEquals("สมชาย ใจดี", d.me)
        assertEquals("food", d.payees["expense|ขาว"])
    }

    @Test fun rejectsBadBackup() {
        assertNull(Backup.parse("hello"))
        assertNull(Backup.parse("""{"app":"other","tx":[],"rec":[],"cat":[],"kv":[]}"""))
        assertNull(Backup.parse("""{"app":"jodngern","tx":[{"id":"a","type":"expense","amount":1,"date":"2026-13-40"}],"rec":[],"cat":[],"kv":[]}"""))
    }
}
