@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package my.douitrack.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToLong

data class SplitPerson(val id: String, val name: String, val share: Double, val paid: Boolean)
data class Split(val id: String, val txnId: String, val title: String, val total: Double, val myShare: Double, val people: List<SplitPerson>) {
    val owed get() = people.filter { !it.paid }.sumOf { it.share }
}

suspend fun loadSplits(): Pair<List<Split>, Double> {
    val j = JSONObject(Graph.api.splits())
    val a = j.getJSONArray("splits")
    return (0 until a.length()).map { a.getJSONObject(it) }.map { s ->
        val p = s.getJSONArray("people")
        Split(s.getString("id"), s.getString("txn_id"), s.getString("title"), s.getDouble("total"), s.getDouble("my_share"),
            (0 until p.length()).map { p.getJSONObject(it) }.map { SplitPerson(it.getString("id"), it.getString("name"), it.getDouble("share"), it.getBoolean("paid")) })
    } to j.getDouble("owed")
}

/** WhatsApp (or any app) message asking for a share back. */
fun remind(ctx: Context, s: Split, p: SplitPerson) {
    val text = "Hi ${p.name.split(" ").first()}, your share for ${s.title} is ${rm(p.share)}. Terima kasih! 🙂"
    val base = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    val wa = Intent(base).setPackage("com.whatsapp")
    runCatching { ctx.startActivity(wa.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { ctx.startActivity(Intent.createChooser(base, "Send reminder").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private class Who(name: String, share: String) {
    var name by mutableStateOf(name)
    var share by mutableStateOf(share)
}

private fun cents(v: Double) = (v * 100).roundToLong()

/** Split a payment: add people, equally or by amount; only your share stays on the payment. */
@Composable
fun SplitSheet(t: TxnRow, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val total = t.fullAmount ?: t.amount
    val people = remember { mutableStateListOf(Who("", "")) }
    var equal by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    // Equal split in cents; any leftover cent stays with you.
    val n = people.size + 1
    val each = cents(total) / n
    val shares = if (equal) people.map { each / 100.0 } else people.map { it.share.toDoubleOrNull() ?: 0.0 }
    val mine = (cents(total) - shares.sumOf { cents(it) }) / 100.0

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Split a bill", style = MaterialTheme.typography.titleLarge)
            SurfaceCard {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(categoryVisual(t.category), size = 40.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text("${dayLabel(t.date)}${t.source?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(rm(total), style = Money.Medium)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = equal, onClick = { equal = true }, label = { Text("Equally") })
                FilterChip(selected = !equal, onClick = { equal = false }, label = { Text("By amount") })
            }
            Text("Who shared it with you?", style = MaterialTheme.typography.titleSmall)
            people.forEachIndexed { i, p ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(p.name, { p.name = it.take(40) }, placeholder = { Text("Name, e.g. Ali") }, singleLine = true,
                        shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1.4f))
                    if (equal) Text(rm(shares[i]), style = Money.Small, modifier = Modifier.weight(0.8f))
                    else OutlinedTextField(p.share, { p.share = it.filter { c -> c.isDigit() || c == '.' } }, prefix = { Text("RM ") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { if (people.size > 1) people.removeAt(i) }, enabled = people.size > 1) { Icon(Icons.Rounded.Close, "Remove") }
                }
            }
            TextButton(onClick = { people.add(Who("", "")) }) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Text(" Add person") }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Your share", style = MaterialTheme.typography.bodyLarge)
                    Text("Only this counts toward your budget", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(rm(mine), style = Money.Medium, color = if (mine < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Button(
                enabled = !busy && mine >= 0 && people.all { it.name.isNotBlank() } && shares.all { it > 0 },
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            Graph.api.splitsOp(JSONObject().put("op", "create").put("txn_id", t.id).put("my_share", mine)
                                .put("people", JSONArray(people.mapIndexed { i, p -> JSONObject().put("name", p.name.trim()).put("share", shares[i]) })))
                            AppModel.changed(); state.hide(); onDismiss()
                        } catch (e: Exception) { err = friendlyError(e) }
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (mine < 0) "Shares are more than the bill" else "Split · you pay ${rm(mine)}") }
            Text("When someone pays you back by DuitNow, Douitrack matches it to their share automatically — it won't count as income.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Plan → Split: who still owes you, with reminders and undo. */
@Composable
fun SplitsSection(splits: List<Split>, owed: Double, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sem = LocalSemantic.current
    var err by remember { mutableStateOf<String?>(null) }
    /** Run a change; on failure say so instead of silently doing nothing. */
    fun op(body: JSONObject, after: () -> Unit) {
        scope.launch {
            try { Graph.api.splitsOp(body); err = null; after() }
            catch (e: Exception) { err = "Couldn't save that change — ${friendlyError(e)}" }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        SurfaceCard {
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Still owed to you", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(rm(owed), style = Money.Large.copy(fontSize = Money.Hero.fontSize * 0.7f))
                }
                Text("${splits.size} shared bill${if (splits.size == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        splits.forEach { s ->
            SurfaceCard {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text("${rm(s.total)} · you paid ${rm(s.myShare)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = {
                            op(JSONObject().put("op", "delete").put("id", s.id)) { AppModel.changed(); onChanged() }
                        }) { Text("Undo") }
                    }
                    s.people.forEach { p ->
                        Row(Modifier.padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            // Whole name area toggles "paid", so TalkBack reads e.g. "Ali, Owes you, checkbox, not checked".
                            Row(Modifier.weight(1f).toggleable(value = p.paid, role = Role.Checkbox, onValueChange = { v ->
                                op(JSONObject().put("op", "paid").put("person_id", p.id).put("paid", v)) { onChanged() }
                            }), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = p.paid, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(if (p.paid) "Paid back" else "Owes you", style = MaterialTheme.typography.labelSmall,
                                        color = if (p.paid) sem.success else sem.warning)
                                }
                            }
                            Text(rm(p.share), style = Money.Small, color = if (p.paid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            if (!p.paid) OutlinedButton(onClick = { remind(ctx, s, p) }, modifier = Modifier.padding(start = 8.dp).height(36.dp)) { Text("Remind") }
                        }
                    }
                }
            }
        }
    }
}

