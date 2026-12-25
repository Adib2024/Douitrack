package my.douitrack.parser

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Turns a bank/payment notification into a [ParseResult]. Pure JVM — no Android deps.
 *
 * Order matters:
 *  1. whitelist  2. secrets (OTP/TAC/PIN...) dropped  3. amount  4. incoming money skipped
 *  5. merchant  6. own-transfer / card-payment detection  7. category  8. dedupe id
 */
class NotificationParser(
    private val sources: List<SourceApp> = Sources.DEFAULT,
    private val rules: CategoryRules = CategoryRules.DEFAULT,
    /** Names that mean "me" — any payment/transfer whose payee contains one is Transfer - own. Use your full name. */
    private val ownNames: List<String> = emptyList(),
    private val zone: ZoneId = MY_ZONE,
) {
    private val tngTracked = sources.any { it.bank == Bank.TNG && it.enabled }

    fun parse(n: Notif): ParseResult {
        val src = sources.firstOrNull { it.enabled && it.packageName == n.packageName }
            ?: return ParseResult.NotWhitelisted
        val raw = listOfNotNull(n.title?.trim(), n.text?.trim())
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("\n")
        if (raw.isBlank()) return ParseResult.Skipped("empty")
        if (isSensitive(raw)) return ParseResult.Sensitive

        val money = parseMoney(raw) ?: return ParseResult.Skipped("no amount")
        val amount = money.myr ?: return ParseResult.Skipped("unsupported currency ${money.currency}")
        val lower = raw.lowercase(Locale.ROOT)
        val refund = REFUND.containsMatchIn(lower)
        // Wallet/shopping apps advertise with amounts ("RM5 off!"); only confirmations are real.
        if (AD.containsMatchIn(lower)) return ParseResult.Skipped("promotion")
        if (PROMO.containsMatchIn(lower) && !CONFIRMED.containsMatchIn(lower)) return ParseResult.Skipped("promotion")
        // "Your payment of RM135.70 was received" (telco / utility SMS) is a bill YOU paid, not money in.
        val billPaid = BILL_PAID.containsMatchIn(lower)
        if (!refund && !billPaid && INCOMING.containsMatchIn(lower)) return incoming(n, src, raw, lower, money)
        if (amount == 0.0) return ParseResult.Skipped("zero amount")
        // Phone wallet tap (Google Wallet): title is the card, text "MERCHANT MYR 29.20".
        val tap = if (CARD_NAME.containsMatchIn(n.title.orEmpty().lowercase(Locale.ROOT))) TAP.find(n.text.orEmpty().trim()) else null
        // Spending only counts when the notification says it happened ("paid", "spent", "successful"…);
        // a price in an advert or reminder ("Just RM6.50/month…") is not a payment.
        // Banks only send alerts; wallet and shopping apps also send adverts, so those need the confirmation.
        if (!refund && tap == null && src.bank !in BANKS && !billPaid && !CONFIRMED.containsMatchIn(lower)) return ParseResult.Skipped("not a payment confirmation")
        if (src.bank == Bank.TNG && RELOAD.containsMatchIn(lower)) return ParseResult.Skipped("wallet reload")
        // Setel's "RM35.83 is temporarily on hold" is the fuel you pumped (its history shows that charge); the card's
        // own RM40 hold for it is paired with it on the server. Other apps' holds are not charges yet.
        if (src.bank != Bank.SETEL && HOLD.containsMatchIn(lower)) return ParseResult.Skipped("amount on hold, not charged yet")

        val isQr = QR.containsMatchIn(lower)
        val isTransfer = !isQr && TRANSFER.containsMatchIn(lower)
        val isCard = CARD.containsMatchIn(lower)
        val savings = SAVINGS.containsMatchIn(lower)
        val merchant = when {
            savings && src.bank == Bank.MAE -> "MAE Tabung"
            tap != null -> clean(tap.groupValues[1])
            TOLL.containsMatchIn(lower) && extractMerchant(raw, refund) == null -> "Toll"
            billPaid -> n.title?.replace(Regex("^[^A-Za-z]+"), "")?.trim()?.takeIf { it.length >= 2 } ?: extractMerchant(raw, refund)
            else -> extractMerchant(raw, refund) ?: if (src.bank == Bank.SETEL) "Setel" else null
        }

        // Reloading TNG from a bank/card is moving my own money when TNG spending is tracked itself.
        val tngReload = tngTracked && src.bank != Bank.TNG && RELOAD.containsMatchIn(lower) && TNG.containsMatchIn(lower)
        val own = savings || tngReload || isOwnTransfer(lower, merchant, isTransfer)
        val category = when {
            own -> Categories.TRANSFER_OWN
            else -> rules.match(merchant)
                ?: when {
                    src.bank == Bank.SETEL && lower.contains("parking") -> Categories.PARKING
                    src.bank == Bank.SETEL -> Categories.FUEL
                    isTransfer || PERSON.containsMatchIn(merchant.orEmpty().lowercase(Locale.ROOT)) -> Categories.UNVERIFIED
                    else -> Categories.MISC
                }
        }
        val source = when (src.bank) {
            Bank.MAE -> when {
                savings -> "MAE"
                isQr -> "MAE QR"
                isTransfer || own -> "MAE Transfer"
                // Maybank card alerts (incl. Samsung Wallet taps) arrive through the MAE app.
                isCard -> if (lower.contains("debit")) "MAE Debit" else "Maybank CC"
                else -> "MAE"
            }
            Bank.MAYBANK -> if (isCard) "Maybank CC" else "M2U"
            Bank.PBB -> if (isCard) "PB CC" else "PB"
            else -> if (tap != null && CARD_NAME.containsMatchIn(lower)) cardSource(n.title.orEmpty()) ?: (src.label ?: src.bank.label)
                else src.label ?: src.bank.label
        }

        val signed = if (refund) -amount else amount
        val time = Instant.ofEpochMilli(n.postedAt).atZone(zone)
        val id = dedupeId(n.packageName, signed, merchant, time.format(MINUTE))
        return ParseResult.Expense(
            Txn(
                id = id,
                date = time.format(DateTimeFormatter.ISO_LOCAL_DATE),
                amount = signed,
                merchant = merchant,
                category = category,
                source = source,
                raw = raw,
                currency = money.currency,
                foreignAmount = if (money.currency == "MYR") null else (if (refund) -money.value else money.value),
            )
        )
    }

    @Suppress("UNUSED_PARAMETER")
    /** Money in: recorded as Income, except card-bill credits, own-account moves and wallet reloads. */
    private fun incoming(n: Notif, src: SourceApp, raw: String, lower: String, money: Money): ParseResult {
        if (CARD.containsMatchIn(lower)) return ParseResult.Skipped("card payment received")
        if (OWN_ACCOUNT.containsMatchIn(lower) || RELOAD.containsMatchIn(lower) || SAVINGS.containsMatchIn(lower))
            return ParseResult.Skipped("own money moved")
        val payer = (PAYER.findAll(raw) + SENDER.findAll(raw)).mapNotNull { m -> m.groupValues[1].takeIf { it.isNotBlank() } }
            .map { it.replace(Regex("\\s+"), " ").trim().trim('.', ',', ' ').take(80) }
            .firstOrNull { !BAD_START.containsMatchIn(it) }
        val p = payer?.lowercase(Locale.ROOT)
        if (p != null && ownNames.any { it.isNotBlank() && p.contains(it.trim().lowercase(Locale.ROOT)) })
            return ParseResult.Skipped("from own account")
        val amount = money.myr ?: return ParseResult.Skipped("unsupported currency ${money.currency}")
        val time = Instant.ofEpochMilli(n.postedAt).atZone(zone)
        return ParseResult.Expense(
            Txn(
                id = dedupeId(n.packageName, amount, payer, time.format(MINUTE)),
                date = time.format(DateTimeFormatter.ISO_LOCAL_DATE),
                amount = amount,
                merchant = payer,
                category = Categories.INCOME,
                source = src.label ?: src.bank.label,
                raw = raw,
                currency = money.currency,
                foreignAmount = if (money.currency == "MYR") null else money.value,
            )
        )
    }

    private fun isOwnTransfer(lower: String, merchant: String?, isTransfer: Boolean): Boolean {
        if (OWN_ACCOUNT.containsMatchIn(lower)) return true
        // Paying a credit card from MAE/M2U: the card's own alerts already count the spending.
        if (CARD_PAYMENT.containsMatchIn(lower)) return true
        val m = merchant?.lowercase(Locale.ROOT) ?: return false
        if (CARD_PAYEE.containsMatchIn(m)) return true
        if (ownNames.any { it.isNotBlank() && m.contains(it.trim().lowercase(Locale.ROOT)) }) return true
        return false
    }

    companion object {
        val MY_ZONE: ZoneId = ZoneId.of("Asia/Kuala_Lumpur")
        private val MINUTE = DateTimeFormatter.ofPattern("yyyyMMddHHmm")

        /** Anything that looks like a secret. Checked before anything is stored. */
        private val SENSITIVE = Regex(
            "\\b(otp|tac|kod|code|pin|password|passcode|kata\\s*laluan)\\b",
            RegexOption.IGNORE_CASE,
        )
        private val AMOUNT = Regex("(?:RM|MYR)\\s?([\\d,]+\\.\\d{2})", RegexOption.IGNORE_CASE)
        /** Foreign card spend, e.g. "USD 21.60", "SGD12.50", "JPY 1,200". */
        private val FOREIGN = Regex("\\b(USD|SGD|EUR|GBP|AUD|JPY|THB|CNY|HKD|IDR)\\s?([\\d,]+(?:\\.\\d{1,2})?)\\b")

        /**
         * Approximate MYR per unit, used only until the server converts with that day's
         * ECB rate. Keeps the local queue/display close to right while offline.
         */
        val APPROX_MYR_PER_UNIT = mapOf(
            "USD" to 4.30, "SGD" to 3.30, "EUR" to 4.80, "GBP" to 5.60, "AUD" to 2.80,
            "JPY" to 0.029, "THB" to 0.13, "CNY" to 0.60, "HKD" to 0.55, "IDR" to 0.00027,
        )

        data class Money(val currency: String, val value: Double) {
            val myr: Double? get() = if (currency == "MYR") value
                else APPROX_MYR_PER_UNIT[currency]?.let { Math.round(value * it * 100) / 100.0 }
        }

        /** First money amount in the text: RM/MYR first, else a supported foreign currency. */
        fun parseMoney(text: String): Money? {
            parseAmount(text)?.let { return Money("MYR", it) }
            val m = FOREIGN.find(text) ?: return null
            val v = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: return null
            return Money(m.groupValues[1], v)
        }

        private val BILL_PAID = Regex("\\byour (?:bill )?payment of (?:rm|myr) ?[\\d,]+(?:\\.\\d{2})? (?:has been|was|is) (?:received|successful|updated)")
        private val REFUND = Regex("\\b(refund|refunded|reversal|reversed|dikembalikan|bayaran balik|pemulangan|cashback)\\b")
        private val INCOMING = Regex(
            "\\b(received|diterima|menerima|salary|gaji|credited|dikreditkan|incoming|deposited|masuk|sent you)\\b" +
                "|\\bcredit\\b(?!\\s+(card|limit))"
        )
        private val PROMO = Regex("\\b(off|vouchers?|promo|promotion|discount|deals?|sale|win|free|claim|offer|limited time|coins|rebate|grab it|shop now|hurry)\\b|%")
        private val HOLD = Regex("\\b(temporarily on hold|on hold|held amount|pre-?auth(orisation|orization)?)\\b")
        private val TOLL = Regex("\\btoll\\b")
        private val CARD_NAME = Regex("\\b(master ?card|visa|amex|credit card|debit card|card)\\b|\\bplat(inum)?\\b")
        private val TAP = Regex("^(.+?)\\s+(?:MYR|RM)\\s?[\\d,]+\\.\\d{2}$", RegexOption.IGNORE_CASE)
        /** "Ali bin Abu has transferred RM 300.00 to you" — the sender comes first. */
        private val SENDER = Regex("(?m)^\\s*(.+?)\\s+(?:has\\s+)?(?:transferred|sent)\\s+(?:you\\s+)?(?:RM|MYR)", RegexOption.IGNORE_CASE)
        /** "Maybank MasterCard Ikhwan Plat" -> "Maybank CC"; other banks' cards keep the wallet's name. */
        fun cardSource(title: String): String? {
            val t = title.lowercase(Locale.ROOT)
            val credit = !t.contains("debit")
            return when {
                t.contains("maybank") -> if (credit) "Maybank CC" else "MAE Debit"
                t.contains("public bank") || t.contains("pbb") -> "PB CC"
                t.contains("uob") -> "UOB CC"
                else -> null
            }
        }
        private val BANKS = setOf(Bank.MAE, Bank.MAYBANK, Bank.PBB, Bank.GXBANK)
        /** Advert wording that never appears in a real payment alert. */
        private val AD = Regex("/\\s*(month|mth|mo|year|yr)\\b|\\bper (month|year)\\b|\\blearn more\\b|\\bapply now\\b|\\bsign up\\b|\\bt&cs? apply\\b|\\bterms apply\\b|\\bit'?s true\\b|\\bup to rm\\s?[\\d,]+\\b(?!\\.\\d\\d)")
        private val CONFIRMED = Regex("\\b(paid|payment|spent|charged|successful|successfully|berjaya|transaction|purchase|debited|transferred|pembayaran|order placed)\\b")
        private val QR = Regex("\\bqr|scan\\s*(&|and)?\\s*pay")
        private val TRANSFER = Regex("\\b(transfer|transferred|duitnow|pindahan|dipindahkan|sent to|send to)\\b")
        /** Malaysian personal-name markers: a payment to a person, not a shop. */
        private val PERSON = Regex("\\b(bin|binti|bt|bte|a/l|a/p)\\b")
        /** Moving money into my own savings pot (MAE Tabung, spare-change booster). */
        private val SAVINGS = Regex("\\b(tabung|booster|boosted|savings goal|simpanan)\\b")
        private val RELOAD = Regex("\\b(reload|reloaded|top\\s*-?\\s*up|topped up|tambah nilai)\\b")
        private val TNG = Regex("touch\\s*'?\\s*n\\s*'?\\s*go|\\btng\\b|\\btngd\\b")
        private val CARD = Regex("\\b(card|kad)\\b")
        private val OWN_ACCOUNT = Regex("\\b(own account|own acc|akaun sendiri|akaun saya)\\b")
        private val CARD_PAYMENT = Regex(
            "\\b(credit card|card bill|kad kredit)\\s+(bill\\s+)?(payment|bayaran)\\b|\\bbayaran kad kredit\\b" +
                "|\\bpayment to\\b[^\\n]*\\b(credit card|kad kredit)\\b"
        )
        private val CARD_PAYEE = Regex("(maybank|public bank|pbb|pb|amex|visa|mastercard|ikhwan).*\\b(credit card|card|kad kredit|kad)\\b")

        private const val STOP =
            "(?=\\s+(?:on|pada|using|with|via|menggunakan|for|ref|reference|is|was|has|have|telah|berjaya|successful)\\b" +
                "|[,;!\\n]|\\.(?:\\s|$)|\\s+\\d{1,2}[/-]\\d{1,2}|\\s+-\\s|$)"
        private val PAYEE_LINE = Regex(
            "^\\s*(?:payee|merchant|recipient|penerima|beneficiary|to|kepada)\\s*[:：]\\s*(.+)$",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
        )
        private val AT = Regex("\\b(?:at|di|@)\\s+(.+?)$STOP", RegexOption.IGNORE_CASE)
        private val TO = Regex("\\b(?:to|kepada)\\s+(.+?)$STOP", RegexOption.IGNORE_CASE)
        private val FROM = Regex("\\b(?:from|daripada|dari)\\s+(.+?)$STOP", RegexOption.IGNORE_CASE)
        /** "from SYARIKAT ABC", "daripada SITI" — who sent the money. */
        private val PAYER = Regex("\\b(?:from|daripada|dari|by|oleh)\\s+(.+?)(?=\\s+(?:to|into|ke|on|pada|via|ref|is|has|have|telah)\\b|[,;!\\n]|\\.(?:\\s|$)|$)", RegexOption.IGNORE_CASE)
        private val BAD_START = Regex("^(?:(?:your|you|anda|akaun anda|the|a)\\b|\\d)", RegexOption.IGNORE_CASE)

        fun isSensitive(text: String): Boolean = SENSITIVE.containsMatchIn(text)

        fun parseAmount(text: String): Double? =
            AMOUNT.find(text)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()

        fun extractMerchant(raw: String, refund: Boolean = false): String? {
            PAYEE_LINE.find(raw)?.let { clean(it.groupValues[1]) }?.let { return it }
            val patterns = if (refund) listOf(FROM, AT, TO) else listOf(AT, TO)
            for (p in patterns) {
                for (m in p.findAll(raw)) {
                    val c = clean(m.groupValues[1]) ?: continue
                    if (BAD_START.containsMatchIn(c)) continue
                    return c
                }
            }
            return null
        }

        private fun clean(s: String): String? {
            var c = s.replace(Regex("\\s+"), " ").trim()
            // Card descriptors: "WATSON'S CS BANGI (M60 SELANGOR MYS" -> drop the unclosed "(..." tail
            if (c.count { it == '(' } > c.count { it == ')' }) c = c.substringBeforeLast('(')
            // ...and the trailing country code "MYS"
            c = c.replace("*", " ").replace(Regex("\\s+"), " ").trim()
            c = c.replace(Regex("\\s+(MYS|USA|SGP|GBR|AUS|JPN|THA|IDN|CHN|HKG|IRL|NLD|DEU|FRA)$", RegexOption.IGNORE_CASE), "")
            c = c.trim().trim('"', '\'', '.', ':', '-', ' ').take(80)
            return c.ifEmpty { null }
        }

        fun dedupeId(pkg: String, amount: Double, merchant: String?, minute: String): String {
            val key = listOf(pkg, String.format(Locale.ROOT, "%.2f", amount), merchant?.lowercase(Locale.ROOT).orEmpty(), minute)
                .joinToString("|")
            val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            return digest.joinToString("") { "%02x".format(it) }.take(32)
        }

    }
}
