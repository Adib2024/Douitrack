package my.douitrack.parser

/** How a whitelisted app's notifications should be interpreted. */
enum class Bank(val label: String) {
    MAE("MAE"),
    MAYBANK("Maybank2u"),
    PBB("Public Bank"),
    SETEL("Setel"),
    TNG("Touch 'n Go"),
    SAMSUNG_WALLET("Samsung Wallet"),
    GXBANK("GXBank"),
    SHOPEE("Shopee"),
    GRAB("Grab"),
    GENERIC("Other"),
}

/** [label] = the app's display name, used as the source for apps without a dedicated parser. */
data class SourceApp(val packageName: String, val bank: Bank, val enabled: Boolean = true, val label: String? = null)

object Sources {
    /**
     * Best-guess package names. Confirm on the device with the Debug screen
     * ("discovery mode") and fix in Settings — the app keeps an editable copy.
     */
    val DEFAULT: List<SourceApp> = listOf(
        SourceApp("com.maybank2u.life", Bank.MAE),
        SourceApp("my.com.maybank2u.m2umobile", Bank.MAYBANK),
        SourceApp("com.maybank2u.m2umobile", Bank.MAYBANK),
        SourceApp("my.com.pbb.engage", Bank.PBB),
        SourceApp("com.pbb.pbengage", Bank.PBB),
        SourceApp("com.publicbank.pbengage", Bank.PBB),
        SourceApp("com.setel.mobile", Bank.SETEL),
        SourceApp("my.com.tngdigital.ewallet", Bank.TNG),
        SourceApp("com.samsung.android.spay", Bank.SAMSUNG_WALLET),
        SourceApp("my.com.gxbank.app", Bank.GXBANK),
        // Later — disabled until needed:
        SourceApp("com.shopee.my", Bank.SHOPEE, enabled = false),
        SourceApp("com.grabtaxi.passenger", Bank.GRAB, enabled = false),
    )
}
