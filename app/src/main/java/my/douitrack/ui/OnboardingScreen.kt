package my.douitrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import my.douitrack.Graph

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var access by remember { mutableStateOf(hasNotificationAccess(ctx)) }
    var hasToken by remember { mutableStateOf(Graph.prefs.token.isNotEmpty()) }

    // Re-check access when coming back from system settings.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) access = hasNotificationAccess(ctx) }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Welcome to Douitrack", style = MaterialTheme.typography.headlineMedium)
            Text("Douitrack reads payment notifications from your bank apps (MAE, Maybank, PB engage, Setel) and logs each expense automatically. OTP/TAC/PIN messages are dropped and never stored.")

            Text("1. Allow notification access " + if (access) "✓" else "", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { openNotificationAccess(ctx) }) { Text(if (access) "Access granted" else "Open settings") }

            Text("2. Enter your ingest token " + if (hasToken) "✓" else "", style = MaterialTheme.typography.titleMedium)
            Text("The same value you saved as INGEST_TOKEN in Supabase → Edge Functions → Secrets.", style = MaterialTheme.typography.bodySmall)
            TokenField { hasToken = Graph.prefs.token.isNotEmpty() }

            Button(onClick = onDone, enabled = access && hasToken, modifier = Modifier.fillMaxWidth()) { Text("Start tracking") }
            TextButton(onClick = onDone) { Text("Skip for now") }
        }
    }
}
