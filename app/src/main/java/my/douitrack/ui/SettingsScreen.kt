@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package my.douitrack.ui

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Insights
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
fun SettingsScreen(contentPadding: PaddingValues, onBack: (() -> Unit)? = null, onOpenSources: () -> Unit, onOpenLog: () -> Unit, onOpenBudget: () -> Unit = {}, onOpenInstalments: (() -> Unit)? = null, onOpenPlan: ((Int) -> Unit)? = null, onOpenReport: (() -> Unit)? = null) {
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
        if (onBack != null) Box(Modifier.padding(top = 4.dp).offset(x = (-8).dp)) { SubScreenHeader(tr("Settings", "Tetapan"), onBack) }
        else Text(tr("Settings", "Tetapan"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))

        // Profile: the same ink card as Home's hero
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(my.douitrack.ui.theme.Brand.HeroGradient)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp)).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val name = Graph.prefs.ownNames.firstOrNull()?.split(" ")?.let { w -> w.getOrNull(1) ?: w.first() }
                    ?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "You"
                Box(Modifier.size(48.dp).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape), contentAlignment = Alignment.Center) {
                    Text(name.take(1), style = MaterialTheme.typography.titleLarge, color = Color.White)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text(summary?.let { tr("${rm(it.totalSpent)} spent this month", "${rm(it.totalSpent)} dibelanja bulan ini") } ?: tr("Not connected yet", "Belum disambung"),
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
                }
                val synced = pending == 0 && summary != null
                val dot = if (synced) Color(0xFF5EEAD4) else Color(0xFFFBBF24)
                Row(Modifier.background(Color.White.copy(alpha = 0.10f), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(dot, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(if (synced) tr("Synced", "Disegerak") else if (pending > 0) tr("$pending waiting", "$pending menunggu") else tr("Offline", "Luar talian"),
                        style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
        }

        // Appearance
        Text(tr("APPEARANCE", "PAPARAN"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 12.dp))
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(Triple("light", tr("Light", "Cerah"), Icons.Rounded.LightMode), Triple("dark", tr("Dark", "Gelap"), Icons.Rounded.DarkMode),
                Triple("system", tr("Phone", "Telefon"), Icons.Rounded.PhoneAndroid)).forEach { (key, label, icon) ->
                val on = mode == key
                Row(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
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

        Text(tr("LANGUAGE", "BAHASA"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 12.dp))
        val lang by AppModel.language.collectAsState()
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("en" to "English", "ms" to "Bahasa Melayu").forEach { (key, label) ->
                val on = lang == key
                Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on) MaterialTheme.colorScheme.surfaceContainerLowest else Color.Transparent)
                    .clickable { AppModel.setLanguage(key) }, contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelLarge,
                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (!access) {
            Banner(Icons.Rounded.NotificationsOff, tr("Tracking is off — turn on notification access.", "Penjejakan dimatikan — hidupkan akses notifikasi."),
                MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer, tr("Turn on", "Hidupkan")) { openNotificationAccess(ctx) }
        }

        Group(tr("Tracking", "Penjejakan")) {
            SettingsRow(Icons.Rounded.Notifications, tr("Notification access", "Akses notifikasi"),
                if (access) tr("Reads your payment alerts", "Membaca notifikasi bayaran") else tr("Off — nothing is tracked", "Mati — tiada yang dijejak"),
                tint = if (access) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                trailing = { StatusPill(if (access) tr("On", "Hidup") else tr("Off", "Mati"), if (access) sem.success else MaterialTheme.colorScheme.error) }) { openNotificationAccess(ctx) }
            Hairline()
            SettingsRow(Icons.Rounded.Apps, tr("Payment apps", "Aplikasi bayaran"), tr("${Graph.prefs.sources.count { it.enabled }} apps", "${Graph.prefs.sources.count { it.enabled }} aplikasi"), tint = Color(0xFF0EA5E9), onClick = onOpenSources)
            Hairline()
            SettingsRow(Icons.Rounded.NotificationsActive, tr("Reminders", "Peringatan"), tr("Daily, weekly and monthly", "Harian, mingguan dan bulanan"), tint = Color(0xFFF43F5E)) { dialog = "reminders" }
            Hairline()
            SettingsRow(Icons.Rounded.BatteryChargingFull, tr("Battery", "Bateri"), tr("Set to Unrestricted", "Tetapkan ke Tanpa had"), tint = Color(0xFF22C55E)) { openAppDetails(ctx) }
            Hairline()
            SettingsRow(Icons.Rounded.BugReport, tr("Notification log", "Log notifikasi"), tr("What the app read", "Apa yang dibaca"), tint = Color(0xFF64748B), onClick = onOpenLog)
        }
        Group(tr("Money", "Wang")) {
            SettingsRow(Icons.Rounded.AccountBalanceWallet, tr("Budget & income", "Bajet & pendapatan"), tint = Color(0xFFF59E0B), onClick = onOpenBudget)
            Hairline()
            SettingsRow(Icons.Rounded.Category, tr("Categories", "Kategori"), tint = Color(0xFFF97316), onClick = onOpenBudget)
            if (onOpenInstalments != null) { Hairline(); SettingsRow(Icons.Rounded.CalendarMonth, tr("Instalments", "Ansuran"), tint = Color(0xFFA855F7), onClick = onOpenInstalments) }
            if (onOpenPlan != null) {
                Hairline(); SettingsRow(Icons.Rounded.AccountBalance, tr("Accounts", "Akaun"), tint = Color(0xFF3B82F6)) { onOpenPlan(2) }
                Hairline(); SettingsRow(Icons.Rounded.Groups, tr("Split bills", "Kongsi bil"), tint = Color(0xFFEC4899)) { onOpenPlan(3) }
            }
            Hairline()
            SettingsRow(Icons.Rounded.Person, tr("Your names", "Nama anda"), tr("Transfers to yourself", "Pindahan ke diri sendiri"), tint = Color(0xFF8B5CF6)) { dialog = "names" }
        }
        Group(tr("Reports", "Laporan")) {
            if (onOpenReport != null) {
                SettingsRow(Icons.Rounded.Insights, tr("Monthly report", "Laporan bulanan"), tr("How last month went", "Ringkasan bulan lepas"), tint = Color(0xFF14B8A6), onClick = onOpenReport)
                Hairline()
            }
            SettingsRow(Icons.Rounded.TableChart, tr("Export to spreadsheet", "Eksport ke spreadsheet"), tr("Excel / Google Sheets", "Excel / Google Sheets"), tint = Color(0xFF16A34A)) { dialog = "export" }
        }
        Group(tr("App", "Aplikasi")) {
            SettingsRow(Icons.Rounded.Fingerprint, tr("App lock", "Kunci aplikasi"), tr("Fingerprint or PIN", "Cap jari atau PIN"), tint = Color(0xFF475569),
                trailing = { StatusPill(if (lockOn) tr("On", "Hidup") else tr("Off", "Mati"), if (lockOn) sem.success else MaterialTheme.colorScheme.onSurfaceVariant) }) { dialog = "lock" }
            Hairline()
            SettingsRow(Icons.Rounded.SystemUpdate, tr("Updates", "Kemas kini"), tr("Version ${BuildConfig.VERSION_NAME}", "Versi ${BuildConfig.VERSION_NAME}"), tint = Color(0xFF0D9488)) { dialog = "updates" }
            Hairline()
            SettingsRow(Icons.Rounded.Key, tr("Sync", "Segerak"), if (pending > 0) tr("$pending waiting", "$pending menunggu") else tr("All saved", "Semua disimpan"), tint = Color(0xFF6366F1)) { dialog = "sync" }
        }
        Text("Douitrack ${BuildConfig.VERSION_NAME} · " + tr("OTP / TAC / PIN messages are never stored.", "Mesej OTP / TAC / PIN tidak pernah disimpan."),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 28.dp))
    }

    when (dialog) {
        "reminders" -> {
            var wallet by remember { mutableStateOf(Graph.prefs.walletReminder) }
            var evening by remember { mutableStateOf(Graph.prefs.eveningReminder) }
            var weekly by remember { mutableStateOf(Graph.prefs.weeklySummary) }
            var monthly by remember { mutableStateOf(Graph.prefs.monthlyReport) }
            var coach by remember { mutableStateOf(Graph.prefs.coach) }
            SimpleDialog(tr("Reminders", "Peringatan"), onDismiss = { dialog = null }) {
                SwitchRow(tr("Money coach", "Jurulatih duit"), tr("Warns when a budget hits 80% / 100% or today runs high", "Amaran bila bajet capai 80% / 100% atau belanja hari ini tinggi"), coach) { coach = it; Graph.prefs.coach = it }
                SwitchRow(tr("Samsung Wallet nudge", "Peringatan Samsung Wallet"), tr("After a QR payment MAE doesn't report", "Selepas bayaran QR yang MAE tak lapor"), wallet) { wallet = it; Graph.prefs.walletReminder = it }
                SwitchRow(tr("Evening check-in", "Semakan malam"), tr("9 pm: today's total, what's left and a tip", "9 malam: jumlah hari ini, baki dan tip"), evening) { evening = it; Graph.prefs.eveningReminder = it }
                SwitchRow(tr("Weekly summary", "Ringkasan mingguan"), tr("Sunday 8 pm: your week at a glance", "Ahad 8 malam: minggu anda"), weekly) { weekly = it; Graph.prefs.weeklySummary = it }
                SwitchRow(tr("Monthly report", "Laporan bulanan"), tr("1st of the month, 9 am: last month wrapped", "1hb, 9 pagi: ringkasan bulan lepas"), monthly) { monthly = it; Graph.prefs.monthlyReport = it }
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
        "export" -> ExportDialog(onDismiss = { dialog = null })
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
private fun Group(title: String, rows: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 12.dp))
        SurfaceCard(content = rows)
    }
}

@Composable
private fun Hairline() = HorizontalDivider(Modifier.padding(start = 64.dp), color = LocalSemantic.current.hairline)

@Composable
private fun StatusPill(text: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.background(tint.copy(alpha = 0.10f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Box(Modifier.size(6.dp).background(tint, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint)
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
