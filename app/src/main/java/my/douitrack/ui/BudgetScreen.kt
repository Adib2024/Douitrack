package my.douitrack.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.parser.Categories
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import kotlin.math.roundToInt

private class LineDraft(val id: Int, name: String, amount: String) {
    var name by mutableStateOf(name)
    var amount by mutableStateOf(amount)
    val value get() = amount.replace(",", "").toDoubleOrNull() ?: 0.0
}

/** Share of income per default line in "Suggest a budget" (50/30/20-ish: 80% spending, 20% saved). */
private val SUGGESTED = linkedMapOf(
    "Makan" to 0.25, "Minyak & tol" to 0.10, "Bil & langganan" to 0.08, "Kereta & kesihatan" to 0.07, "Lain-lain" to 0.30,
)
private const val SPEND_SHARE = 0.80

private fun round10(v: Double) = ((v / 10).roundToInt() * 10).toDouble()
private fun fmt(v: Double) = if (v == v.toLong().toDouble()) v.toLong().toString() else "%.2f".format(v)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetScreen(contentPadding: PaddingValues, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val sem = LocalSemantic.current
    val summary by AppModel.summary.collectAsState()
    var nextId by remember { mutableIntStateOf(0) }
    var income by remember { mutableStateOf(summary?.monthlyIncome?.let(::fmt) ?: "") }
    val lines = remember {
        mutableStateListOf<LineDraft>().apply {
            summary?.lines?.forEach { add(LineDraft(nextId++, it.line, fmt(it.budget))) }
        }
    }
    // category -> line id (null = not counted); custom categories tracked separately
    val mapping = remember {
        mutableStateMapOf<String, Int?>().apply {
            catalog().forEach { c -> put(c.category, lines.firstOrNull { it.name == c.line }?.id) }
        }
    }
    val customs = remember { mutableStateListOf<String>().apply { addAll(catalog().filter { it.custom }.map { it.category }) } }
    var editing by remember { mutableStateOf<LineDraft?>(null) }
    var saving by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var suggested by remember { mutableStateOf(false) }
    // Opened before the summary had loaded: fill the form once it arrives.
    LaunchedEffect(summary) {
        val s = summary ?: return@LaunchedEffect
        if (lines.isNotEmpty()) return@LaunchedEffect
        if (income.isBlank()) s.monthlyIncome?.let { income = fmt(it) }
        s.lines.forEach { lines.add(LineDraft(nextId++, it.line, fmt(it.budget))) }
        catalog().forEach { c -> mapping[c.category] = lines.firstOrNull { it.name == c.line }?.id }
    }

    val incomeV = income.replace(",", "").toDoubleOrNull()
    val total = lines.sumOf { it.value }
    val leftover = incomeV?.let { it - total }

    fun suggest() {
        val inc = incomeV ?: return
        if (lines.isNotEmpty() && lines.all { it.name in SUGGESTED }) {
            lines.forEach { it.amount = fmt(round10(inc * SUGGESTED.getValue(it.name))) }
        } else if (lines.isNotEmpty()) {
            val cur = lines.sumOf { it.value }
            lines.forEach { l -> l.amount = fmt(round10(inc * SPEND_SHARE * (if (cur > 0) l.value / cur else 1.0 / lines.size))) }
        }
        suggested = true
    }

    if (summary == null) {
        Column(Modifier.fillMaxSize().padding(contentPadding).padding(16.dp)) {
            SubScreenHeader("Budget & income", onBack)
            EmptyState(Icons.Rounded.AutoAwesome, "Connect first", "Your budget loads from the server once you're online and connected.")
        }
        return
    }

    Column(
        Modifier.fillMaxSize().padding(contentPadding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SubScreenHeader("Budget & income", onBack)

        // ── Income + guided suggestion
        SurfaceCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Monthly income", style = MaterialTheme.typography.titleSmall)
                Text("Salary, allowance or any regular money you get each month.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = income, onValueChange = { income = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                    prefix = { Text("RM ") }, singleLine = true, placeholder = { Text("e.g. 1500") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { suggest() }, enabled = (incomeV ?: 0.0) > 0, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text("Suggest a budget from my income")
                }
                if (suggested) Text("Spends about 80% across your lines and keeps 20% as savings. Adjust anything below.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // ── Totals
        SurfaceCard {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Monthly budget", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(rm(total), style = Money.Large)
                }
                if (leftover != null) Column(horizontalAlignment = Alignment.End) {
                    Text(if (leftover >= 0) "Left to save" else "Over income", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(rm(kotlin.math.abs(leftover)), style = Money.Large,
                        color = if (leftover >= 0) sem.success else MaterialTheme.colorScheme.error)
                    if (incomeV != null && incomeV > 0 && leftover >= 0)
                        Text("${(leftover / incomeV * 100).roundToInt()}% of income", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // ── Lines
        SectionHeader("Budget lines")
        lines.forEach { l ->
            val cats = mapping.filter { it.value == l.id }.keys.sortedBy { k -> catalog().indexOfFirst { it.category == k }.let { if (it < 0) 1000 else it } }
            SurfaceCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(lineVisual(l.name), size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        OutlinedTextField(l.name, { l.name = it.take(40) }, singleLine = true, label = { Text("Name") },
                            shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            mapping.keys.filter { mapping[it] == l.id }.forEach { mapping[it] = null }
                            lines.remove(l)
                        }) { Icon(Icons.Rounded.DeleteOutline, "Delete line", tint = MaterialTheme.colorScheme.error) }
                    }
                    OutlinedTextField(l.amount, { l.amount = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                        singleLine = true, label = { Text("Per month") }, prefix = { Text("RM ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cats.forEach { c ->
                            val v = categoryVisual(c)
                            AssistChip(onClick = { editing = l }, label = { Text(c) },
                                leadingIcon = { Icon(v.icon, null, tint = v.color, modifier = Modifier.size(AssistChipDefaults.IconSize)) })
                        }
                        TextButton(onClick = { editing = l }) { Text(if (cats.isEmpty()) "Choose categories" else "Edit") }
                    }
                }
            }
        }
        OutlinedButton(onClick = { lines.add(LineDraft(nextId++, "New line", "0")) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(6.dp)); Text("Add a line")
        }

        // ── Not counted
        val unassigned = mapping.filter { it.value == null && it.key != Categories.INCOME }.keys.sorted()
        if (unassigned.isNotEmpty()) {
            SectionHeader("Tracked, not counted")
            Text("These are recorded but don't use up any budget (e.g. moving your own money, investments). Add one to a line with Edit.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                unassigned.forEach { c -> AssistChip(onClick = {}, label = { Text(c) }) }
            }
        }

        status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = !saving && lines.isNotEmpty() && lines.all { it.name.isNotBlank() },
            onClick = {
                val names = lines.map { it.name.trim() }
                if (names.map { it.lowercase() }.toSet().size != names.size) { status = "Two lines have the same name."; return@Button }
                saving = true; status = null
                scope.launch {
                    try {
                        Graph.api.saveBudget(
                            income = incomeV,
                            lines = lines.map { it.name.trim() to it.value },
                            categories = mapping.map { (c, id) -> Triple(c, lines.firstOrNull { it.id == id }?.name?.trim(), c in customs) },
                        )
                        AppModel.refresh(); AppModel.changed(); onBack()
                    } catch (e: Exception) { status = friendlyError(e) }
                    saving = false
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (saving) "Saving…" else "Save budget") }
        Spacer(Modifier.height(24.dp))
    }

    editing?.let { line ->
        var newCat by remember(line) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Categories in ${line.name}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    mapping.keys.filter { it != Categories.INCOME }
                        .sortedBy { k -> catalog().indexOfFirst { it.category == k }.let { if (it < 0) 1000 else it } }
                        .forEach { c ->
                            val here = mapping[c] == line.id
                            val elsewhere = lines.firstOrNull { it.id == mapping[c] && it.id != line.id }?.name
                            Row(Modifier.fillMaxWidth().clickable { mapping[c] = if (here) null else line.id },
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = here, onCheckedChange = { mapping[c] = if (it) line.id else null })
                                Column {
                                    Text(c, style = MaterialTheme.typography.bodyMedium)
                                    if (elsewhere != null) Text("now in $elsewhere — ticking moves it here", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text("New category", style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(newCat, { newCat = it.take(40) }, singleLine = true, placeholder = { Text("e.g. PTPTN, Anak") },
                            modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium)
                        TextButton(enabled = newCat.isNotBlank() && mapping.keys.none { it.equals(newCat.trim(), true) }, onClick = {
                            val c = newCat.trim(); customs.add(c); mapping[c] = line.id; newCat = ""
                        }) { Text("Add") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editing = null }) { Text("Done") } },
        )
    }
}
