package my.douitrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.BuildConfig
import my.douitrack.Graph
import my.douitrack.parser.Bank
import my.douitrack.parser.SourceApp
import my.douitrack.parser.Sources
import my.douitrack.work.UploadWorker

@Composable
fun TokenField(onSaved: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(if (Graph.prefs.token.isNotEmpty()) "Token saved ✓" else "No token yet") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = token, onValueChange = { token = it }, singleLine = true,
            label = { Text("Ingest token") }, visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = token.isNotBlank(), onClick = {
                Graph.prefs.token = token; token = ""
                status = "Checking…"
                scope.launch {
                    status = try { Graph.refreshSummary(); UploadWorker.enqueue(Graph.app); "Token saved ✓ — server OK" }
                    catch (e: Exception) { "Saved, but test failed: ${e.message}" }
                    onSaved(status)
                }
            }) { Text("Save & test") }
            OutlinedButton(onClick = {
                status = "Checking…"
                scope.launch { status = try { Graph.refreshSummary(); "Server OK ✓" } catch (e: Exception) { "Failed: ${e.message}" } }
            }) { Text("Test") }
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun SettingsScreen(modifier: Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf(Graph.prefs.sources) }
    var ownNames by remember { mutableStateOf(Graph.prefs.ownNames.joinToString(", ")) }
    var newPkg by remember { mutableStateOf("") }
    fun saveSources(list: List<SourceApp>) { sources = list; Graph.prefs.sources = list; Graph.invalidateParser() }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)

        Text("Notification access: " + if (hasNotificationAccess(ctx)) "ON ✓" else "OFF ✗")
        OutlinedButton(onClick = { openNotificationAccess(ctx) }) { Text("Open notification access settings") }
        HorizontalDivider()

        TokenField {}
        HorizontalDivider()

        Text("Own names", style = MaterialTheme.typography.titleSmall)
        Text("Payments/transfers to these names count as “Transfer - own” (not spending). Use your full name as banks show it, e.g. MUHAMMAD ADIB AHNAF",
            style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(ownNames, { ownNames = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = {
            Graph.prefs.ownNames = ownNames.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            Graph.invalidateParser()
        }) { Text("Save names") }
        HorizontalDivider()

        Text("Whitelisted apps", style = MaterialTheme.typography.titleSmall)
        Text("Only these packages are read. Confirm real names with Debug → Discovery mode.", style = MaterialTheme.typography.bodySmall)
        sources.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.bank.label)
                    Text(s.packageName, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = s.enabled, onCheckedChange = { on ->
                    saveSources(sources.map { if (it.packageName == s.packageName) it.copy(enabled = on) else it })
                })
                TextButton(onClick = { saveSources(sources.filterNot { it.packageName == s.packageName }) }) { Text("✕") }
            }
        }
        OutlinedTextField(newPkg, { newPkg = it.trim() }, singleLine = true, label = { Text("Add package name") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Picker("Add as…", Bank.entries, { it.label }, { bank ->
                if (newPkg.isNotBlank()) {
                    saveSources(sources.filterNot { it.packageName == newPkg } + SourceApp(newPkg, bank, true)); newPkg = ""
                }
            })
            TextButton(onClick = { saveSources(Sources.DEFAULT) }) { Text("Reset to defaults") }
        }
        HorizontalDivider()
        OutlinedButton(onClick = { scope.launch { runCatching { Graph.refreshSummary() } }; UploadWorker.enqueue(ctx) }) {
            Text("Sync rules & upload now")
        }
        HorizontalDivider()
        Text("Douitrack ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall)
        UpdateBanner(auto = false)
    }
}
