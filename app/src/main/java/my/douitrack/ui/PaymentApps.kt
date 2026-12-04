package my.douitrack.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import my.douitrack.Graph
import my.douitrack.parser.Bank
import my.douitrack.parser.SourceApp
import my.douitrack.ui.theme.LocalSemantic

/** A bank/wallet we know, matched against installed apps by their visible name (no package guessing). */
private data class Known(val name: String, val group: String, val bank: Bank, val patterns: List<Regex>)

private fun known(name: String, group: String, bank: Bank, vararg words: String) =
    Known(name, group, bank, words.map { Regex("(^|[^a-z0-9])${Regex.escape(it)}($|[^a-z0-9])") })

private const val BANKS = "Banks"
private const val WALLETS = "E-wallets & payments"

/** Order matters: first match wins (e.g. "MAE by Maybank2u" is MAE, not Maybank2u). */
private val KNOWN = listOf(
    known("MAE", BANKS, Bank.MAE, "mae"),
    known("Maybank2u", BANKS, Bank.MAYBANK, "maybank2u", "maybank", "m2u"),
    known("Public Bank", BANKS, Bank.PBB, "pb engage", "public bank", "pbe"),
    known("CIMB", BANKS, Bank.GENERIC, "cimb", "octo"),
    known("RHB", BANKS, Bank.GENERIC, "rhb"),
    known("Hong Leong", BANKS, Bank.GENERIC, "hong leong", "hlb"),
    known("AmBank", BANKS, Bank.GENERIC, "ambank", "amonline"),
    known("Bank Islam", BANKS, Bank.GENERIC, "bank islam", "be u", "go by bank islam"),
    known("Bank Rakyat", BANKS, Bank.GENERIC, "bank rakyat", "irakyat"),
    known("BSN", BANKS, Bank.GENERIC, "bsn", "mybsn"),
    known("Affin", BANKS, Bank.GENERIC, "affin"),
    known("Alliance", BANKS, Bank.GENERIC, "alliance"),
    known("Agrobank", BANKS, Bank.GENERIC, "agrobank", "agronet"),
    known("MBSB", BANKS, Bank.GENERIC, "mbsb"),
    known("GXBank", BANKS, Bank.GXBANK, "gxbank", "gx bank"),
    known("Ryt Bank", BANKS, Bank.GENERIC, "ryt"),
    known("AEON", BANKS, Bank.GENERIC, "aeon"),
    known("UOB", BANKS, Bank.GENERIC, "uob", "tmrw"),
    known("OCBC", BANKS, Bank.GENERIC, "ocbc"),
    known("HSBC", BANKS, Bank.GENERIC, "hsbc"),
    known("Standard Chartered", BANKS, Bank.GENERIC, "standard chartered", "sc mobile"),
    known("Touch 'n Go", WALLETS, Bank.TNG, "touch 'n go", "touch n go", "tng"),
    known("Grab", WALLETS, Bank.GRAB, "grab"),
    known("Shopee", WALLETS, Bank.SHOPEE, "shopee"),
    known("Boost", WALLETS, Bank.GENERIC, "boost"),
    known("BigPay", WALLETS, Bank.GENERIC, "bigpay"),
    known("Setel", WALLETS, Bank.SETEL, "setel"),
    known("Samsung Wallet", WALLETS, Bank.SAMSUNG_WALLET, "samsung wallet", "samsung pay"),
    known("Atome", WALLETS, Bank.GENERIC, "atome"),
)

/** An app on this phone, possibly recognised as a bank/wallet. */
data class PhoneApp(val pkg: String, val label: String, val icon: ImageBitmap?, val group: String?, val bank: Bank)

/** Launcher apps on this phone; banks/wallets are recognised by their name. */
suspend fun scanPhoneApps(ctx: Context): List<PhoneApp> = withContext(Dispatchers.IO) {
    val pm = ctx.packageManager
    val px = (48 * ctx.resources.displayMetrics.density).toInt()
    @Suppress("DEPRECATION")
    pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .distinctBy { it.activityInfo.packageName }
        .filter { it.activityInfo.packageName != ctx.packageName }
        .map { ri ->
            val label = ri.loadLabel(pm).toString()
            val k = KNOWN.firstOrNull { k -> k.patterns.any { it.containsMatchIn(label.lowercase()) } }
            val icon = runCatching { ri.loadIcon(pm).toBitmap(px, px).asImageBitmap() }.getOrNull()
            PhoneApp(ri.activityInfo.packageName, label, icon, k?.group, k?.bank ?: Bank.GENERIC)
        }
        .sortedBy { it.label.lowercase() }
}

/**
 * "Which apps do you pay with?" — a grid of the banking/wallet apps found on this phone, with their
 * real icons, pre-ticked. Saving replaces the whitelist. Used in onboarding and Settings.
 */
@Composable
fun PaymentAppsPicker(onSaved: () -> Unit, modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(0.dp), header: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<PhoneApp>?>(null) }
    val selected = remember { mutableStateListOf<String>() }
    var showAll by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val found = scanPhoneApps(ctx)
        apps = found
        val current = Graph.prefs.sources.filter { it.enabled }.map { it.packageName }.toSet()
        val recognised = found.filter { it.group != null }.map { it.pkg }
        selected.clear()
        // Already configured apps stay ticked; on first run, tick every recognised bank/wallet.
        selected.addAll(found.map { it.pkg }.filter { it in current }.ifEmpty { recognised })
    }

    val list = apps
    Column(modifier.fillMaxSize().padding(contentPadding)) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(3) }) { header() }
            if (list == null) {
                item(span = { GridItemSpan(3) }) { SkeletonRows(3) }
            } else {
                val groups = listOf(BANKS, WALLETS)
                groups.forEach { g ->
                    val inGroup = list.filter { it.group == g }
                    if (inGroup.isNotEmpty()) {
                        item(span = { GridItemSpan(3) }) { GroupTitle(g, inGroup.count { it.pkg in selected }) }
                        items(inGroup, key = { it.pkg }) { a -> AppTile(a, a.pkg in selected) { toggle(selected, a.pkg) } }
                    }
                }
                if (list.none { it.group != null }) {
                    item(span = { GridItemSpan(3) }) {
                        Text("No banking apps recognised on this phone. Pick yours from all apps below.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // Anything else that was ticked earlier (e.g. via "Track this app?") stays visible.
                val others = list.filter { it.group == null && it.pkg in selected }
                if (others.isNotEmpty() && !showAll) {
                    item(span = { GridItemSpan(3) }) { GroupTitle("Also tracked", others.size) }
                    items(others, key = { "o-" + it.pkg }) { a -> AppTile(a, true) { toggle(selected, a.pkg) } }
                }
                item(span = { GridItemSpan(3) }) {
                    if (!showAll) TextButton(onClick = { showAll = true }) { Text("My bank isn't listed — show all apps") }
                    else OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text("Search apps") },
                        shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                if (showAll) {
                    val rest = list.filter { it.group == null && (query.isBlank() || it.label.contains(query.trim(), true)) }
                    items(rest, key = { "a-" + it.pkg }) { a -> AppTile(a, a.pkg in selected) { toggle(selected, a.pkg) } }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(16.dp)) {
            Button(
                enabled = list != null,
                onClick = {
                    val byPkg = list.orEmpty().associateBy { it.pkg }
                    val keepOff = Graph.prefs.sources.filter { !it.enabled && it.packageName !in byPkg } // untouched disabled entries
                    Graph.prefs.sources = selected.mapNotNull { p -> byPkg[p]?.let { SourceApp(it.pkg, it.bank, true, it.label) } } + keepOff
                    Graph.invalidateParser()
                    onSaved()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (selected.isEmpty()) "Continue without apps" else "Track ${selected.size} app${if (selected.size == 1) "" else "s"}") }
        }
    }
}

private fun toggle(sel: MutableList<String>, pkg: String) { if (pkg in sel) sel.remove(pkg) else sel.add(pkg) }

@Composable
private fun GroupTitle(title: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (count > 0) Text("$count selected", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun AppTile(a: PhoneApp, checked: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else LocalSemantic.current.card)
            .border(if (checked) 2.dp else 1.dp, if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (a.icon != null) Image(a.icon, null, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
            else Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
            Spacer(Modifier.height(8.dp))
            Text(a.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (checked) Box(
            Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp)) }
    }
}

/** Settings → Payment apps: the picker, with the old package-name list under "Advanced". */
@Composable
fun PaymentAppsScreen(contentPadding: PaddingValues, onBack: () -> Unit) {
    var advanced by remember { mutableStateOf(false) }
    if (advanced) { SourcesScreen(contentPadding, onBack = { advanced = false }); return }
    PaymentAppsPicker(onSaved = onBack, contentPadding = contentPadding, header = {
        Column {
            SubScreenHeader("Payment apps", onBack)
            Text("Which apps do you pay with?", style = MaterialTheme.typography.headlineSmall)
            Text("Douitrack reads payment alerts only from the apps you tick.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { advanced = true }) { Text("Advanced: edit by package name") }
        }
    })
}

