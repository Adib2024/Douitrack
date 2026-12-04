package my.douitrack.parser

/** A notification as seen by the listener (only the fields we need). */
data class Notif(
    val packageName: String,
    val title: String?,
    val text: String?,
    /** epoch millis when the notification was posted */
    val postedAt: Long,
)

data class Txn(
    val id: String,
    /** yyyy-MM-dd in Malaysia time */
    val date: String,
    /** positive = spending, negative = refund/reversal */
    val amount: Double,
    val merchant: String?,
    val category: String,
    val source: String,
    val raw: String,
    /** ISO code of what the notification showed; amount above is always MYR. */
    val currency: String = "MYR",
    /** Original amount when currency != MYR (converted with an approximate rate; the server re-converts with the day's rate). */
    val foreignAmount: Double? = null,
)

sealed interface ParseResult {
    /** A transaction to upload. */
    data class Expense(val txn: Txn) : ParseResult

    /** Recognised but not spending (incoming money, no amount, ...). Raw text may be logged locally. */
    data class Skipped(val reason: String) : ParseResult

    /** Contains a secret (OTP/TAC/PIN...). Must never be stored or sent — not even locally. */
    data object Sensitive : ParseResult

    /** Package isn't whitelisted. Nothing about it is stored. */
    data object NotWhitelisted : ParseResult
}

object Categories {
    const val FOOD_MEALS = "Food - Meals"
    const val FOOD_COFFEE = "Food - Coffee"
    const val GROCERIES = "Groceries"
    const val FUEL = "Fuel"
    const val TOLL = "Toll"
    const val PARKING = "Parking"
    const val SUBS = "Subs"
    const val BILLS = "Bills"
    const val SHOPPING = "Shopping"
    const val MISC = "Misc"
    const val UNVERIFIED = "Unverified - check"
    const val CAR = "Car"
    const val MEDICAL = "Medical & personal care"
    const val TRAVEL = "Travel"
    const val RENT = "Rent"
    const val TRANSFER_OWN = "Transfer - own"
    const val INVESTMENT = "Investment"
    const val INCOME = "Income"

    /** category -> budget line; null = out of budget (tracked, not counted). */
    val BUDGET_LINE: Map<String, String?> = linkedMapOf(
        FOOD_MEALS to "Makan", FOOD_COFFEE to "Makan", GROCERIES to "Makan",
        FUEL to "Minyak & tol", TOLL to "Minyak & tol", PARKING to "Minyak & tol",
        SUBS to "Bil & langganan", BILLS to "Bil & langganan",
        SHOPPING to "Lain-lain", MISC to "Lain-lain", UNVERIFIED to "Lain-lain",
        CAR to "Kereta & kesihatan", MEDICAL to "Kereta & kesihatan",
        TRAVEL to null, RENT to null, TRANSFER_OWN to null, INVESTMENT to null, INCOME to null,
    )

    val ALL: List<String> = BUDGET_LINE.keys.toList()

    val BUDGETS: Map<String, Double> = linkedMapOf(
        "Makan" to 600.0, "Minyak & tol" to 200.0, "Bil & langganan" to 120.0,
        "Lain-lain" to 300.0, "Kereta & kesihatan" to 450.0,
    )
}
