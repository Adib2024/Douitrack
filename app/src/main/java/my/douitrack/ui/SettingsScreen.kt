package my.douitrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch
import my.douitrack.BuildConfig
import my.douitrack.Graph
import my.douitrack.parser.Bank
import my.douitrack.parser.SourceApp
import my.douitrack.parser.Sources
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.work.UploadWorker

/** Re-reads [read] whenever the screen resumes (e.g. back from system settings). */
@Composable
fun <T> rememberOnResume(read: () -> T): T {
    var v by remember { mutableStateOf(read()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) v = read() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return v
}

@Composable
fun TokenField(onSaved: (Boolean) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(if (Graph.prefs.token.isNotEmpty()) "A token is saved on this phone." else null) }
    var ok by remember { mutableStateOf<Boolean?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = token, onValueChange = { token = it.trim() }, singleLine = true,
            label = { Text("Ingest token") }, visualTransformation = PasswordVisualTransformation(),
            shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = token.isNotBlank(), onClick = {
                Graph.prefs.token = token; token = ""; status = "Checking…"; ok = null
                scope.launch {
                    try { Graph.refreshSummary(); UploadWorker.enqueue(Graph.app); ok = true; status = "Connected ✓"; AppModel.refresh() }
                    catch (e: Exception) { ok = false; status = friendlyError(e) }
                    onSaved(ok == true)
                }
            }) { Text("Save & test") }
            OutlinedButton(enabled = Graph.prefs.token.isNotEmpty(), onClick = {
                status = "Checking…"; ok = null
                scope.launch {
                    try { Graph.refreshSummary(); ok = true; status = "Connected ✓" } catch (e: Exception) { ok = false; status = friendlyError(e) }
                }
            }) { Text("Test") }
        }
        status?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = when (ok) {
                true -> LocalSemantic.current.success; false -> MaterialTheme.colorScheme.error; null -> MaterialTheme.colorScheme.onSurfaceVariant
            })
        }
    }
}

@Composable
fun SettingsScreen(contentPadding: PaddingValues, onOpenSources: () -> Unit, onOpenLog: () -> Unit, onOpenBudget: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val access = rememberOnResume { hasNotificationAccess(ctx) }
    val pending by Graph.db.txns().pendingCount().collectAsState(initial = 0)
    var tokenDialog by remember { mutableStateOf(false) }
    var namesDialog by remember { mutableStateOf(false) }
    val sem = LocalSemantic.current
    val sources = remember(namesDialog) { Graph.prefs.sources }

    Column(Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))

        SectionHeader("Budget")
        SurfaceCard {
            val s = AppModel.summary.collectAsState().value
            SettingsRow(Icons.Rounded.AccountBalanceWallet, "Budget & income",
                s?.let { "${rm(it.totalBudget)} a month · ${it.lines.size} lines" + (it.monthlyIncome?.let { inc -> " · income ${rm(inc)}" } ?: "") }
                    ?: "Set your income and budget lines",
                onClick = onOpenBudget)
        }

        SectionHeader("Tracking")
        SurfaceCard {
            SettingsRow(Icons.Rounded.Notifications, "Notification access",
                if (access) "On — reading payment notifications" else "Off — nothing is being tracked",
                tint = if (access) sem.success else MaterialTheme.colorScheme.error) { openNotificationAccess(ctx) }
            Divider()
            SettingsRow(Icons.Rounded.Apps, "Payment apps", "${sources.count { it.enabled }} apps tracked", onClick = onOpenSources)
            Divider()
            SettingsRow(Icons.Rounded.Person, "Own names",
                Graph.prefs.ownNames.joinToString().ifEmpty { "Not set — transfers to yourself count as spending" },
                tint = if (Graph.prefs.ownNames.isEmpty()) sem.warning else MaterialTheme.colorScheme.primary) { namesDialog = true }
            Divider()
            SettingsRow(Icons.Rounded.BatteryChargingFull, "Battery", "Set to “Unrestricted” so Samsung doesn't stop tracking") { openAppDetails(ctx) }
        }

        SectionHeader("Reminders")
        SurfaceCard {
            var wallet by remember { mutableStateOf(Graph.prefs.walletReminder) }
            var evening by remember { mutableStateOf(Graph.prefs.eveningReminder) }
            SettingsRow(Icons.Rounded.QrCode2, "Samsung Wallet nudge", "After a Samsung Wallet QR payment MAE doesn't report, remind me to add it",
                trailing = { Switch(checked = wallet, onCheckedChange = { wallet = it; Graph.prefs.walletReminder = it }) }) {
                wallet = !wallet; Graph.prefs.walletReminder = wallet
            }
            Divider()
            SettingsRow(Icons.Rounded.NightsStay, "Evening check-in", "9 pm: today's total and a quick way to add anything missed",
                trailing = { Switch(checked = evening, onCheckedChange = { evening = it; Graph.prefs.eveningReminder = it }) }) {
                evening = !evening; Graph.prefs.eveningReminder = evening
            }
            if (!my.douitrack.notif.Reminders.canPost(ctx)) {
                Divider()
                SettingsRow(Icons.Rounded.NotificationsOff, "Notifications are off for Douitrack", "Reminders can't show until you allow them",
                    tint = MaterialTheme.colorScheme.error) { openAppDetails(ctx) }
            }
        }

        SectionHeader("Sync")
        SurfaceCard {
            SettingsRow(Icons.Rounded.Key, "Ingest token", if (Graph.prefs.token.isEmpty()) "Not set" else "Saved securely on this phone") { tokenDialog = true }
            Divider()
            SettingsRow(Icons.Rounded.Sync, "Sync now",
                if (pending > 0) "$pending waiting to upload" + (Graph.prefs.lastUploadError?.let { " · $it" } ?: "") else "Everything is up to date",
                trailing = null) {
                UploadWorker.enqueue(ctx); scope.launch { AppModel.refresh() }
            }
        }

        SectionHeader("Help")
        SurfaceCard {
            SettingsRow(Icons.Rounded.BugReport, "Notification log", "See what was captured, skipped or dropped", onClick = onOpenLog)
        }

        SectionHeader("About")
        SurfaceCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Douitrack ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
                Text("OTP / TAC / PIN notifications are dropped and never stored.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                UpdateBanner(auto = false)
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    if (tokenDialog) {
        AlertDialog(
            onDismissRequest = { tokenDialog = false },
            title = { Text("Ingest token") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("The value saved as INGEST_TOKEN in Supabase → Edge Functions → Secrets.", style = MaterialTheme.typography.bodySmall)
                    TokenField()
                }
            },
            confirmButton = { TextButton(onClick = { tokenDialog = false }) { Text("Done") } },
        )
    }
    if (namesDialog) {
        var names by remember { mutableStateOf(Graph.prefs.ownNames.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { namesDialog = false },
            title = { Text("Own names") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Payments or transfers to these names are moving your own money — tracked as “Transfer - own”, not spending. Use your full name as your bank shows it.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(names, { names = it }, singleLine = true, placeholder = { Text("MUHAMMAD ADIB AHNAF") },
                        shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
                    Text("Separate several names with commas.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    Graph.prefs.ownNames = names.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    Graph.invalidateParser(); namesDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { namesDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outlineVariant)

/** Header with back arrow for secondary screens. */
@Composable
fun SubScreenHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Spacer(Modifier.width(4.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun SourcesScreen(contentPadding: PaddingValues, onBack: () -> Unit) {
    var sources by remember { mutableStateOf(Graph.prefs.sources) }
    var newPkg by remember { mutableStateOf("") }
    fun save(list: List<SourceApp>) { sources = list; Graph.prefs.sources = list; Graph.invalidateParser() }

    Column(Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        SubScreenHeader("Payment apps", onBack)
        Text("Only these apps are read. Everything else is ignored. If an app isn't being captured, use Notification log → Discovery to find its real package name.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
        Spacer(Modifier.height(12.dp))
        SurfaceCard(Modifier.padding(horizontal = 8.dp)) {
            sources.forEachIndexed { i, s ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.bank.label, style = MaterialTheme.typography.bodyLarge)
                        Text(s.packageName, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = s.enabled, onCheckedChange = { on -> save(sources.map { if (it.packageName == s.packageName) it.copy(enabled = on) else it }) })
                    TextButton(onClick = { save(sources.filterNot { it.packageName == s.packageName }) }) { Text("Remove") }
                }
                if (i < sources.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        SectionHeader("Add an app", Modifier.padding(horizontal = 8.dp))
        Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(newPkg, { newPkg = it.trim() }, singleLine = true, label = { Text("Package name") },
                placeholder = { Text("e.g. com.example.bank") }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Picker("Add as…", Bank.entries, { it.label }, { bank ->
                    if (newPkg.isNotBlank()) { save(sources.filterNot { it.packageName == newPkg } + SourceApp(newPkg, bank, true)); newPkg = "" }
                })
                TextButton(onClick = { save(Sources.DEFAULT) }) { Text("Reset to defaults") }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}
