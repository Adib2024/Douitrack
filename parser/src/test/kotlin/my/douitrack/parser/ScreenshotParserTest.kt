package my.douitrack.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Layout modelled on the real MAE "Transaction History" screenshots (coordinates in px). */
class ScreenshotParserTest {
    private val today = LocalDate.of(2026, 12, 4)
    private var y = 0
    private val lines = ArrayList<OcrLine>()
    private fun header(t: String) { y += 60; lines += OcrLine(t, 58, y, 300, y + 36); y += 50 }
    private fun row(vararg desc: String, amount: String) {
        val top = y
        desc.forEach { lines += OcrLine(it, 58, y, 600, y + 34); y += 46 }
        val mid = (top + y) / 2
        lines += OcrLine(amount, 650, mid - 17, 800, mid + 17)
        y += 40
    }

    @Test fun maeHistory() {
        lines += OcrLine("Transactions", 330, 140, 590, 190)
        lines += OcrLine("Transaction History", 120, 340, 450, 390)
        y = 480
        header("Yesterday")
        row("DUITNOW QR WANARMANSALIMIBI", "NSY*2071752371", amount = "-RM 9.00")
        row("2124613924 MBBQR2043098", "*11114174790459", amount = "-RM 2.00")
        row("DUITNOW QR POUHASIKIN", "*2070741175", amount = "-RM 4.00")
        header("2 Dec 2026")
        row("DUITNOW QR BLACKDOTSTORE", "*2075685867", amount = "-RM 60.00")
        row("00 MASTERCARD ISLAMIC", "*XXXX-XXXX-XXXX", amount = "-RM 15.91")
        header("30 Nov 2026")
        row("MBB CT- MUHAMMAD ADIB", "AHNAF*Fund Transfer", amount = "RM 600.00")

        val r = ScreenshotParser.parse(lines, today)
        assertEquals(6, r.size)
        assertEquals(LocalDate.of(2026, 12, 3), r[0].date)
        assertEquals(9.00, r[0].amount, 0.001)
        assertEquals("WANARMANSALIMIBI NSY", r[0].merchant)
        assertTrue(r[0].isQr)
        assertEquals("MBBQR2043098", r[1].merchant)
        assertEquals("POUHASIKIN", r[2].merchant)
        assertEquals(LocalDate.of(2026, 12, 2), r[3].date)
        assertEquals("BLACKDOTSTORE", r[3].merchant)
        assertEquals("00 MASTERCARD ISLAMIC", r[4].merchant)
        assertFalse(r[4].income)
        assertTrue("RM without minus is money in", r[5].income)
        assertEquals(LocalDate.of(2026, 11, 30), r[5].date)
        assertEquals("MUHAMMAD ADIB AHNAF", r[5].merchant)
    }

    @Test fun receiptTotal() {
        val r = ScreenshotParser.parse(listOf(
            OcrLine("RESTORAN NASI KANDAR PELITA", 100, 50, 700, 90),
            OcrLine("03/12/2026 13:05", 100, 100, 500, 130),
            OcrLine("Nasi kandar ayam", 100, 200, 400, 230), OcrLine("12.50", 600, 200, 700, 230),
            OcrLine("Teh tarik", 100, 240, 400, 270), OcrLine("2.80", 600, 240, 700, 270),
            OcrLine("TOTAL", 100, 320, 250, 360), OcrLine("RM 15.30", 560, 320, 700, 360),
        ), today)
        assertEquals(1, r.size)
        assertEquals(15.30, r[0].amount, 0.001)
        assertEquals("RESTORAN NASI KANDAR PELITA", r[0].merchant)
        assertEquals(LocalDate.of(2026, 12, 3), r[0].date)
    }

    @Test fun dateHeaders() {
        assertEquals(today, ScreenshotParser.parseDateHeader("Today", today))
        assertEquals(LocalDate.of(2026, 12, 2), ScreenshotParser.parseDateHeader("2 Dec 2026", today))
        assertEquals(LocalDate.of(2026, 12, 2), ScreenshotParser.parseDateHeader("Wed, 2 Dec 2026", today))
    }
}
