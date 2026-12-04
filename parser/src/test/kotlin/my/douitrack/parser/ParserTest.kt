package my.douitrack.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserTest {
    private val parser = NotificationParser()
    private val t0 = 1_796_000_000_000L // fixed instant

    private fun mae(text: String, at: Long = t0) = parser.parse(Notif("com.maybank2u.life", "MAE", text, at))

    @Test fun amountWithCommasAndSpace() {
        assertEquals(1250.0, NotificationParser.parseAmount("RM 1,250.00")!!, 0.0)
        assertEquals(3.5, NotificationParser.parseAmount("paid rm3.50 at x")!!, 0.0)
        assertEquals(54.9, NotificationParser.parseAmount("MYR 54.90")!!, 0.0)
        assertNull(NotificationParser.parseAmount("RM12"))
    }

    @Test fun sensitiveWordsAreWholeWords() {
        listOf("Your OTP is 1234", "TAC: 998877", "Kod pengesahan", "Enter your PIN", "password reset", "kata laluan")
            .forEach { assertTrue(it, NotificationParser.isSensitive(it)) }
        // substrings must not trigger
        listOf("Paid RM5.00 at PINTU GERBANG", "RM3.00 at TACO BELL", "RM9.00 at CODEX CAFE")
            .forEach { assertTrue(it, !NotificationParser.isSensitive(it)) }
    }

    @Test fun sensitiveNotificationIsNeverReturnedWithText() {
        assertEquals(ParseResult.Sensitive, mae("Your TAC for RM50.00 is 123456"))
    }

    @Test fun dedupeSameMinuteSameId() {
        val a = mae("Payment of RM12.50 to OTWC via DuitNow QR is successful.", t0) as ParseResult.Expense
        val b = mae("Payment of RM12.50 to OTWC via DuitNow QR is successful.", t0 + 20_000) as ParseResult.Expense
        val c = mae("Payment of RM12.50 to OTWC via DuitNow QR is successful.", t0 + 120_000) as ParseResult.Expense
        // t0 is at :20 seconds into the minute → +20s stays in same minute
        assertEquals(a.txn.id, b.txn.id)
        assertNotEquals(a.txn.id, c.txn.id)
    }

    @Test fun dateIsMalaysiaTime() {
        // 2026-11-30T17:30:00Z = 2026-12-01 01:30 in KL
        val r = mae("Payment of RM1.00 to X via DuitNow QR", java.time.Instant.parse("2026-11-30T17:30:00Z").toEpochMilli())
        assertEquals("2026-12-01", (r as ParseResult.Expense).txn.date)
    }

    @Test fun rulesWholeWordLongestWins() {
        val r = CategoryRules.DEFAULT
        assertEquals(Categories.BILLS, r.match("TM UNIFI"))
        assertNull(r.match("ATM WITHDRAWAL XYZ"))           // 'tm' inside ATM must not match
        assertEquals(Categories.FOOD_COFFEE, r.match("Starbucks Utama")) // 'tm' not in Utama either
        assertEquals(Categories.PARKING, r.match("SETEL PARKING SUNWAY")) // longest keyword wins
        assertEquals(Categories.GROCERIES, r.match("99 SPEEDMART 1234"))
        assertEquals(Categories.FOOD_MEALS, r.match("McDonald's Setia Alam"))
    }

    @Test fun disabledSourceIgnored() {
        val r = parser.parse(Notif("com.shopee.my", null, "You paid RM5.00 to KK MART", t0))
        assertEquals(ParseResult.NotWhitelisted, r)
    }

    @Test fun foreignCurrencyKeepsOriginal() {
        val r = mae("Maybank2u: Card Transaction You've just spent USD 21.60 at NETFLIX.COM with your card ending 1234.") as ParseResult.Expense
        assertEquals("USD", r.txn.currency)
        assertEquals(21.60, r.txn.foreignAmount!!, 0.001)
        assertEquals(Math.round(21.60 * NotificationParser.APPROX_MYR_PER_UNIT.getValue("USD") * 100) / 100.0, r.txn.amount, 0.001)
    }

    @Test fun rmStillWinsOverForeign() {
        val m = NotificationParser.parseMoney("RM 92.10 (USD 21.60) at X")!!
        assertEquals("MYR", m.currency)
        assertEquals(92.10, m.value, 0.001)
    }

    @Test fun genericAppUsesItsLabelAsSource() {
        val p = NotificationParser(sources = listOf(SourceApp("com.cimb.octo", Bank.GENERIC, true, "CIMB OCTO")))
        val r = p.parse(Notif("com.cimb.octo", "Payment", "You have successfully paid RM15.50 to KK MART BANGI.", t0)) as ParseResult.Expense
        assertEquals("CIMB OCTO", r.txn.source)
        assertEquals(Categories.GROCERIES, r.txn.category)
    }

    @Test fun terimaKasihIsNotIncoming() {
        val r = mae("Pembayaran RM10.00 kepada KEDAI MAKAN ALI berjaya. Terima kasih.")
        assertTrue(r.toString(), r is ParseResult.Expense)
    }
}
