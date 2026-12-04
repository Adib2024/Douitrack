package my.douitrack.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import my.douitrack.Graph
import my.douitrack.parser.Bank
import my.douitrack.parser.SourceApp

@Suppress("DEPRECATION") // the flags overload is API 33+; this one works everywhere
fun appLabel(ctx: Context, pkg: String): String = runCatching {
    val pm = ctx.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

/**
 * "We saw RM amounts from CIMB OCTO — track it?" One tap whitelists the app, so nobody has to
 * know package names. Built from package names only (no notification text is kept).
 */
@Composable
fun TrackAppSuggestion(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val seen by Graph.db.seen().all().collectAsState(initial = emptyList())
    var refresh by remember { mutableIntStateOf(0) }
    val sources = remember(refresh) { Graph.prefs.sources }
    val dismissed = remember(refresh) { Graph.prefs.dismissedSuggestions }
    // Banking/wallet apps recognised on this phone but not tracked (e.g. UOB TMRW added later).
    var installed by remember { mutableStateOf<List<PhoneApp>>(emptyList()) }
    LaunchedEffect(Unit) { installed = runCatching { scanPhoneApps(ctx).filter { it.group != null } }.getOrDefault(emptyList()) }
    val fromNotif = seen.firstOrNull { p -> p.hadAmount && sources.none { it.packageName == p.pkg && it.enabled } && p.pkg !in dismissed }
    val fromPhone = installed.firstOrNull { a -> sources.none { it.packageName == a.pkg && it.enabled } && a.pkg !in dismissed }
    val pkg = fromNotif?.pkg ?: fromPhone?.pkg ?: return
    val label = remember(pkg) { fromPhone?.takeIf { it.pkg == pkg }?.label ?: appLabel(ctx, pkg) }
    val bank = installed.firstOrNull { it.pkg == pkg }?.bank ?: Bank.GENERIC
    val why = if (fromNotif != null) "$label showed an amount in a notification. If it's your bank or e-wallet, Douitrack can record its payments too."
        else "$label is on your phone but Douitrack isn't reading its payment alerts yet."

    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AccountBalance, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Track payments from $label?", style = MaterialTheme.typography.titleSmall)
                    Text(why, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.align(Alignment.End)) {
                TextButton(onClick = {
                    Graph.prefs.dismissedSuggestions = Graph.prefs.dismissedSuggestions + pkg; refresh++
                }) { Text(if (fromNotif != null) "Not a bank" else "Don't track") }
                Button(onClick = {
                    Graph.prefs.sources = Graph.prefs.sources.filterNot { it.packageName == pkg } +
                        SourceApp(pkg, bank, true, label)
                    Graph.invalidateParser(); refresh++
                }) { Text("Track") }
            }
        }
    }
}
