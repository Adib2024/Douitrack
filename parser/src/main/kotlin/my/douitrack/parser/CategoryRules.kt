package my.douitrack.parser

data class Rule(val keyword: String, val category: String)

/**
 * merchant contains keyword -> category. Case-insensitive, whole-word match
 * (so "tm" doesn't hit "Starbucks Utama"), longest keyword wins
 * (so "parking" beats "setel"); a plural "s" is allowed. Same algorithm as the Edge Function.
 */
class CategoryRules(rules: List<Rule>) {
    private val compiled: List<Pair<Rule, Regex>> = rules
        .map { Rule(normalize(it.keyword), it.category) }
        .filter { it.keyword.isNotEmpty() }
        .sortedByDescending { it.keyword.length }
        .map { it to Regex("(^|[^a-z0-9])" + Regex.escape(it.keyword) + "s?($|[^a-z0-9])") }   // "mcdonald" matches "McDonalds"

    fun match(merchant: String?): String? {
        if (merchant.isNullOrBlank()) return null
        val m = normalize(merchant)
        return compiled.firstOrNull { (_, re) -> re.containsMatchIn(m) }?.first?.category
    }

    companion object {
        /** Lowercase, drop apostrophes ("WATSON'S" == "watsons"), collapse spaces. */
        fun normalize(s: String): String =
            s.lowercase().replace(Regex("['’`]"), "").replace(Regex("\\s+"), " ").trim()

        val DEFAULT_RULES: List<Rule> = buildList {
            fun add(category: String, vararg kws: String) = kws.forEach { add(Rule(it, category)) }
            add(Categories.FOOD_MEALS, "otwc", "top global", "oppa tako", "mcd", "mcdonald", "mcdonald's", "kfc", "subway",
                "restoran", "nasi", "ayam", "mamak", "kedai makan")
            add(Categories.FOOD_COFFEE, "cbtl", "coffee bean", "zus", "starbucks", "tealive", "kenangan")
            add(Categories.GROCERIES, "mydin", "lotus", "lotus's", "giant", "jaya grocer", "99 speedmart", "kk mart", "7-eleven")
            add(Categories.FUEL, "setel", "petronas", "shell", "petron", "bhpetrol", "caltex")
            add(Categories.TOLL, "plus", "toll", "tng reload")
            add(Categories.PARKING, "parking", "flexi")
            add(Categories.SUBS, "claude", "anthropic", "google", "netflix", "spotify", "youtube")
            add(Categories.BILLS, "unifi", "tm", "celcom", "maxis", "digi", "u mobile", "umob", "umobile", "tnb", "air selangor")
            add(Categories.SHOPPING, "shopee", "lazada", "tiktok shop", "uniqlo")
            add(Categories.MEDICAL, "klinik", "clinic", "pharmacy", "farmasi", "guardian", "watsons", "barber")
            add(Categories.CAR, "proton", "workshop", "tayar", "tyre", "insurans", "jpj")
            add(Categories.INVESTMENT, "asnb", "asb", "kwsp", "public gold", "luno", "moomoo")
        }
        val DEFAULT = CategoryRules(DEFAULT_RULES)
    }
}
