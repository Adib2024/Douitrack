package my.douitrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class PlanPart(val id: String, val date: String, val amount: Double, val part: Int) {
    val paid get() = date <= today().toString()
}
data class InstalmentPlan(val planId: String, val merchant: String?, val category: String, val source: String?, val total: Double, val count: Int, val parts: List<PlanPart>) {
    val paidCount get() = parts.count { it.paid }
    val paidAmount get() = parts.filter { it.paid }.sumOf { it.amount }
    val done get() = paidCount >= count
    val next get() = parts.firstOrNull { !it.paid }
}

suspend fun loadPlans(): List<InstalmentPlan> {
    val a = JSONObject(Graph.api.instalments()).getJSONArray("plans")
    return (0 until a.length()).map { a.getJSONObject(it) }.map { p ->
        val ps = p.getJSONArray("parts")
        InstalmentPlan(
            p.getString("plan_id"), p.optString("merchant").takeIf { !p.isNull("merchant") && it.isNotEmpty() },
            p.getString("category"), p.optString("source").takeIf { !p.isNull("source") && it.isNotEmpty() },
            p.getDouble("total"), p.getInt("count"),
            (0 until ps.length()).map { ps.getJSONObject(it) }.map { PlanPart(it.getString("id"), it.getString("date"), it.getDouble("amount"), it.getInt("part")) },
        )
    }
}

private val monthName = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)
private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** "Pay in instalments": pick how many monthly parts. */
@Composable
fun SplitInstalmentsDialog(t: TxnRow, onDismiss: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var parts by remember { mutableIntStateOf(3) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pay in instalments") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("For SPayLater, Atome, Grab PayLater or card instalments. Only each month's part counts toward that month's budget.",
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 3, 4, 6, 12).forEach { n -> FilterChip(selected = parts == n, onClick = { parts = n }, label = { Text("$n") }) }
                }
                Text("${parts} × ${rm(t.amount / parts)} a month, starting ${dayLabel(t.date)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try { Graph.api.splitInstalments(t.id, parts); AppModel.changed(); onDone() } catch (e: Exception) { err = friendlyError(e) }
                    busy = false
                }
            }) { Text(if (busy) "Splitting…" else "Split into $parts") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Schedule for one plan, with undo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstalmentSheet(planId: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var plan by remember { mutableStateOf<InstalmentPlan?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var confirmUndo by remember { mutableStateOf(false) }
    LaunchedEffect(planId) {
        try { plan = loadPlans().firstOrNull { it.planId == planId }; if (plan == null) err = "Plan not found" } catch (e: Exception) { err = friendlyError(e) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val p = plan
            if (p == null) { if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error) else SkeletonRows(3); return@Column }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                IconBadge(categoryVisual(p.category), size = 56.dp)
                Spacer(Modifier.height(10.dp))
                Text(p.merchant ?: p.category, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(rm(p.total), style = Money.Large.copy(fontSize = Money.Hero.fontSize * 0.75f))
                Text("${p.count} monthly parts of ${rm(p.parts.first().amount)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), MaterialTheme.shapes.medium).padding(12.dp)) {
                Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Only the part due each month counts toward that month's budget.", style = MaterialTheme.typography.bodySmall)
            }
            Text("SCHEDULE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)) {
                p.parts.forEachIndexed { i, part ->
                    val d = LocalDate.parse(part.date)
                    val isNext = part == p.next
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(28.dp).let {
                                if (part.paid) it.background(LocalSemantic.current.success, CircleShape)
                                else it.border(2.dp, if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (part.paid) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(16.dp))
                            else Text("${part.part}", style = MaterialTheme.typography.labelMedium,
                                color = if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Part ${part.part} · ${d.format(monthName)}", style = MaterialTheme.typography.bodyLarge)
                            Text(if (part.paid) "Paid ${d.format(shortDate)}" else "Due ${d.format(shortDate)}" + if (isNext) " · reminder the day before" else "",
                                style = MaterialTheme.typography.bodySmall, color = if (part.paid) LocalSemantic.current.success else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(rm(part.amount), style = Money.Medium)
                    }
                    if (i < p.parts.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            BudgetBar(p.paidCount.toDouble() / p.count, progress = true)
            Row { Text("${rm(p.paidAmount)} paid", style = Money.Small, modifier = Modifier.weight(1f)); Text("${rm(p.total - p.paidAmount)} left", style = Money.Small) }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = {
                    if (!confirmUndo) { confirmUndo = true; return@OutlinedButton }
                    scope.launch {
                        try { Graph.api.undoInstalments(p.planId); AppModel.changed(); state.hide(); onDismiss() } catch (e: Exception) { err = friendlyError(e) }
                    }
                }, modifier = Modifier.weight(1f).height(50.dp)) { Text(if (confirmUndo) "Confirm undo" else "Undo instalments") }
                Button(onClick = { scope.launch { state.hide(); onDismiss() } }, modifier = Modifier.weight(1f).height(50.dp)) { Text("Done") }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Settings → Instalments: every plan, active first. */
@Composable
fun InstalmentsScreen(contentPadding: PaddingValues, onBack: () -> Unit) {
    var plans by remember { mutableStateOf<List<InstalmentPlan>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    val version by AppModel.version.collectAsState()
    LaunchedEffect(version) { try { plans = loadPlans(); err = null } catch (e: Exception) { err = friendlyError(e) } }

    LazyColumn(Modifier.fillMaxSize().padding(contentPadding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SubScreenHeader("Instalments", onBack) }
        err?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        val list = plans
        when {
            list == null && err == null -> item { SurfaceCard { SkeletonRows(3) } }
            list != null && list.isEmpty() -> item {
                EmptyState(Icons.Rounded.CalendarMonth, "No instalments yet",
                    "Bought something with SPayLater or Atome? Open it in Activity and tap “Pay in instalments”.")
            }
            list != null -> items(list, key = { it.planId }) { p ->
                SurfaceCard(onClick = { open = p.planId }) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(categoryVisual(p.category), size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.merchant ?: p.category, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(if (p.done) "Fully paid" else "Next: ${rm(p.next!!.amount)} on ${LocalDate.parse(p.next!!.date).format(shortDate)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (p.done) LocalSemantic.current.success else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(rm(p.total), style = Money.Medium)
                                Text("${p.paidCount} of ${p.count} paid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        BudgetBar(p.paidCount.toDouble() / p.count, height = 6.dp, progress = true)
                    }
                }
            }
        }
    }
    open?.let { InstalmentSheet(it, onDismiss = { open = null }) }
}
