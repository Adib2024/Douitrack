package my.douitrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import my.douitrack.Graph
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityScreen(
    contentPadding: PaddingValues, initialFilter: String?, onOpenTxn: (TxnRow) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    var month by remember { mutableStateOf(YearMonth.from(today())) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable(initialFilter) { mutableStateOf(initialFilter) }
    var payFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var allMonths by rememberSaveable { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<TxnRow>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf(MonthRepo.cached(month)) }
    var pulling by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val version by AppModel.version.collectAsState()
    val pending by Graph.db.txns().pendingFlow().collectAsState(initial = emptyList())
    val thisMonth = YearMonth.from(today())

    LaunchedEffect(month, reload, version) {
        // Saved copy first (instant), then the fresh one quietly replaces it.
        MonthRepo.cached(month)?.let { rows = it } ?: run { rows = null }
        loading = true
        try { rows = loadMonth(month); error = null } catch (e: Exception) { if (rows == null) error = friendlyError(e) }
        loading = false; pulling = false
    }

    // "Search all months": ask the server once typing pauses.
    val q = query.trim()
    LaunchedEffect(q, allMonths, version) {
        if (!allMonths || q.length < 2) { found = null; searching = false; return@LaunchedEffect }
        searching = true
        kotlinx.coroutines.delay(350)
        try {
            val a = org.json.JSONObject(Graph.api.searchTxns(q)).getJSONArray("txns")
            found = (0 until a.length()).map { txnFromJson(a.getJSONObject(it)) }; error = null
        } catch (e: Exception) { error = friendlyError(e) }
        searching = false
    }
    val searchAll = allMonths && q.length >= 2
    val all = if (searchAll) found.orEmpty() else buildList {
        if (month == thisMonth) addAll(pending.map { it.toRow() })
        addAll(rows.orEmpty().filter { r -> pending.none { it.id == r.id } })
    }
    val shown = all.filter { t ->
        (filter == null || t.category == filter) && (payFilter == null || t.source == payFilter) &&
            (query.isBlank() || listOfNotNull(t.merchant, t.note, t.category, t.source).any { it.contains(query.trim(), ignoreCase = true) })
    }
    val total = shown.filter { it.counted }.sumOf { it.amount }

    PullToRefreshBox(isRefreshing = pulling, onRefresh = { pulling = true; reload++ }, modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Activity", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month") }
                        Text(monthLabel(month), style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < thisMonth) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month")
                        }
                    }
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        placeholder = { Text("Search merchant, note, category") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = LocalSemantic.current.card, focusedContainerColor = LocalSemantic.current.card,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (q.isNotEmpty()) FilterChip(
                        selected = allMonths, onClick = { allMonths = !allMonths },
                        label = { Text(if (searching) "Searching all months…" else "Search all months") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(FilterChipDefaults.IconSize)) },
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            item {
                val order = catalog().map { it.category }
                val cats = all.map { it.category }.distinct().sortedBy { order.indexOf(it).let { i -> if (i < 0) 1000 else i } }
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("All") }) }
                    items(cats) { c ->
                        val v = categoryVisual(c)
                        FilterChip(
                            selected = filter == c, onClick = { filter = if (filter == c) null else c },
                            label = { Text(c) },
                            leadingIcon = { Icon(v.icon, null, tint = v.color, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                        )
                    }
                }
            }
            val payers = all.mapNotNull { it.source }.distinct().sorted()
            if (payers.size > 1 || payFilter != null) item {
                LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Text("Paid with", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp)) }
                    items((payers + listOfNotNull(payFilter)).distinct()) { p ->
                        FilterChip(selected = payFilter == p, onClick = { payFilter = if (payFilter == p) null else p }, label = { Text(p) })
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${shown.size} transaction${if (shown.size == 1) "" else "s"}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(rm(total), style = Money.Medium)
                }
            }
            error?.let { e -> item { Column(Modifier.padding(16.dp)) { Banner(Icons.Rounded.CloudOff, e, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant) } } }

            when {
                searchAll && found == null -> item { SurfaceCard(Modifier.padding(16.dp)) { SkeletonRows(4) } }
                rows == null && loading -> item { SurfaceCard(Modifier.padding(16.dp)) { SkeletonRows(6) } }
                shown.isEmpty() -> item {
                    EmptyState(
                        if (query.isNotBlank() || filter != null || payFilter != null) Icons.Rounded.SearchOff else Icons.Rounded.Search,
                        if (query.isNotBlank() || filter != null || payFilter != null) "No matches" else "Nothing in ${monthLabel(month)}",
                        if (query.isNotBlank() || filter != null || payFilter != null) "Try another search or clear the filter." else "Transactions will appear here as you spend.",
                    )
                }
                else -> shown.groupBy { it.date }.forEach { (date, dayRows) ->
                    item(key = "h-$date") {
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)) {
                            Text(dayLabel(date), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            Text(rm(dayRows.filter { it.counted }.sumOf { it.amount }), style = Money.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item(key = "d-$date") {
                        SurfaceCard(Modifier.padding(horizontal = 16.dp)) {
                            dayRows.forEachIndexed { i, t ->
                                TxnListItem(t, onClick = { if (!t.pending) onOpenTxn(t) })
                                if (i < dayRows.lastIndex) HorizontalDivider(Modifier.padding(start = 70.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
