package my.douitrack.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * App language: "en" or "ms". Screens call [tr] with both wordings.
 */
object Lang {
    val MALAY: Locale = Locale.Builder().setLanguage("ms").setRegion("MY").build()
    /** Snapshot state: any screen that calls [tr] redraws by itself when this changes. */
    var current by androidx.compose.runtime.mutableStateOf(my.douitrack.Graph.prefs.language)
    val bm get() = current == "ms"
    val locale: Locale get() = if (bm) MALAY else Locale.ENGLISH
}

fun tr(en: String, bm: String): String = if (Lang.bm) bm else en

/** "1 payment" / "3 payments" · "1 bayaran" / "3 bayaran". */
fun countOf(n: Int, en: String, bm: String): String = "$n " + if (Lang.bm) bm else if (n == 1) en else en + "s"
