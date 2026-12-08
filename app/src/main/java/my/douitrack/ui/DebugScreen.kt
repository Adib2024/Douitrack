package my.douitrack.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.data.RawLog
import my.douitrack.parser.NotificationParser
import my.douitrack.parser.Bank
import my.douitrack.parser.Notif
import my.douitrack.parser.SourceApp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DebugScreen(contentPadding: androidx.compose.foundation.layout.PaddingValues, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val logs by Graph.db.rawLog().latest().collectAsState(initial = emptyList())
    val seen by Graph.db.seen().all().collectAsState(initial = emptyList())
    var discovery by remember { mutableStateOf(Graph.prefs.discovery) }
    var testPkg by remember { mutableStateOf(Graph.prefs.sources.firstOrNull()?.packageName ?: "") }
    var testText by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.ROOT) }

    LazyColumn(Modifier.fillMaxSize().padding(contentPadding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            SubScreenHeader("Notification log", onBack)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Discovery mode")
                    Text("Records package names of ALL apps that post notifications (names only, never text) so you can find the right bank package.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = discovery, onCheckedChange = { discovery = it; Graph.prefs.discovery = it })
            }
        }
        if (seen.isNotEmpty()) {
            item { Text("Seen packages (tap a bank to whitelist)", style = MaterialTheme.typography.titleSmall) }
            items(seen, key = { "seen-" + it.pkg }) { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.pkg, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        Text("${s.count}× · last ${fmt.format(Date(s.lastSeen))}" + if (s.hadAmount) " · had RM amount" else "",
                            style = MaterialTheme.typography.labelSmall)
                    }
                    Picker("Add", Bank.entries, { it.label }, { bank ->
                        val list = Graph.prefs.sources.filterNot { it.packageName == s.pkg } + SourceApp(s.pkg, bank, true)
                        Graph.prefs.sources = list; Graph.invalidateParser()
                        Toast.makeText(ctx, "Whitelisted ${s.pkg} as ${bank.label}", Toast.LENGTH_SHORT).show()
                    })
                }
            }
            item { TextButton(onClick = { scope.launch { Graph.db.seen().clear() } }) { Text("Clear seen packages") } }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Test the parser", style = MaterialTheme.typography.titleSmall)
                    Picker("Package: ${testPkg.ifEmpty { "pick" }}", Graph.prefs.sources.filter { it.enabled }, { "${it.bank.label} — ${it.packageName}" }, { testPkg = it.packageName })
                    OutlinedTextField(testText, { testText = it }, label = { Text("Paste notification text") }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = {
                        scope.launch { testResult = Graph.parser().parse(Notif(testPkg, null, testText, System.currentTimeMillis())).toString() }
                    }) { Text("Parse (nothing is saved)") }
                    if (testResult.isNotEmpty()) Text(testResult, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Last 50 notifications", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { scope.launch { Graph.db.rawLog().clear() } }) { Text("Clear") }
            }
        }
        if (logs.isEmpty()) item { Text("Nothing yet from whitelisted apps.", style = MaterialTheme.typography.bodySmall) }
        items(logs, key = { it.id }) { l ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${fmt.format(Date(l.postedAt))} · ${l.pkg}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        if (l.text != null && l.result.startsWith("SKIPPED") &&
                            NotificationParser.parseMoney(listOfNotNull(l.title, l.text).joinToString("\n"))?.myr != null)
                            TextButton(onClick = { scope.launch { countAnyway(l) } }) { Text("Add as payment") }
                        if (l.text != null) TextButton(onClick = { copyFixture(ctx, l) }) { Text("Copy") }
                    }
                    l.title?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    Text(l.text ?: "(text hidden)", style = MaterialTheme.typography.bodySmall)
                    Text("→ ${l.result}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        color = if (l.txnId != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** "Count it anyway": a skipped notification that was a real payment. Added with no category; fix it in the payment sheet. */
private suspend fun countAnyway(l: RawLog) {
    val raw = listOfNotNull(l.title, l.text).joinToString("\n")
    val amount = NotificationParser.parseMoney(raw)?.myr ?: return
    val src = Graph.prefs.sources.firstOrNull { it.packageName == l.pkg }
    val id = "manual-" + java.util.UUID.randomUUID()
    Graph.db.txns().upsert(my.douitrack.data.LocalTxn(
        id = id, date = java.time.Instant.ofEpochMilli(l.postedAt).atZone(NotificationParser.MY_ZONE).toLocalDate().toString(),
        amount = amount, merchant = NotificationParser.extractMerchant(raw), category = "Misc",
        source = src?.label ?: src?.bank?.label ?: l.pkg, raw = raw, origin = "manual", createdAt = l.postedAt,
    ))
    Graph.db.rawLog().mark(l.id, "ADDED by you: RM%.2f".format(amount), id)
    my.douitrack.work.UploadWorker.enqueue(Graph.app)
    AppModel.changed()
}

/** Copies the notification in the parser fixture format, ready to paste into parser/src/test/resources/fixtures. */
private fun copyFixture(ctx: Context, l: RawLog) {
    val block = buildString {
        appendLine("package: ${l.pkg}")
        l.title?.let { appendLine("title: $it") }
        appendLine("text: ${l.text}")
        appendLine("# result: ${l.result}")
        appendLine("expect: expense")
        append("---")
    }
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
        .setPrimaryClip(ClipData.newPlainText("douitrack fixture", block))
    Toast.makeText(ctx, "Copied — mask card/account numbers before sharing", Toast.LENGTH_SHORT).show()
}
