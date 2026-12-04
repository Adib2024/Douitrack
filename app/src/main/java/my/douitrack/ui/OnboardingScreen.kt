package my.douitrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import my.douitrack.Graph
import my.douitrack.ui.theme.Brand
import my.douitrack.ui.theme.LocalSemantic

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val access = rememberOnResume { hasNotificationAccess(ctx) }
    var tokenSaved by remember { mutableStateOf(false) }
    // Re-read on resume: the setup link can connect the app while this screen is open.
    val linked = rememberOnResume { Graph.prefs.token.isNotEmpty() }
    val hasToken = linked || tokenSaved
    var name by remember { mutableStateOf(Graph.prefs.ownNames.joinToString(", ")) }
    var picking by remember { mutableStateOf(false) }
    var appsChosen by remember { mutableStateOf(Graph.prefs.appsChosen) }

    if (picking) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            PaymentAppsPicker(
                onSaved = { Graph.prefs.appsChosen = true; appsChosen = true; picking = false },
                modifier = Modifier.safeDrawingPadding(),
                header = {
                    Column(Modifier.padding(bottom = 4.dp)) {
                        Text("Which apps do you pay with?", style = MaterialTheme.typography.headlineMedium)
                        Text("We found these on your phone. Tick the ones you use for money.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
            )
        }
        return
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
            // Brand header
            Column(
                Modifier.fillMaxWidth().padding(16.dp).clip(MaterialTheme.shapes.extraLarge).background(Brand.HeroGradient).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(72.dp).background(Color.White, MaterialTheme.shapes.large), contentAlignment = Alignment.Center) {
                    LogoMark(Brand.Teal700, Brand.Teal700.copy(alpha = 0.55f), Brand.Teal400, size = 36.dp)
                }
                Spacer(Modifier.height(16.dp))
                Text("Douitrack", color = Color.White, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(6.dp))
                Text("Every ringgit you spend, tracked automatically from your bank notifications.",
                    color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Step(1, "Allow notification access", "So Douitrack can read payment alerts from your bank and e-wallet apps.", access) {
                    if (access) Text("Granted", color = LocalSemantic.current.success, style = MaterialTheme.typography.labelLarge)
                    else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { openNotificationAccess(ctx) }) { Text("Open settings") }
                        Text("Greyed out? App info → ⋮ → Allow restricted settings, then try again.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { openAppDetails(ctx) }) { Text("Open app info") }
                    }
                }
                Step(2, "Connect", if (hasToken) "Connected through your setup link." else "Open the setup link you were sent, or paste your token.", hasToken) {
                    if (!hasToken) TokenField { tokenSaved = Graph.prefs.token.isNotEmpty() }
                }
                Step(3, "Your banks & e-wallets", if (appsChosen) "${Graph.prefs.sources.count { it.enabled }} apps will be tracked." else "Pick the apps you pay with — we'll find them on your phone.", appsChosen) {
                    OutlinedButton(onClick = { picking = true }) { Text(if (appsChosen) "Change" else "Choose apps") }
                }
                Step(4, "Your name (optional)", "As your bank shows it, e.g. MUHAMMAD ALI BIN ABU. Money you send to yourself won't count as spending.", name.isNotBlank()) {
                    androidx.compose.material3.OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        placeholder = { Text("Full name") }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                    )
                }
                SurfaceCard {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text("Only whitelisted payment apps are read. Messages with OTP, TAC or PIN are dropped instantly and never stored or sent.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                Button(onClick = {
                    Graph.prefs.ownNames = name.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    Graph.invalidateParser(); onDone()
                }, enabled = access && hasToken, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Start tracking") }
                TextButton(onClick = onDone, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Skip for now") }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun Step(n: Int, title: String, body: String, done: Boolean, content: @Composable () -> Unit) {
    SurfaceCard {
        Row(Modifier.padding(16.dp)) {
            Box(
                Modifier.size(32.dp).background(if (done) LocalSemantic.current.success else MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                else Text("$n", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                content()
            }
        }
    }
}
