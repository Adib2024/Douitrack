package my.douitrack.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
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
import my.douitrack.Graph
import my.douitrack.ui.theme.DouitrackTheme

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    ACTIVITY("Activity", Icons.AutoMirrored.Rounded.ReceiptLong),
    INSIGHTS("Insights", Icons.Rounded.BarChart),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

private enum class Sub { NONE, SOURCES, LOG, BUDGET }

class MainActivity : ComponentActivity() {
    /** Set when a reminder notification is tapped: open Add with this "Paid with". */
    private val openAdd = mutableStateOf<String?>(null)
    private val openHome = mutableStateOf(false)

    private fun handle(intent: Intent?) {
        // Setup link from the setup page: save the personal token, then go straight on.
        if (intent?.data?.scheme == "douitrack" && intent.data?.host == "setup") {
            val token = intent.getStringExtra("token") ?: intent.data?.getQueryParameter("t")
            if (!token.isNullOrBlank() && token.length in 20..512) {
                if (token != Graph.prefs.token) {
                    // A different person: never show the previous person's saved data.
                    MonthRepo.clear(); Graph.prefs.cachedSummary = null
                }
                Graph.prefs.token = token
                my.douitrack.work.UploadWorker.enqueue(this)
                android.widget.Toast.makeText(this, "Connected ✓", android.widget.Toast.LENGTH_LONG).show()
            }
            intent.data = null
        }
        if (intent?.getStringExtra(Reminders.EXTRA_OPEN) == "update") {
            AppModel.updateRequested.value = true
            openHome.value = true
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
        enableEdgeToEdge()
        setContent {
            DouitrackTheme {
                var onboarded by rememberSaveable { mutableStateOf(Graph.prefs.onboarded) }
                if (!onboarded) {
                    OnboardingScreen(onDone = { Graph.prefs.onboarded = true; onboarded = true })
                    return@DouitrackTheme
                }
                var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
                var sub by rememberSaveable { mutableStateOf(Sub.NONE) }
                var activityFilter by rememberSaveable { mutableStateOf<String?>(null) }
                var openTxn by remember { mutableStateOf<TxnRow?>(null) }
                var adding by rememberSaveable { mutableStateOf(false) }
                var addMethod by rememberSaveable { mutableStateOf("Cash") }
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

                BackHandler(enabled = sub != Sub.NONE || tab != Tab.HOME) {
                    if (sub != Sub.NONE) sub = Sub.NONE else tab = Tab.HOME
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        if (sub == Sub.NONE) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                            Tab.entries.forEach { t ->
                                NavigationBarItem(
                                    selected = tab == t,
                                    onClick = { tab = t; if (t == Tab.ACTIVITY) activityFilter = null },
                                    icon = { Icon(t.icon, contentDescription = t.label) },
                                    label = { Text(t.label) },
                                    colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                                )
                            }
                        }
                    },
                    floatingActionButton = {
                        AnimatedVisibility(sub == Sub.NONE && (tab == Tab.HOME || tab == Tab.ACTIVITY), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                            ExtendedFloatingActionButton(
                                onClick = { addMethod = "Cash"; adding = true },
                                icon = { Icon(Icons.Rounded.Add, null) },
                                text = { Text("Add") },
                                expanded = fabExpanded,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    },
                ) { pad ->
                    AnimatedContent(targetState = sub to tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "nav") { (s, t) ->
                        when (s) {
                            Sub.SOURCES -> PaymentAppsScreen(pad, onBack = { sub = Sub.NONE })
                            Sub.LOG -> DebugScreen(pad, onBack = { sub = Sub.NONE })
                            Sub.BUDGET -> BudgetScreen(pad, onBack = { sub = Sub.NONE })
                            Sub.NONE -> when (t) {
                                Tab.HOME -> HomeScreen(pad, onOpenTxn = { openTxn = it }, onSeeAll = { activityFilter = it; tab = Tab.ACTIVITY },
                                    onOpenInsights = { tab = Tab.INSIGHTS }, onOpenBudget = { sub = Sub.BUDGET }, listState = homeList)
                                Tab.ACTIVITY -> ActivityScreen(pad, activityFilter, onOpenTxn = { openTxn = it }, listState = activityList)
                                Tab.INSIGHTS -> InsightsScreen(pad, onOpenTxn = { openTxn = it })
                                Tab.SETTINGS -> SettingsScreen(pad, onOpenSources = { sub = Sub.SOURCES }, onOpenLog = { sub = Sub.LOG }, onOpenBudget = { sub = Sub.BUDGET })
                            }
                        }
                    }
                }

                openTxn?.let { TxnSheet(it, onDismiss = { openTxn = null }) }
                if (adding) AddSheet(onDismiss = { adding = false }, initialMethod = addMethod)
            }
        }
    }
}
