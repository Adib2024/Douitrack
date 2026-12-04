@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package my.douitrack.ui

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Notifications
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
fun SettingsScreen(contentPadding: PaddingValues, onBack: (() -> Unit)? = null, onOpenSources: () -> Unit, onOpenLog: () -> Unit, onOpenBudget: () -> Unit = {}, onOpenInstalments: (() -> Unit)? = null, onOpenPlan: ((Int) -> Unit)? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val access = rememberOnResume { hasNotificationAccess(ctx) }
    val pending by Graph.db.txns().pendingCount().collectAsState(initial = 0)
    val summary by AppModel.summary.collectAsState()
    val mode by AppModel.themeMode.collectAsState()
    var dialog by remember { mutableStateOf<String?>(null) }
    var lockOn by remember { mutableStateOf(Graph.prefs.appLock) }
    val sem = LocalSemantic.current

    Column(Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onBack != null) Box(Modifier.padding(top = 4.dp).offset(x = (-8).dp)) { SubScreenHeader("Settings", onBack) }
        else Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 20.dp))

        // Profile row
        SurfaceCard {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val name = Graph.prefs.ownNames.firstOrNull()?.split(" ")?.let { w -> w.getOrNull(1) ?: w.first() }
                    ?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "You"
                Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Text(name.take(1), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(summary?.let { "${rm(it.totalSpent)} spent this month" } ?: "Not connected yet",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val synced = pending == 0 && summary != null
                Row(Modifier.background(if (synced) sem.success.copy(alpha = 0.12f) else sem.warningContainer, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(if (synced) sem.success else sem.warning, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(if (synced) "Synced" else if (pending > 0) "$pending waiting" else "Offline",
                        style = MaterialTheme.typography.labelMedium, color = if (synced) sem.success else sem.warning)
                }
            }
        }

        // Appearance
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(Triple("light", "Light", Icons.Rounded.LightMode), Triple("dark", "Dark", Icons.Rounded.DarkMode),
                Triple("system", "Phone", Icons.Rounded.PhoneAndroid)).forEach { (key, label, icon) ->
                val on = mode == key
                Row(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) MaterialTheme.colorScheme.surfaceContainerLowest else Color.Transparent)
                        .clickable { AppModel.setTheme(key) },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, Modifier.size(16.dp), tint = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (!access) {
            Banner(Icons.Rounded.NotificationsOff, "Notification access is off — nothing is being tracked.",
                MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer, "Turn on") { openNotificationAccess(ctx) }
        }

        GridSection("Tracking") {
            Tile(Icons.Rounded.Apps, "Payment apps", Color(0xFF0F766E), onClick = onOpenSources)
            Tile(Icons.Rounded.NotificationsActive, "Reminders", Color(0xFF1D4ED8)) { dialog = "reminders" }
            Tile(Icons.Rounded.BugReport, "Notification log", Color(0xFF475569), onClick = onOpenLog)
            Tile(Icons.Rounded.Notifications, "Notification access", if (access) sem.success else MaterialTheme.colorScheme.error,
                badge = if (access) "ON" else "OFF") { openNotificationAccess(ctx) }
            Tile(Icons.Rounded.BatteryChargingFull, "Battery", Color(0xFFD97706)) { openAppDetails(ctx) }
        }
        GridSection("Money") {
            Tile(Icons.Rounded.AccountBalanceWallet, "Budget & income", Color(0xFFB45309), onClick = onOpenBudget)
            Tile(Icons.Rounded.Category, "Categories", Color(0xFFEA580C), onClick = onOpenBudget)
            if (onOpenInstalments != null) Tile(Icons.Rounded.CalendarMonth, "Instalments", Color(0xFF9333EA), onClick = onOpenInstalments)
            if (onOpenPlan != null) {
                Tile(Icons.Rounded.AccountBalance, "Accounts", Color(0xFF0369A1)) { onOpenPlan(2) }
                Tile(Icons.Rounded.Groups, "Split bills", Color(0xFFDB2777)) { onOpenPlan(3) }
            }
            Tile(Icons.Rounded.Person, "Own names", Color(0xFFBE185D)) { dialog = "names" }
        }
        GridSection("App") {
            Tile(Icons.Rounded.Fingerprint, "App lock", Color(0xFF0F172A).takeIf { mode != "dark" } ?: Color(0xFFCBD5E1),
                badge = if (lockOn) "ON" else null) { dialog = "lock" }
            Tile(Icons.Rounded.SystemUpdate, "Updates", Color(0xFF0F766E)) { dialog = "updates" }
            Tile(Icons.Rounded.Key, "Sync & token", Color(0xFF475569)) { dialog = "sync" }
        }
        Text("Douitrack ${BuildConfig.VERSION_NAME} · OTP / TAC / PIN messages are never stored.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 16.dp))
    }

    when (dialog) {
        "reminders" -> {
            var wallet by remember { mutableStateOf(Graph.prefs.walletReminder) }
            var evening by remember { mutableStateOf(Graph.prefs.eveningReminder) }
            var weekly by remember { mutableStateOf(Graph.prefs.weeklySummary) }
            SimpleDialog("Reminders", onDismiss = { dialog = null }) {
                SwitchRow("Samsung Wallet nudge", "After a QR payment MAE doesn't report", wallet) { wallet = it; Graph.prefs.walletReminder = it }
                SwitchRow("Evening check-in", "9 pm: today's total and anything missed", evening) { evening = it; Graph.prefs.eveningReminder = it }
                SwitchRow("Weekly summary", "Sunday 8 pm: your week at a glance", weekly) { weekly = it; Graph.prefs.weeklySummary = it }
                if (!my.douitrack.notif.Reminders.canPost(ctx)) TextButton(onClick = { openAppDetails(ctx) }) { Text("Notifications are off for Douitrack — allow them") }
            }
        }
        "names" -> {
            var names by remember { mutableStateOf(Graph.prefs.ownNames.joinToString(", ")) }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Own names") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Payments or transfers to these names are your own money moving — not spending. Use your full name as your bank shows it.",
                            style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(names, { names = it }, singleLine = true, placeholder = { Text("MUHAMMAD ADIB AHNAF") },
                            shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = { TextButton(onClick = {
                    Graph.prefs.ownNames = names.split(",").map { it.trim() }.filter { it.isNotEmpty() }; Graph.invalidateParser(); dialog = null
                }) { Text("Save") } },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
            )
        }
        "lock" -> SimpleDialog("App lock", onDismiss = { dialog = null }) {
            val available = canUseAppLock(ctx)
            Text(if (available) "Ask for your fingerprint, face or phone PIN when opening Douitrack (after 1 minute away)."
                else "Set up a fingerprint, face or screen lock on your phone first.", style = MaterialTheme.typography.bodySmall)
            SwitchRow("Lock Douitrack", null, lockOn, enabled = available) { want ->
                val act = ctx as? androidx.fragment.app.FragmentActivity ?: return@SwitchRow
                authenticate(act, if (want) "Turn on app lock" else "Turn off app lock") { Graph.prefs.appLock = want; lockOn = want }
            }
        }
        "updates" -> SimpleDialog("Updates", onDismiss = { dialog = null }) {
            Text("You have ${BuildConfig.VERSION_NAME}. New versions also arrive as a notification.", style = MaterialTheme.typography.bodySmall)
            UpdateBanner(auto = false)
        }
        "sync" -> SimpleDialog("Sync & token", onDismiss = { dialog = null }) {
            Text(if (pending > 0) "$pending waiting to upload" + (Graph.prefs.lastUploadError?.let { " · $it" } ?: "") else "Everything is uploaded.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { UploadWorker.enqueue(ctx); scope.launch { AppModel.refresh() } }) { Text("Sync now") }
            HorizontalDivider()
            TokenField()
        }
    }
}

@Composable
private fun GridSection(title: String, tiles: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth(), maxItemsInEachRow = 3,
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { tiles() }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun androidx.compose.foundation.layout.FlowRowScope.Tile(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, badge: String? = null, onClick: () -> Unit,
) {
    Box(
        Modifier.weight(1f).height(92.dp).clip(RoundedCornerShape(20.dp)).background(LocalSemantic.current.card).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 6.dp)) {
            Box(Modifier.size(38.dp).background(tint.copy(alpha = 0.14f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
        }
        if (badge != null) Text(badge, style = MaterialTheme.typography.labelSmall, color = tint,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).background(tint.copy(alpha = 0.12f), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
    }
}

@Composable
private fun SimpleDialog(title: String, onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp), content = content) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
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
