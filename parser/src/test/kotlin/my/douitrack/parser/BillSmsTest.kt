package my.douitrack.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Telco / utility SMS confirming a bill you paid must be spending, not income. */
class BillSmsTest {
    private val sms = SourceApp("com.google.android.apps.messaging", Bank.GENERIC, label = "Messages")
    private val parser = NotificationParser(sources = Sources.DEFAULT + sms)

    @Test fun telcoPaymentReceivedIsABill() {
        val r = parser.parse(Notif(sms.packageName, "62033UMob",
            "RM0: Please be informed that your payment of RM135.70 was received and updated on 16/12/2026 Kindly check your payment status via the MyUMobile App.",
            1_797_400_000_000L))
        assertTrue("expected expense, got $r", r is ParseResult.Expense)
        val t = (r as ParseResult.Expense).txn
        assertEquals(135.70, t.amount, 0.001)
        assertEquals("UMob", t.merchant)
        assertEquals(Categories.BILLS, t.category)
    }

    @Test fun moneyReceivedIsStillIncome() {
        val r = parser.parse(Notif(sms.packageName, "Bank", "You have received RM 50.00 from ALI BIN ABU", 1_797_400_000_000L))
        assertTrue("expected income, got $r", r is ParseResult.Expense && r.txn.category == Categories.INCOME)
    }
}
