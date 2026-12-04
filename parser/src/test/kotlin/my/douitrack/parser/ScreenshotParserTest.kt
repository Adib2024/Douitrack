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

    /** Long receipt photo: many priced lines, subtotal, SST, rounding, cash and change. */
    @Test fun longReceipt() {
        var y = 40
        val l = ArrayList<OcrLine>()
        fun left(t: String) { l += OcrLine(t, 60, y, 60 + t.length * 18, y + 30) }
        fun row(name: String, price: String) { left(name); l += OcrLine(price, 600, y + 2, 700, y + 30); y += 44 }
        left("TAX INVOICE"); y += 44
        left("RESTORAN SRI MELAKA MAJU (SA0123456-X)"); y += 44
        left("No 12, Jalan SS2/24, Petaling Jaya"); y += 44
        left("Date: 04-12-2026  Time: 12:41"); y += 44
        left("Table: 7   Cashier: Ali"); y += 60
        row("2 x Roti canai", "3.00")
        row("Nasi lemak ayam", "11.50")
        row("Teh tarik", "2.80")
        row("Milo ais 2 x 3.50", "7.00")
        y += 20
        row("Subtotal", "24.30")
        row("SST 6%", "1.46")
        row("Rounding Adj", "-0.01")
        row("TOTAL", "25.75")
        row("CASH", "50.00")
        row("CHANGE", "24.25")
        val r = ScreenshotParser.parse(l, today)
        assertEquals(1, r.size)
        val t = r[0]
        assertTrue(t.isReceipt)
        assertEquals(25.75, t.amount, 0.001)
        assertEquals("RESTORAN SRI MELAKA MAJU", t.merchant)
        assertEquals(LocalDate.of(2026, 12, 4), t.date)
        assertEquals(listOf("Roti canai ×2 3.00", "Nasi lemak ayam 11.50", "Teh tarik 2.80", "Milo ais ×2 7.00"), t.items)
        assertEquals("Roti canai ×2 3.00, Nasi lemak ayam 11.50, Teh tarik 2.80, Milo ais ×2 7.00", t.itemsNote)
    }

    @Test fun receiptGrandTotalAndNamedDate() {
        val r = ScreenshotParser.parse(listOf(
            OcrLine("99 SPEEDMART", 100, 40, 500, 80),
            OcrLine("2 Dec 2026 18:22", 100, 90, 500, 120),
            OcrLine("MAGGI KARI 5S 7.20", 100, 200, 700, 230),
            OcrLine("TOTAL EXCL SST RM 7.20", 100, 300, 700, 330),
            OcrLine("GRAND TOTAL RM 7.20", 100, 340, 700, 370),
        ), today)
        assertEquals(7.20, r[0].amount, 0.001)
        assertEquals(LocalDate.of(2026, 12, 2), r[0].date)
        assertEquals(listOf("MAGGI KARI 5S 7.20"), r[0].items)
    }

    @Test fun dateHeaders() {
        assertEquals(today, ScreenshotParser.parseDateHeader("Today", today))
        assertEquals(LocalDate.of(2026, 12, 2), ScreenshotParser.parseDateHeader("2 Dec 2026", today))
        assertEquals(LocalDate.of(2026, 12, 2), ScreenshotParser.parseDateHeader("Wed, 2 Dec 2026", today))
    }
}
