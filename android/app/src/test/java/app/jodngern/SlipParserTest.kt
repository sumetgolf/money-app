package app.jodngern

import app.jodngern.SlipParser.Qr
import app.jodngern.SlipParser.Result
import org.junit.Assert.assertEquals
import org.junit.Test

/** ค่าที่คาดไว้ได้จากการรัน slip.js ของเว็บแอพกับข้อความชุดเดียวกัน (ชื่อและเลขเป็นข้อมูลสมมติ) */
class SlipParserTest {
    private val qrK = "0041000600000101030040220016363143012APP012345102TH9104ABCD"
    private val qrKtb = "0032000600000101030060211A12345678905102TH"
    private fun parse(text: String, qr: String = "") = SlipParser.parse(text, SlipParser.parseQr(qr), "2026-12-29", "สมชาย ใจดี")

    @Test fun qr() {
        assertEquals(Qr("004", "016363143012APP01234"), SlipParser.parseQr(qrK))
        assertEquals(Qr("006", "A1234567890"), SlipParser.parseQr(qrKtb))
        assertEquals(Qr(), SlipParser.parseQr(""))
        assertEquals(Qr(), SlipParser.parseQr("https://example.com"))
    }

    @Test fun expenseWithKbankQr() = assertEquals(
        Result(EXPENSE, 125050, "1,250.50", 0, "ร้านกาแฟดี", "2026-12-29", "14:30", true, "016363143012APP01234"),
        parse("โอนเงินสำเร็จ\n29 ธ.ค. 69 14:30 น.\nนาย สมชาย ใ\nธ.กสิกรไทย\nxxx-x-x1234-x\nร้านกาแฟดี\nxxx-x-x5678-x\nเลขที่รายการ:\n016363143012APP01234\nจำนวน:\n1,250.50 บาท\nค่าธรรมเนียม:\n0.00 บาท", qrK),
    )

    @Test fun expenseWithFee() = assertEquals(
        Result(EXPENSE, 50000, "500.00", 1000, "น.ส. สมหญิง ร", "2026-01-05", "09:05", true, ""),
        parse("โอนเงินสำเร็จ\n5 ม.ค. 69 09:05 น.\nนาย สมชาย ใ\nธ.กสิกรไทย\nxxx-x-x1234-x\nน.ส. สมหญิง ร\nxxx-x-x5678-x\nจำนวน:\n500.00 บาท\nค่าธรรมเนียม:\n10.00 บาท"),
    )

    /** โอนจากกรุงไทยของตัวเองเข้ากสิกร นับเป็นรายรับ */
    @Test fun ownKrungthaiToKbankIsIncome() = assertEquals(
        Result(INCOME, 2000000, "20,000.00", 0, "นาย สมชาย ใจดี", "2026-12-25", "08:15", true, "A1234567890"),
        parse("โอนเงินสำเร็จ\n25 ธ.ค. 2569 - 08:15\nนาย สมชาย ใจดี\nกรุงไทย\nXXX-X-XX123-4\nนาย สมชาย ใจดี\nกสิกรไทย\nXXX-X-XX567-8\nจำนวนเงิน 20,000.00 บาท\nค่าธรรมเนียม 0.00 บาท", qrKtb),
    )

    @Test fun ownKbankToOwnAccountIsTransfer() = assertEquals(
        Result(TRANSFER, 30000, "300.00", 0, "นาย สมชาย ใ", "2026-12-25", "08:15", true, ""),
        parse("โอนเงินสำเร็จ\n25 ธ.ค. 69 08:15 น.\nนาย สมชาย ใ\nธ.กสิกรไทย\nxxx-x-x1234-x\nนาย สมชาย ใ\nxxx-x-x5678-x\nจำนวน:\n300.00 บาท"),
    )

    @Test fun notASlip() = assertEquals(
        Result(EXPENSE, null, "", 0, "", "2026-12-29", "", false, ""), parse("hello world"),
    )

    @Test fun normMatchesWebApp() = assertEquals(
        listOf("สมชายใจด", "สมหญงร", "7ELEVENสาขา1"),
        listOf("นาย สมชาย ใจดี", "น.ส. สมหญิง ร", "7-ELEVEN สาขา 1").map(SlipParser::norm),
    )
}
