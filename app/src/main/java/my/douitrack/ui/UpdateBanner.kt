package my.douitrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.BuildConfig
import my.douitrack.Graph
import my.douitrack.update.Updater

/**
 * Shows "vN available → Update" when GitHub has a newer release.
 * [auto] = check automatically (throttled to every 6 h); otherwise only on button press.
 */
@Composable
fun UpdateBanner(auto: Boolean, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<Updater.Release?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(-1f) }

    fun check() = scope.launch {
        status = "Checking…"
        status = try {
            val r = Updater.latest()
            Graph.prefs.lastUpdateCheck = System.currentTimeMillis()
            if (r != null && Updater.isNewer(r)) { release = r; null } else "Up to date (v${BuildConfig.VERSION_CODE})"
        } catch (e: Exception) { "Update check failed: ${e.message}" }
    }

    val forced by AppModel.updateRequested.collectAsState()
    LaunchedEffect(auto, forced) {
        if (auto && (forced || System.currentTimeMillis() - Graph.prefs.lastUpdateCheck > 3600_000L)) {
            AppModel.updateRequested.value = false
            runCatching { Updater.latest() }.getOrNull()?.let {
                Graph.prefs.lastUpdateCheck = System.currentTimeMillis()
                if (Updater.isNewer(it)) release = it
            }
        }
    }

    val r = release
    if (r != null) {
        Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Update available: ${r.tag} (you have v${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.titleSmall)
                r.notes.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith("Built from") && !it.startsWith("Install:") }
                    ?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (progress >= 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = progress < 0f, onClick = {
                        if (!Updater.canInstall(ctx)) {
                            status = "Allow “Install unknown apps” for Douitrack, come back, then tap Update again."
                            Updater.openInstallPermission(ctx)
                            return@Button
                        }
                        scope.launch {
                            status = "Downloading…"; progress = 0f
                            try {
                                val apk = Updater.download(ctx, r) { progress = it }
                                status = "Tap Install. If Play Protect blocks it, turn Play Protect off briefly."
                                Updater.install(ctx, apk)
                            } catch (e: Exception) {
                                status = "Failed: ${e.message}"
                            }
                            progress = -1f
                        }
                    }) { Text("Update") }
                    OutlinedButton(onClick = { release = null }) { Text("Later") }
                }
            }
        }
    } else if (!auto) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick = { check() }) { Text("Check for updates") }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
