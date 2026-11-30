package my.douitrack.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.data.RuleEntity
import my.douitrack.parser.Categories
import org.json.JSONObject

data class Line(val line: String, val spent: Double, val budget: Double)
data class TxnRow(val id: String, val date: String, val amount: Double, val merchant: String?, val category: String, val source: String?, val note: String?, val origin: String?)
data class Summary(
    val month: String, val lines: List<Line>, val totalSpent: Double, val totalBudget: Double,
    val today: Double, val week: Double, val outOfBudget: Double, val recent: List<TxnRow>,
)

fun parseSummary(j: JSONObject): Summary {
    val lines = j.getJSONArray("lines").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { Line(it.getString("line"), it.getDouble("spent"), it.getDouble("budget")) }
    }
    val recent = j.getJSONArray("recent").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            TxnRow(it.getString("id"), it.getString("date"), it.getDouble("amount"),
                it.optString("merchant").takeIf { s -> s.isNotEmpty() && s != "null" },
                it.getString("category"),
                it.optString("source").takeIf { s -> s.isNotEmpty() && s != "null" },
                it.optString("note").takeIf { s -> s.isNotEmpty() && s != "null" },
                it.optString("origin"))
        }
    }
    return Summary(j.getString("month"), lines, j.getDouble("totalSpent"), j.getDouble("totalBudget"),
        j.getDouble("todayTotal"), j.getDouble("weekTotal"), j.getDouble("outOfBudget"), recent)
}

@Composable
fun HomeScreen(modifier: Modifier) {
    val scope = rememberCoroutineScope()
    var summary by remember {
        mutableStateOf(Graph.prefs.cachedSummary?.let { runCatching { parseSummary(JSONObject(it)) }.getOrNull() })
    }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<TxnRow?>(null) }
    val pending by Graph.db.txns().pendingFlow().collectAsState(initial = emptyList())

    LaunchedEffect(refreshKey, pending.size) {
        loading = true
        error = try { summary = parseSummary(Graph.refreshSummary()); null } catch (e: Exception) { e.message ?: "error" }
        loading = false
    }

    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Douitrack", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { refreshKey++ }, enabled = !loading) { Text(if (loading) "Loading…" else "Refresh") }
            }
            UpdateBanner(auto = true, modifier = Modifier.padding(bottom = 8.dp))
            if (!hasNotificationAccess(Graph.app)) {
                Text("Notification access is OFF — nothing is being tracked. Fix in Settings.",
                    color = MaterialTheme.colorScheme.error)
            }
            error?.let { Text("Offline / error: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (pending.isNotEmpty()) {
                Text("${pending.size} waiting to upload" + (Graph.prefs.lastUploadError?.let { " — $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        val s = summary
        if (s == null) {
            item { Text("No data yet. Set your token in Settings, then Refresh.") }
        } else {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row {
                            Stat("Today", rm(s.today), Modifier.weight(1f))
                            Stat("This week", rm(s.week), Modifier.weight(1f))
                            Stat(s.month, "${rm(s.totalSpent)} / ${rm(s.totalBudget)}", Modifier.weight(1.4f))
                        }
                        if (s.outOfBudget != 0.0) {
                            Text("Out of budget (not counted): ${rm(s.outOfBudget)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            items(s.lines) { l -> BudgetLine(l) }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Recent", style = MaterialTheme.typography.titleMedium)
            }
            items(s.recent, key = { it.id }) { t ->
                Column(Modifier.fillMaxWidth().clickable { editing = t }.padding(vertical = 6.dp)) {
                    Row {
                        Text(t.merchant ?: t.note ?: "(no merchant)", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(rm(t.amount), fontWeight = FontWeight.Medium,
                            color = if (t.amount < 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    Text("${t.date} · ${t.category} · ${t.source ?: t.origin ?: ""}", style = MaterialTheme.typography.bodySmall,
                        color = if (t.category == Categories.UNVERIFIED || t.category == Categories.MISC) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    editing?.let { t ->
        EditDialog(t, onDismiss = { editing = null }, onSave = { cat, always ->
            scope.launch {
                error = try {
                    Graph.api.updateTxn(t.id, category = cat, always = always)
                    if (always && t.merchant != null) {
                        Graph.db.rules().upsert(RuleEntity(t.merchant.lowercase().trim(), cat)); Graph.invalidateParser()
                    }
                    null
                } catch (e: Exception) { e.message }
                editing = null; refreshKey++
            }
        }, onDelete = {
            scope.launch {
                error = try { Graph.api.deleteTxn(t.id); Graph.db.txns().delete(t.id); null } catch (e: Exception) { e.message }
                editing = null; refreshKey++
            }
        })
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BudgetLine(l: Line) {
    val frac = if (l.budget > 0) (l.spent / l.budget).toFloat() else 0f
    Column(Modifier.fillMaxWidth()) {
        Row {
            Text(l.line, Modifier.weight(1f))
            Text("${rm(l.spent)} / ${rm(l.budget)}", style = MaterialTheme.typography.bodySmall)
        }
        LinearProgressIndicator(
            progress = { frac.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            color = when {
                frac >= 1f -> MaterialTheme.colorScheme.error
                frac >= 0.8f -> androidx.compose.ui.graphics.Color(0xFFD97706)
                else -> MaterialTheme.colorScheme.primary
            },
        )
    }
}

@Composable
private fun EditDialog(t: TxnRow, onDismiss: () -> Unit, onSave: (String, Boolean) -> Unit, onDelete: () -> Unit) {
    var cat by remember { mutableStateOf(t.category) }
    var always by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${t.merchant ?: "Transaction"} · ${rm(t.amount)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Categories.ALL.forEach { c ->
                    Row(Modifier.fillMaxWidth().selectable(selected = cat == c, onClick = { cat = c }),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = cat == c, onClick = { cat = c })
                        Text(c + (Categories.BUDGET_LINE[c]?.let { "  ·  $it" } ?: "  ·  not counted"),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (t.merchant != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = always, onCheckedChange = { always = it })
                        Text("Always use this category for “${t.merchant}”", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(cat, always) }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }) {
                    Text(if (confirmDelete) "Really delete?" else "Delete", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
