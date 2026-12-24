package my.douitrack.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.ui.theme.Brand
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// ── Model ──────────────────────────────────────────────────────────────────
data class Goal(val id: String, val name: String, val target: Double, val saved: Double, val autoSaved: Double,
                val targetDate: String?, val icon: String?, val autoTabung: Boolean) {
    val total get() = saved + autoSaved
    val fraction get() = if (target > 0) total / target else 0.0
    /** Monthly amount still needed to hit the date, or null without a date / when reached. */
    val perMonth: Double? get() {
        val d = targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val left = target - total
        if (left <= 0) return null
        val months = ChronoUnit.MONTHS.between(today().withDayOfMonth(1), d.withDayOfMonth(1)).coerceAtLeast(1)
        return left / months
    }
}
data class Item(val id: String, val name: String, val price: Double, val boughtOn: String, val icon: String?) {
    val days get() = (ChronoUnit.DAYS.between(LocalDate.parse(boughtOn), today()) + 1).coerceAtLeast(1)
    val perDay get() = price / days
    val perDayInAYear get() = price / (days + 365)
}

private fun JSONObject.s(k: String) = optString(k).takeIf { has(k) && !isNull(k) && it.isNotEmpty() }

suspend fun loadPlan(): Pair<List<Goal>, List<Item>> {
    val j = JSONObject(Graph.api.plan())
    Graph.prefs.cachedPlan = j.toString()
    return parsePlan(j)
}
fun parsePlan(j: JSONObject): Pair<List<Goal>, List<Item>> {
    val g = j.getJSONArray("goals"); val i = j.getJSONArray("items")
    return (0 until g.length()).map { g.getJSONObject(it) }.map {
        Goal(it.getString("id"), it.getString("name"), it.getDouble("target"), it.getDouble("saved"), it.optDouble("auto_saved", 0.0),
            it.s("target_date"), it.s("icon"), it.optBoolean("auto_tabung", false))
    } to (0 until i.length()).map { i.getJSONObject(it) }.map {
        Item(it.getString("id"), it.getString("name"), it.getDouble("price"), it.getString("bought_on"), it.s("icon"))
    }
}

/** Icon choices for goals and items (key stored on the server). */
val PLAN_ICONS: List<Triple<String, ImageVector, Color>> = listOf(
    Triple("savings", Icons.Rounded.Savings, Color(0xFF059669)),
    Triple("shield", Icons.Rounded.Shield, Color(0xFF0F766E)),
    Triple("flight", Icons.Rounded.Flight, Color(0xFF0284C7)),
    Triple("phone", Icons.Rounded.PhoneAndroid, Color(0xFF9333EA)),
    Triple("laptop", Icons.Rounded.Laptop, Color(0xFF2563EB)),
    Triple("car", Icons.Rounded.DirectionsCar, Color(0xFF475569)),
    Triple("moto", Icons.Rounded.TwoWheeler, Color(0xFFDC2626)),
    Triple("home", Icons.Rounded.Home, Color(0xFF8B5CF6)),
    Triple("school", Icons.Rounded.School, Color(0xFFD97706)),
    Triple("gift", Icons.Rounded.CardGiftcard, Color(0xFFDB2777)),
    Triple("sport", Icons.Rounded.DirectionsRun, Color(0xFFEA580C)),
    Triple("watch", Icons.Rounded.Watch, Color(0xFF0891B2)),
    Triple("box", Icons.Rounded.Inventory2, Color(0xFF64748B)),
)
fun planVisual(key: String?, fallback: String) = (PLAN_ICONS.firstOrNull { it.first == key } ?: PLAN_ICONS.first { it.first == fallback })
    .let { Visual(it.second, it.third) }

private val niceDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

// ── Screen ─────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(contentPadding: PaddingValues, itemDraft: TxnRow?, onDraftUsed: () -> Unit, openSection: Int? = null, onSectionUsed: () -> Unit = {}) {
    var section by rememberSaveable { mutableIntStateOf(0) } // 0 goals, 1 items, 3 split (2 = accounts, now its own tab)
    val showItems = section == 1
    var accounts by remember { mutableStateOf<AccountsData?>(null) }
    var splits by remember { mutableStateOf<Pair<List<Split>, Double>?>(null) }
    var editAccount by remember { mutableStateOf<Account?>(null) }
    var newAccount by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf(Graph.prefs.cachedPlan?.let { runCatching { parsePlan(JSONObject(it)) }.getOrNull() }) }
    var err by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var pulling by remember { mutableStateOf(false) }
    var editGoal by remember { mutableStateOf<Goal?>(null) }
    var newGoal by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf<Goal?>(null) }
    var editItem by remember { mutableStateOf<Item?>(null) }
    var newItem by remember { mutableStateOf<TxnRow?>(null) }
    var newItemBlank by remember { mutableStateOf(false) }
    val version by AppModel.version.collectAsState()

    LaunchedEffect(reload, version, section) {
        try {
            when (section) {
                2 -> accounts = loadAccounts()
                3 -> splits = loadSplits()
                else -> data = loadPlan()
            }
            err = null
        } catch (e: Exception) { err = friendlyError(e) }
        pulling = false
    }
    LaunchedEffect(openSection) { if (openSection != null) { section = openSection; onSectionUsed() } }
    LaunchedEffect(itemDraft) { if (itemDraft != null) { section = 1; newItem = itemDraft; onDraftUsed() } }

    Box(Modifier.fillMaxSize().padding(contentPadding)) {
        PullToRefreshBox(isRefreshing = pulling, onRefresh = { pulling = true; reload++ }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Column(Modifier.padding(top = 20.dp)) {
                        Text(tr("Plan", "Rancang"), style = MaterialTheme.typography.headlineMedium)
                        Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "Goals", 1 to "Items", 3 to "Split").forEach { (i, l) ->
                                FilterChip(selected = section == i, onClick = { section = i }, label = { Text(l) })
                            }
                        }
                    }
                }
                err?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
                if (section == 2) {
                    val a = accounts
                    if (a == null) item { if (err == null) SurfaceCard { SkeletonRows(3) } }
                    else if (a.accounts.isEmpty()) item {
                        EmptyState(Icons.Rounded.AccountBalance, tr("All your money in one place", "Semua duit anda di satu tempat"),
                            "Add your bank, e-wallets and cards with today's balance. Douitrack keeps them up to date from your payments and shows your net worth.",
                            action = tr("Add account", "Tambah akaun"), onAction = { newAccount = true })
                    } else item { AccountsSection(a, onEdit = { editAccount = it }) }
                    return@LazyColumn
                }
                if (section == 3) {
                    val sp = splits
                    if (sp == null) item { if (err == null) SurfaceCard { SkeletonRows(3) } }
                    else if (sp.first.isEmpty()) item {
                        EmptyState(Icons.Rounded.Groups, "Shared a bill?",
                            "Open any payment in Activity and tap “Split bill”. Only your share counts toward your budget, and Douitrack ticks people off when they pay you back.",
                            action = null, onAction = null)
                    } else item { SplitsSection(sp.first, sp.second, onChanged = { reload++ }) }
                    return@LazyColumn
                }
                val d = data
                if (d == null) { item { if (err == null) SurfaceCard { SkeletonRows(3) } }; return@LazyColumn }
                if (!showItems) {
                    val goals = d.first
                    if (goals.isEmpty()) item {
                        EmptyState(Icons.Rounded.Flag, tr("Save toward something real", "Simpan untuk sesuatu"),
                            tr("A goal shows how far you are and how much to put aside each month. MAE Tabung top-ups can count automatically.", "Matlamat tunjuk sejauh mana anda dan berapa perlu simpan setiap bulan. Tambahan MAE Tabung boleh dikira automatik."),
                            action = tr("New goal", "Matlamat baru"), onAction = { newGoal = true })
                    } else {
                        item { GoalsHero(goals) }
                        items(goals, key = { it.id }) { g -> GoalCard(g, onClick = { editGoal = g }, onAdd = { addTo = g }) }
                    }
                } else {
                    val itemsList = d.second
                    if (itemsList.isEmpty()) item {
                        EmptyState(Icons.Rounded.Inventory2, "What do your things really cost?",
                            "Add something you bought — a phone, a laptop, shoes — and watch its cost per day shrink the longer you use it.",
                            action = tr("New item", "Barang baru"), onAction = { newItemBlank = true })
                    } else {
                        item { ItemsHero(itemsList) }
                        item {
                            SurfaceCard {
                                itemsList.forEachIndexed { i, it ->
                                    ItemRow(it) { editItem = it }
                                    if (i < itemsList.lastIndex) HorizontalDivider(Modifier.padding(start = 70.dp), color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                        item {
                            Text("Tip: any payment in Activity can become an item — tap it, then “Track as item”.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (section != 3) ExtendedFloatingActionButton(
            onClick = { when (section) { 1 -> newItemBlank = true; 2 -> newAccount = true; else -> newGoal = true } },
            icon = { Icon(Icons.Rounded.Add, null) }, text = { Text(when (section) { 1 -> tr("New item", "Barang baru"); 2 -> tr("Add account", "Tambah akaun"); else -> tr("New goal", "Matlamat baru") }) },
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    val done: () -> Unit = { reload++ }
    if (newGoal || editGoal != null) GoalSheet(editGoal, onDismiss = { newGoal = false; editGoal = null }, onSaved = done)
    if (newAccount || editAccount != null) AccountSheet(editAccount, onDismiss = { newAccount = false; editAccount = null }, onSaved = done)
    addTo?.let { g -> AddMoneyDialog(g, onDismiss = { addTo = null }, onSaved = done) }
    if (newItemBlank || newItem != null || editItem != null)
        ItemSheet(editItem, newItem, onDismiss = { newItemBlank = false; newItem = null; editItem = null }, onSaved = done)
}

@Composable
private fun GoalsHero(goals: List<Goal>) {
    val saved = goals.sumOf { it.total }; val target = goals.sumOf { it.target }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brand.HeroGradient)
        .background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color(0xFF38BDF8).copy(alpha = 0.25f), Color.Transparent),
            center = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, 0f), radius = 700f)).padding(22.dp)) {
        Text(tr("Saved toward goals", "Disimpan untuk matlamat"), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
        Text(rmShort(saved), style = Money.Hero.copy(fontSize = Money.Hero.fontSize * 0.8f), color = Color.White)
        Text(tr("of ${rmShort(target)}", "daripada ${rmShort(target)}") + " · ${(saved / target * 100).toInt()}%", color = Color.White.copy(alpha = 0.85f), style = Money.Small)
        Spacer(Modifier.height(12.dp))
        BudgetBar(saved / target, onBrand = true)
    }
}

@Composable
private fun GoalCard(g: Goal, onClick: () -> Unit, onAdd: () -> Unit) {
    val v = planVisual(g.icon, "savings")
    val reached = g.total >= g.target
    SurfaceCard(onClick = onClick) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlyphTile(v.icon, v.color, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.name, style = MaterialTheme.typography.titleMedium)
                    val sub = when {
                        g.autoTabung -> tr("Auto · MAE Tabung top-ups count", "Auto · tambahan MAE Tabung dikira")
                        g.targetDate != null -> tr("By", "Sebelum") + " ${LocalDate.parse(g.targetDate).format(monthYear)}"
                        else -> tr("No date", "Tiada tarikh")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (g.autoTabung) { Icon(Icons.Rounded.Autorenew, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(4.dp)) }
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = if (g.autoTabung) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(if (reached) tr("Done!", "Siap!") else "${(g.fraction * 100).toInt()}%", style = Money.Medium,
                    color = if (reached) LocalSemantic.current.success else MaterialTheme.colorScheme.onSurface)
            }
            BudgetBar(g.fraction, progress = true, tint = v.color)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rm(g.total), style = Money.Small, modifier = Modifier.weight(1f))
                Text(rm(g.target), style = Money.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!reached) Row(verticalAlignment = Alignment.CenterVertically) {
                g.perMonth?.let { pm ->
                    Text(tr("${rm(pm)} / month", "${rm(pm)} / bulan"), style = MaterialTheme.typography.labelLarge, color = v.color,
                        modifier = Modifier.clip(CircleShape).background(v.color.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 6.dp))
                }
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.FilledTonalButton(onClick = onAdd) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(tr("Add money", "Tambah duit"))
                }
            }
        }
    }
}

@Composable
private fun ItemsHero(items: List<Item>) {
    SurfaceCard {
        Column(Modifier.padding(18.dp)) {
            Text(tr("What your things cost you now", "Kos barang anda sekarang"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(rm(items.sumOf { it.perDay }), style = Money.Large.copy(fontSize = Money.Hero.fontSize * 0.75f))
                Text("  a day", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
            }
            Text("${items.size} item${if (items.size == 1) "" else "s"} · ${rmShort(items.sumOf { it.price })} paid in total",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ItemRow(it: Item, onClick: () -> Unit) {
    val v = planVisual(it.icon, "box")
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(v.color.copy(alpha = 0.14f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(v.icon, null, tint = v.color, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(it.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text("${rm(it.price)} · ${owned(it.days)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(rm(it.perDay), style = Money.Medium)
                Text("per day", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text("Keep it 1 more year → ${rm(it.perDayInAYear)} a day", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 54.dp, top = 4.dp))
    }
}

private fun owned(days: Long) = when {
    days < 31 -> "$days day${if (days == 1L) "" else "s"}"
    days < 365 -> "${days / 30} month${if (days / 30 == 1L) "" else "s"}"
    else -> "${days / 365} yr ${(days % 365) / 30} mo"
}

// ── Sheets & dialogs ───────────────────────────────────────────────────────
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IconPicker(selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PLAN_ICONS.forEach { (key, icon, color) ->
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.14f))
                    .let { if (key == selected) it.border(2.dp, color, RoundedCornerShape(14.dp)) else it }
                    .clickable { onPick(key) },
                contentAlignment = Alignment.Center,
            ) { Icon(icon, key, tint = color, modifier = Modifier.size(22.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(label: String, value: LocalDate?, onChange: (LocalDate?) -> Unit, allowNone: Boolean) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.weight(1f)) { Text(value?.let { "$label: ${it.format(niceDate)}" } ?: "$label: none") }
        if (allowNone && value != null) TextButton(onClick = { onChange(null) }) { Text(tr("Clear", "Padam")) }
    }
    if (open) {
        val st = rememberDatePickerState(initialSelectedDateMillis = (value ?: today()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = {
                st.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; open = false
            }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { open = false }) { Text(tr("Cancel", "Batal")) } },
        ) { DatePicker(st) }
    }
}

private fun money(s: String) = s.replace(",", "").toDoubleOrNull()
private fun fmt(v: Double) = if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(Locale.US, "%.2f", v)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalSheet(g: Goal?, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(g?.name ?: "") }
    var target by remember { mutableStateOf(g?.target?.let(::fmt) ?: "") }
    var saved by remember { mutableStateOf(g?.saved?.let(::fmt) ?: "") }
    var date by remember { mutableStateOf(g?.targetDate?.let { LocalDate.parse(it) }) }
    var icon by remember { mutableStateOf(g?.icon ?: "savings") }
    var auto by remember { mutableStateOf(g?.autoTabung ?: false) }
    var err by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun close() = scope.launch { state.hide(); onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (g == null) tr("New goal", "Matlamat baru") else tr("Edit goal", "Ubah matlamat"), style = MaterialTheme.typography.titleLarge)
            IconPicker(icon) { icon = it }
            OutlinedTextField(name, { name = it.take(60) }, label = { Text(tr("Goal", "Matlamat")) }, placeholder = { Text("e.g. Japan trip") }, singleLine = true,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(target, { target = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text(tr("Target", "Sasaran")) }, prefix = { Text("RM ") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f))
                OutlinedTextField(saved, { saved = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text(tr("Already saved", "Sudah disimpan")) }, prefix = { Text("RM ") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f))
            }
            DateField(tr("Target date", "Tarikh sasaran"), date, { date = it }, allowNone = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Count MAE Tabung top-ups", "Kira tambahan MAE Tabung"), style = MaterialTheme.typography.bodyLarge)
                    Text("Spare-change boosts and Tabung top-ups add to this goal automatically", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = auto, onCheckedChange = { auto = it })
            }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (g != null) OutlinedButton(onClick = {
                    if (!confirmDelete) { confirmDelete = true; return@OutlinedButton }
                    scope.launch {
                        try { Graph.api.planOp(JSONObject().put("kind", "goal").put("op", "delete").put("id", g.id)); onSaved(); close() } catch (e: Exception) { err = friendlyError(e) }
                    }
                }, modifier = Modifier.height(50.dp)) { Text(if (confirmDelete) tr("Confirm delete", "Sahkan padam") else tr("Delete", "Padam"), color = MaterialTheme.colorScheme.error) }
                Button(
                    enabled = name.isNotBlank() && (money(target) ?: 0.0) > 0,
                    onClick = {
                        scope.launch {
                            try {
                                Graph.api.planOp(JSONObject().put("kind", "goal").put("op", "save").put("data", JSONObject().apply {
                                    g?.let { put("id", it.id) }
                                    put("name", name.trim()); put("target", money(target)); put("saved", money(saved) ?: 0.0)
                                    put("icon", icon); put("auto_tabung", auto); put("target_date", date?.toString() ?: JSONObject.NULL)
                                }))
                                onSaved(); close()
                            } catch (e: Exception) { err = friendlyError(e) }
                        }
                    },
                    modifier = Modifier.weight(1f).height(50.dp),
                ) { Text(tr("Save goal", "Simpan matlamat")) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AddMoneyDialog(g: Goal, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var amount by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to ${g.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, prefix = { Text("RM ") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = MaterialTheme.shapes.medium)
                Text("${rm(g.total)} of ${rm(g.target)} saved so far", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(enabled = (money(amount) ?: 0.0) > 0, onClick = {
            scope.launch {
                try { Graph.api.planOp(JSONObject().put("kind", "goal").put("op", "add").put("id", g.id).put("amount", money(amount))); onSaved(); onDismiss() }
                catch (e: Exception) { err = friendlyError(e) }
            }
        }) { Text(tr("Add", "Tambah")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Batal")) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemSheet(item: Item?, from: TxnRow?, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(item?.name ?: from?.title ?: "") }
    var price by remember { mutableStateOf(item?.price?.let(::fmt) ?: from?.let { fmt(it.planTotal ?: it.amount) } ?: "") }
    var date by remember { mutableStateOf(item?.boughtOn?.let { LocalDate.parse(it) } ?: from?.let { LocalDate.parse(it.date) } ?: today()) }
    var icon by remember { mutableStateOf(item?.icon ?: "box") }
    var err by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun close() = scope.launch { state.hide(); onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (item == null) tr("New item", "Barang baru") else tr("Edit item", "Ubah barang"), style = MaterialTheme.typography.titleLarge)
            IconPicker(icon) { icon = it }
            OutlinedTextField(name, { name = it.take(60) }, label = { Text(tr("Item", "Barang")) }, placeholder = { Text("e.g. Phone") }, singleLine = true,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(price, { price = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text(tr("Price", "Harga")) }, prefix = { Text("RM ") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            DateField(tr("Bought", "Dibeli"), date, { if (it != null) date = it }, allowNone = false)
            money(price)?.takeIf { it > 0 }?.let { p ->
                val days = (ChronoUnit.DAYS.between(date, today()) + 1).coerceAtLeast(1)
                Text("Costs you ${rm(p / days)} a day so far · ${rm(p / (days + 365))} a day after one more year",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (item != null) OutlinedButton(onClick = {
                    if (!confirmDelete) { confirmDelete = true; return@OutlinedButton }
                    scope.launch {
                        try { Graph.api.planOp(JSONObject().put("kind", "item").put("op", "delete").put("id", item.id)); onSaved(); close() } catch (e: Exception) { err = friendlyError(e) }
                    }
                }, modifier = Modifier.height(50.dp)) { Text(if (confirmDelete) tr("Confirm delete", "Sahkan padam") else tr("Delete", "Padam"), color = MaterialTheme.colorScheme.error) }
                Button(
                    enabled = name.isNotBlank() && money(price) != null && !date.isAfter(today()),
                    onClick = {
                        scope.launch {
                            try {
                                Graph.api.planOp(JSONObject().put("kind", "item").put("op", "save").put("data", JSONObject().apply {
                                    item?.let { put("id", it.id) }
                                    put("name", name.trim()); put("price", money(price)); put("bought_on", date.toString()); put("icon", icon)
                                }))
                                onSaved(); close()
                            } catch (e: Exception) { err = friendlyError(e) }
                        }
                    },
                    modifier = Modifier.weight(1f).height(50.dp),
                ) { Text(tr("Save item", "Simpan barang")) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

