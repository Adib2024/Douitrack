package my.douitrack.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real notifications (names, numbers and emails removed) that were wrongly counted as spending. */
class RealSamplesTest {
    private val sources = Sources.DEFAULT + listOf(
        SourceApp("com.google.android.apps.walletnfcrel", Bank.GENERIC, label = "Wallet"),
        SourceApp("co.bitx.android.wallet", Bank.GENERIC, label = "Luno"),
    )
    private val parser = NotificationParser(sources, ownNames = listOf("ALI BIN ABU"))
    private val t0 = 1_796_000_000_000L
    private fun p(pkg: String, title: String?, text: String) = parser.parse(Notif(pkg, title, text, t0))
    private fun skipped(r: ParseResult) = assertTrue(r.toString(), r is ParseResult.Skipped)

    @Test fun cryptoPriceAlertIsNotSpending() =
        skipped(p("co.bitx.android.wallet", "Price jump for XRP", "Now trading at MYR 3.22. Check your portfolio"))

    @Test fun setelHoldIsTheFuelCharge() {
        val t = (p("com.setel.mobile", "RM35.83 is temporarily on hold",
            "You'll only be charged for the actual fuel you pump. Any unused amount will be returned to your debit or credit card.") as ParseResult.Expense).txn
        assertEquals(35.83, t.amount, 0.0); assertEquals(Categories.FUEL, t.category)
    }

    @Test fun setelCompletedStillCounts() {
        val r = p("com.setel.mobile", "Fuelling completed!", "You've paid RM14.75 using your bank card and earned 14 Mesra Rewards points.")
        assertEquals(14.75, (r as ParseResult.Expense).txn.amount, 0.0)
    }

    @Test fun moneyFromYourselfIsNotIncome() =
        skipped(p("my.com.tngdigital.ewallet", "You've received money!",
            "Ali Bin Abu has transferred RM 300.00 to you. Tap here to check the transaction details."))

    @Test fun moneyFromSomeoneElseIsIncome() {
        val r = p("my.com.tngdigital.ewallet", "You've received money!", "Ahmad Bin Ismail has transferred RM 50.00 to you.")
        val t = (r as ParseResult.Expense).txn
        assertEquals(Categories.INCOME, t.category); assertEquals("Ahmad Bin Ismail", t.merchant)
    }

    @Test fun tollGetsTollCategory() {
        val t = (p("my.com.tngdigital.ewallet", "Successful Toll Payment",
            "RM 24.60 was deducted via RFID for toll payment on 07-Dec-2026 15:50") as ParseResult.Expense).txn
        assertEquals(Categories.TOLL, t.category); assertEquals("Toll", t.merchant)
    }

    @Test fun phoneWalletTapIsCardSpending() {
        val t = (p("com.google.android.apps.walletnfcrel", "Maybank MasterCard Ikhwan Plat", "CBTL-PRD MYR 11.80") as ParseResult.Expense).txn
        assertEquals(11.80, t.amount, 0.0); assertEquals("CBTL-PRD", t.merchant)
        assertEquals(Categories.FOOD_COFFEE, t.category); assertEquals("Maybank CC", t.source)
    }

    @Test fun pluralShopNameMatchesRule() {
        val t = (p("com.maybank2u.life", "Maybank2u: Card Transaction",
            "You've just spent RM 74.75 at McDonalds 1234567 Kulim MYS with your MasterCard Ikhwan Platinum ending 1234.") as ParseResult.Expense).txn
        assertEquals(Categories.FOOD_MEALS, t.category)
    }
}
