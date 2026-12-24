package my.douitrack.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.result.PickVisualMediaRequest
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.collectAsState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import my.douitrack.notif.Reminders
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import my.douitrack.Graph
import my.douitrack.ui.theme.DouitrackTheme

private enum class Tab(private val en: String, private val bm: String, val icon: ImageVector, val idle: ImageVector) {
    HOME("Home", "Utama", Icons.Rounded.Home, Icons.Outlined.Home),
    ACTIVITY("Activity", "Aktiviti", Icons.AutoMirrored.Rounded.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
    ACCOUNTS("Accounts", "Akaun", Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    INSIGHTS("Insights", "Analisis", Icons.Rounded.PieChart, Icons.Outlined.PieChart),
    PLAN("Plan", "Rancang", Icons.Rounded.Flag, Icons.Outlined.Flag);
    val label get() = tr(en, bm)
}

private enum class Sub { NONE, SETTINGS, SOURCES, LOG, BUDGET, SCAN, INSTALMENTS, WEEKLY, REVIEW, REPORT }

class MainActivity : FragmentActivity() {
    /** Set when a reminder notification is tapped: open Add with this "Paid with". */
    private val openAdd = mutableStateOf<String?>(null)
    private val openHome = mutableStateOf(false)
    private val openWeekly = mutableStateOf(false)
    /** "2026-11" when the monthly report notification is tapped. */
    private val openReport = mutableStateOf<String?>(null)
    /** Images shared to Douitrack (or picked) to read payments from. */
    private val scanUris = mutableStateOf<List<Uri>?>(null)
    /** Token from a setup link that would replace a different saved one — waits for the user to confirm. */
    private val pendingToken = mutableStateOf<String?>(null)

    private fun applyToken(token: String) {
        if (token != Graph.prefs.token) {
            // A different person: never show the previous person's saved data.
            MonthRepo.clear(); Graph.prefs.cachedSummary = null; Graph.prefs.cachedPlan = null
        }
        Graph.prefs.token = token
        my.douitrack.work.UploadWorker.enqueue(this)
        AppModel.changed()
        android.widget.Toast.makeText(this, "Connected ✓", android.widget.Toast.LENGTH_LONG).show()
    }
    /** App lock: true while the lock screen is showing. */
    private val locked = mutableStateOf(false)
    private var stoppedAt = 0L

    override fun onStart() {
        super.onStart()
        val away = SystemClock.elapsedRealtime() - stoppedAt
        if (Graph.prefs.appLock && (stoppedAt == 0L || away > 60_000)) locked.value = true
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
    }

    private fun handle(intent: Intent?) {
        // Screenshot or receipt shared from Gallery / another app.
        if (intent?.type?.startsWith("image/") == true) {
            val uris = when (intent.action) {
                Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else -> emptyList()
            }
            if (uris.isNotEmpty()) scanUris.value = uris.take(10)
            intent.action = null
        }
        // Setup link from the setup page: save the personal token, then go straight on.
        if (intent?.data?.scheme == "douitrack" && intent.data?.host == "setup") {
            val token = intent.getStringExtra("token") ?: intent.data?.getQueryParameter("t")
            if (!token.isNullOrBlank() && token.length in 20..512) {
                // Any app or web page can open this link, so never swap an existing account without asking.
                if (Graph.prefs.token.isBlank()) applyToken(token)
                else if (token != Graph.prefs.token) pendingToken.value = token
            }
            intent.data = null
        }
        if (intent?.getStringExtra(Reminders.EXTRA_OPEN) == "home") {
            openHome.value = true
            intent.removeExtra(Reminders.EXTRA_OPEN)
        }
        if (intent?.getStringExtra(Reminders.EXTRA_OPEN) == "update") {
            AppModel.updateRequested.value = true
            openHome.value = true
            intent.removeExtra(Reminders.EXTRA_OPEN)
        }
        if (intent?.getStringExtra(Reminders.EXTRA_OPEN) == "weekly") {
            openWeekly.value = true
            intent.removeExtra(Reminders.EXTRA_OPEN)
        }
        if (intent?.getStringExtra(Reminders.EXTRA_OPEN) == "report") {
            openReport.value = intent.getStringExtra(Reminders.EXTRA_MONTH) ?: java.time.YearMonth.from(today()).minusMonths(1).toString()
            intent.removeExtra(Reminders.EXTRA_OPEN)
        }
        if (intent?.getStringExtra(Reminders.EXTRA_OPEN) == "add") {
            openAdd.value = intent.getStringExtra(Reminders.EXTRA_METHOD) ?: "Cash"
            intent.removeExtra(Reminders.EXTRA_OPEN)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        // Wake the server and fill caches in parallel while the first screen draws.
        if (savedInstanceState == null) AppModel.prewarm(Graph.scope)
        setContent {
            val mode by AppModel.themeMode.collectAsState()
            LaunchedEffect(mode) {
                val dark = { res: android.content.res.Resources ->
                    when (mode) { "dark" -> true; "light" -> false
                        else -> (res.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES }
                }
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, dark),
                    navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF), android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b), dark),
                )
            }
            DouitrackTheme(mode) {
                if (locked.value) {
                    LockScreen(onUnlock = { authenticate(this@MainActivity, "Unlock Douitrack") { locked.value = false } })
                    return@DouitrackTheme
                }
                var onboarded by rememberSaveable { mutableStateOf(Graph.prefs.onboarded) }
                if (!onboarded) {
                    OnboardingScreen(onDone = { Graph.prefs.onboarded = true; onboarded = true })
                    return@DouitrackTheme
                }
                var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
                // Screens opened from Settings go back to Settings.
                var fromSettings by rememberSaveable { mutableStateOf(false) }
                var sub by rememberSaveable { mutableStateOf(Sub.NONE) }
                var activityFilter by rememberSaveable { mutableStateOf<String?>(null) }
                var openTxn by remember { mutableStateOf<TxnRow?>(null) }
                var openPlan by remember { mutableStateOf<String?>(null) }
                var itemDraft by remember { mutableStateOf<TxnRow?>(null) }
                var planSection by remember { mutableStateOf<Int?>(null) }
                var adding by rememberSaveable { mutableStateOf(false) }
                var addMethod by rememberSaveable { mutableStateOf("Cash") }
                val shared = scanUris.value
                LaunchedEffect(shared) { if (shared != null) { adding = false; sub = Sub.SCAN } }
                val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
                    if (uris.isNotEmpty()) scanUris.value = uris
                }
                // Camera: photo goes to app cache (never the gallery), then the same scanner reads it.
                var photoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
                val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
                    val u = photoUri
                    if (ok && u != null) scanUris.value = listOf(u)
                }
                var reportMonth by rememberSaveable { mutableStateOf(java.time.YearMonth.from(today()).minusMonths(1).toString()) }
                val goReport = openReport.value
                LaunchedEffect(goReport) { if (goReport != null) { reportMonth = goReport; fromSettings = false; sub = Sub.REPORT; openReport.value = null } }
                val goWeekly = openWeekly.value
                LaunchedEffect(goWeekly) { if (goWeekly) { sub = Sub.WEEKLY; openWeekly.value = false } }
                val goHome = openHome.value
                LaunchedEffect(goHome) { if (goHome) { tab = Tab.HOME; sub = Sub.NONE; openHome.value = false } }
                val pendingAdd = openAdd.value
                LaunchedEffect(pendingAdd) {
                    if (pendingAdd != null) { addMethod = pendingAdd; adding = true; openAdd.value = null }
                }
                // Ask once for notification permission (Android 13+) so reminders can show.
                val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33 && !Graph.prefs.askedNotifPermission &&
                        (Graph.prefs.walletReminder || Graph.prefs.eveningReminder)) {
                        Graph.prefs.askedNotifPermission = true
                        permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                val homeList = rememberLazyListState()
                val activityList = rememberLazyListState()
                // Full "+ Add" at the top of a list; just "+" once scrolled so it stops covering content.
                val fabExpanded by remember {
                    derivedStateOf {
                        val st = if (tab == Tab.ACTIVITY) activityList else homeList
                        st.firstVisibleItemIndex == 0 && st.firstVisibleItemScrollOffset < 40
                    }
                }

                val back: () -> Unit = {
                    sub = if (fromSettings && sub != Sub.SETTINGS && sub != Sub.NONE) Sub.SETTINGS else Sub.NONE
                    if (sub == Sub.NONE) fromSettings = false
                }
                BackHandler(enabled = sub != Sub.NONE || tab != Tab.HOME) {
                    if (sub != Sub.NONE) back() else tab = Tab.HOME
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        if (sub == Sub.NONE) androidx.compose.foundation.layout.Column {
                          androidx.compose.material3.HorizontalDivider(color = my.douitrack.ui.theme.LocalSemantic.current.hairline)
                          NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                            Tab.entries.forEach { t ->
                                NavigationBarItem(
                                    selected = tab == t,
                                    onClick = { tab = t; if (t == Tab.ACTIVITY) activityFilter = null },
                                    icon = { Icon(if (tab == t) t.icon else t.idle, contentDescription = t.label) },
                                    label = { Text(t.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            }
                          }
                        }
                    },
                    floatingActionButton = {
                        AnimatedVisibility(sub == Sub.NONE && (tab == Tab.HOME || tab == Tab.ACTIVITY), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                            ExtendedFloatingActionButton(
                                onClick = { addMethod = "Cash"; adding = true },
                                icon = { Icon(Icons.Rounded.Add, null) },
                                text = { Text(tr("Add", "Tambah")) },
                                expanded = fabExpanded,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    },
                ) { pad ->
                    AnimatedContent(targetState = sub to tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "nav") { (s, t) ->
                        when (s) {
                            Sub.SETTINGS -> SettingsScreen(pad, onBack = back,
                                onOpenSources = { sub = Sub.SOURCES }, onOpenLog = { sub = Sub.LOG }, onOpenBudget = { sub = Sub.BUDGET }, onOpenInstalments = { sub = Sub.INSTALMENTS },
                                onOpenReport = { reportMonth = java.time.YearMonth.from(today()).minusMonths(1).toString(); sub = Sub.REPORT },
                                onOpenPlan = { s2 -> fromSettings = false; sub = Sub.NONE; if (s2 == 2) tab = Tab.ACCOUNTS else { planSection = s2; tab = Tab.PLAN } })
                            Sub.SOURCES -> PaymentAppsScreen(pad, onBack = back)
                            Sub.LOG -> DebugScreen(pad, onBack = back)
                            Sub.BUDGET -> BudgetScreen(pad, onBack = back)
                            Sub.INSTALMENTS -> InstalmentsScreen(pad, onBack = back)
                            Sub.WEEKLY -> WeeklyScreen(pad, onBack = { sub = Sub.NONE })
                            Sub.REVIEW -> ReviewScreen(pad, onBack = back, onOpenTxn = { openTxn = it })
                            Sub.REPORT -> ReportScreen(pad, java.time.YearMonth.parse(reportMonth), onBack = back, onOpenTxn = { openTxn = it })
                            Sub.SCAN -> ScanScreen(pad, scanUris.value.orEmpty(), onDone = {
                                scanUris.value = null; sub = Sub.NONE
                                // Camera photos of receipts are only needed for the scan.
                                java.io.File(cacheDir, "receipts").listFiles()?.forEach { it.delete() }
                            })
                            Sub.NONE -> when (t) {
                                Tab.HOME -> HomeScreen(pad, onOpenTxn = { openTxn = it }, onSeeAll = { activityFilter = it; tab = Tab.ACTIVITY },
                                    onOpenInsights = { tab = Tab.INSIGHTS }, onOpenBudget = { sub = Sub.BUDGET }, listState = homeList,
                                    onOpenSettings = { fromSettings = true; sub = Sub.SETTINGS }, onOpenReview = { sub = Sub.REVIEW },
                                    onOpenGoals = { planSection = 0; tab = Tab.PLAN },
                                    onAdd = { addMethod = "Cash"; adding = true },
                                    onOpenReport = { reportMonth = java.time.YearMonth.from(today()).toString(); fromSettings = false; sub = Sub.REPORT })
                                Tab.ACCOUNTS -> AccountsScreen(pad)
                                Tab.ACTIVITY -> ActivityScreen(pad, activityFilter, onOpenTxn = { openTxn = it }, listState = activityList)
                                Tab.INSIGHTS -> InsightsScreen(pad, onOpenTxn = { openTxn = it }, onOpenWeek = { sub = Sub.WEEKLY },
                                    onOpenReport = { m -> reportMonth = m.toString(); fromSettings = false; sub = Sub.REPORT })
                                Tab.PLAN -> PlanScreen(pad, itemDraft, onDraftUsed = { itemDraft = null }, openSection = planSection, onSectionUsed = { planSection = null })
                            }
                        }
                    }
                }

                openTxn?.let { TxnSheet(it, onDismiss = { openTxn = null },
                    onTrackItem = { t -> itemDraft = t; sub = Sub.NONE; tab = Tab.PLAN },
                    onOpenPlan = { id -> openPlan = id }) }
                openPlan?.let { InstalmentSheet(it, onDismiss = { openPlan = null }) }
                pendingToken.value?.let { t ->
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { pendingToken.value = null },
                        title = { Text("Switch to another account?") },
                        text = { Text("A setup link wants to connect Douitrack to a different account. Your payments would then be saved there instead. Only continue if you opened this link yourself to set up this phone.") },
                        confirmButton = { androidx.compose.material3.TextButton(onClick = { pendingToken.value = null; applyToken(t) }) { Text("Switch") } },
                        dismissButton = { androidx.compose.material3.TextButton(onClick = { pendingToken.value = null }) { Text("Keep current") } },
                    )
                }
                if (adding) AddSheet(onDismiss = { adding = false }, initialMethod = addMethod, onScan = {
                    adding = false
                    pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, onCamera = {
                    adding = false
                    val dir = java.io.File(cacheDir, "receipts").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                    val f = java.io.File(dir, "receipt-${System.currentTimeMillis()}.jpg")
                    val u = androidx.core.content.FileProvider.getUriForFile(this@MainActivity, "$packageName.updates", f)
                    photoUri = u
                    runCatching { takePhoto.launch(u) }
                })
            }
        }
    }
}
