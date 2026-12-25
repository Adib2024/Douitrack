@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package my.douitrack.ui

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.TextButton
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

    var filtersOpen by remember { mutableStateOf(false) }
    val sem = LocalSemantic.current
    PullToRefreshBox(isRefreshing = pulling, onRefresh = { pulling = true; reload++ }, modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 104.dp)) {
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text(tr("Activity", "Aktiviti"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 24.dp))
                    // Month switcher
                    Row(Modifier.padding(top = 8.dp, bottom = 16.dp).offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, tr("Previous month", "Bulan lepas")) }
                        Text(monthLabel(month), style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < thisMonth) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Next month", "Bulan depan"))
                        }
                    }
                    // Search + one Filter button (instead of two rows of chips)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            placeholder = { Text(tr("Search", "Cari")) },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, tr("Clear", "Padam")) } },
                            shape = MaterialTheme.shapes.extraLarge,
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = sem.card, focusedContainerColor = sem.card,
                                unfocusedBorderColor = sem.hairline,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(10.dp))
                        val active = (if (filter != null) 1 else 0) + (if (payFilter != null) 1 else 0)
                        androidx.compose.material3.BadgedBox(badge = { if (active > 0) androidx.compose.material3.Badge { Text("$active") } }) {
                            androidx.compose.material3.IconButton(onClick = { filtersOpen = true },
                                modifier = Modifier.size(56.dp).background(sem.card, CircleShape).border(1.dp, sem.hairline, CircleShape)) {
                                Icon(Icons.Rounded.Tune, tr("Filter", "Tapis"))
                            }
                        }
                    }
                    if (q.isNotEmpty()) FilterChip(
                        selected = allMonths, onClick = { allMonths = !allMonths },
                        label = { Text(if (searching) tr("Searching…", "Mencari…") else tr("Search all months", "Cari semua bulan")) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(FilterChipDefaults.IconSize)) },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    // Active filters as removable chips
                    if (filter != null || payFilter != null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOfNotNull(filter?.let { it to { filter = null } }, payFilter?.let { it to { payFilter = null } }).forEach { (label, clear) ->
                            androidx.compose.material3.InputChip(selected = true, onClick = clear, label = { Text(label) },
                                trailingIcon = { Icon(Icons.Rounded.Close, tr("Remove", "Buang"), Modifier.size(16.dp)) })
                        }
                    }
                }
            }
            // Month summary: total, then a colour bar of where it went. Tap a colour to filter.
            item {
                val byCat = shown.filter { it.counted && it.amount > 0 }.groupBy { it.category }
                    .map { (c, r) -> c to r.sumOf { it.amount } }.sortedByDescending { it.second }
                SurfaceCard(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Column(Modifier.weight(1f)) {
                                Text(tr("Spent", "Dibelanja"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(rm(total), style = Money.Large)
                            }
                            Text(countOf(shown.size, "payment", "bayaran"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val sum = byCat.sumOf { it.second }
                        if (sum > 0 && filter == null) {
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                byCat.forEach { (c, a) ->
                                    Box(Modifier.weight((a / sum).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(categoryVisual(c).color))
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                byCat.take(5).forEach { (c, a) ->
                                    Row(verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clip(CircleShape).clickable { filter = c }.padding(vertical = 2.dp, horizontal = 2.dp)) {
                                        Box(Modifier.size(8.dp).background(categoryVisual(c).color, CircleShape))
                                        Spacer(Modifier.width(5.dp))
                                        Text("$c ${(a / sum * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            error?.let { e -> item { Column(Modifier.padding(16.dp)) { Banner(Icons.Rounded.CloudOff, e, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant) } } }

            when {
                searchAll && found == null -> item { SurfaceCard(Modifier.padding(16.dp)) { SkeletonRows(4) } }
                rows == null && loading -> item { SurfaceCard(Modifier.padding(16.dp)) { SkeletonRows(6) } }
                shown.isEmpty() -> item {
                    val filtered = query.isNotBlank() || filter != null || payFilter != null
                    EmptyState(
                        if (filtered) Icons.Rounded.SearchOff else Icons.Rounded.Search,
                        if (filtered) tr("Nothing found", "Tiada hasil") else tr("No payments in ${monthLabel(month)}", "Tiada bayaran pada ${monthLabel(month)}"),
                        if (filtered) tr("Try another word or remove a filter.", "Cuba perkataan lain atau buang penapis.")
                        else tr("They show up here when you pay.", "Akan muncul di sini bila anda bayar."),
                    )
                }
                else -> shown.groupBy { it.date }.forEach { (date, dayRows) ->
                    item(key = "h-$date") {
                        Row(Modifier.animateItem().fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp)) {
                            Text(dayLabel(date), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(rm(dayRows.filter { it.counted }.sumOf { it.amount }), style = Money.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item(key = "d-$date") {
                        SurfaceCard(Modifier.animateItem().padding(horizontal = 16.dp)) {
                            dayRows.forEachIndexed { i, t ->
                                TxnListItem(t, onClick = { if (!t.pending) onOpenTxn(t) })
                                if (i < dayRows.lastIndex) HorizontalDivider(Modifier.padding(start = 70.dp), color = sem.hairline)
                            }
                        }
                    }
                }
            }
        }
    }

    if (filtersOpen) {
        val order = catalog().map { it.category }
        val cats = all.map { it.category }.distinct().sortedBy { order.indexOf(it).let { i -> if (i < 0) 1000 else i } }
        val payers = (all.mapNotNull { it.source } + listOfNotNull(payFilter)).distinct().sorted()
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { filtersOpen = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Filter", "Tapis"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (filter != null || payFilter != null) TextButton(onClick = { filter = null; payFilter = null }) { Text(tr("Clear all", "Padam semua")) }
                }
                Text(tr("CATEGORY", "KATEGORI"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cats.forEach { c ->
                        val v = categoryVisual(c)
                        FilterChip(selected = filter == c, onClick = { filter = if (filter == c) null else c }, label = { Text(c) },
                            leadingIcon = { Icon(v.icon, null, tint = v.color, modifier = Modifier.size(FilterChipDefaults.IconSize)) })
                    }
                }
                if (payers.isNotEmpty()) {
                    Text(tr("PAID WITH", "DIBAYAR DENGAN"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        payers.forEach { p -> FilterChip(selected = payFilter == p, onClick = { payFilter = if (payFilter == p) null else p }, label = { Text(p) }) }
                    }
                }
                androidx.compose.material3.Button(onClick = { filtersOpen = false }, modifier = Modifier.fillMaxWidth().padding(top = 24.dp).height(52.dp)) {
                    Text(tr("Show ${countOf(shown.size, "payment", "bayaran")}", "Tunjuk ${countOf(shown.size, "payment", "bayaran")}"))
                }
            }
        }
    }
}
