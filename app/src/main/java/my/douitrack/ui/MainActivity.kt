package my.douitrack.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import my.douitrack.Graph

private val Teal = Color(0xFF0F766E)

@Composable
fun DouitrackTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme())
        darkColorScheme(primary = Color(0xFF5EEAD4), secondary = Color(0xFF99F6E4))
    else lightColorScheme(primary = Teal, secondary = Color(0xFF115E59))
    MaterialTheme(colorScheme = scheme, content = content)
}

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    ADD("Add", Icons.Filled.Add),
    DEBUG("Debug", Icons.Filled.Info),
    SETTINGS("Settings", Icons.Filled.Settings),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DouitrackTheme {
                var onboarded by rememberSaveable { mutableStateOf(Graph.prefs.onboarded) }
                if (!onboarded) {
                    OnboardingScreen(onDone = { Graph.prefs.onboarded = true; onboarded = true })
                } else {
                    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
                    Scaffold(
                        bottomBar = {
                            NavigationBar {
                                Tab.entries.forEach { t ->
                                    NavigationBarItem(
                                        selected = tab == t,
                                        onClick = { tab = t },
                                        icon = { Icon(t.icon, contentDescription = t.label) },
                                        label = { Text(t.label) },
                                    )
                                }
                            }
                        }
                    ) { pad ->
                        val m = Modifier.padding(pad)
                        when (tab) {
                            Tab.HOME -> HomeScreen(m)
                            Tab.ADD -> AddScreen(m, onSaved = { tab = Tab.HOME })
                            Tab.DEBUG -> DebugScreen(m)
                            Tab.SETTINGS -> SettingsScreen(m)
                        }
                    }
                }
            }
        }
    }
}
