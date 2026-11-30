package my.douitrack.ui

import android.os.Bundle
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
    SETTINGS("Settings", Icons.Rounded.Settings),
}

private enum class Sub { NONE, SOURCES, LOG }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                        AnimatedVisibility(sub == Sub.NONE && tab != Tab.SETTINGS, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                            ExtendedFloatingActionButton(
                                onClick = { adding = true },
                                icon = { Icon(Icons.Rounded.Add, null) },
                                text = { Text("Add") },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    },
                ) { pad ->
                    AnimatedContent(targetState = sub to tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "nav") { (s, t) ->
                        when (s) {
                            Sub.SOURCES -> SourcesScreen(pad, onBack = { sub = Sub.NONE })
                            Sub.LOG -> DebugScreen(pad, onBack = { sub = Sub.NONE })
                            Sub.NONE -> when (t) {
                                Tab.HOME -> HomeScreen(pad, onOpenTxn = { openTxn = it }, onSeeAll = { activityFilter = it; tab = Tab.ACTIVITY })
                                Tab.ACTIVITY -> ActivityScreen(pad, activityFilter, onOpenTxn = { openTxn = it })
                                Tab.SETTINGS -> SettingsScreen(pad, onOpenSources = { sub = Sub.SOURCES }, onOpenLog = { sub = Sub.LOG })
                            }
                        }
                    }
                }

                openTxn?.let { TxnSheet(it, onDismiss = { openTxn = null }) }
                if (adding) AddSheet(onDismiss = { adding = false })
            }
        }
    }
}
