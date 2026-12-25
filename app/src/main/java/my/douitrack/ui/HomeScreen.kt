package my.douitrack.ui

import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.parser.Categories
import my.douitrack.ui.theme.Brand
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import java.time.LocalTime
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    contentPadding: PaddingValues, onOpenTxn: (TxnRow) -> Unit, onSeeAll: (String?) -> Unit,
    onOpenInsights: () -> Unit = {}, onOpenBudget: () -> Unit = {},
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    onOpenSettings: () -> Unit = {},
    onOpenReview: () -> Unit = {},
    onOpenGoals: () -> Unit = {},
    onAdd: () -> Unit = {},
    onOpenReport: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val checks = rememberCheckCount()
    val scope = rememberCoroutineScope()
    val summary by AppModel.summary.collectAsState()
    val loading by AppModel.loading.collectAsState()
    val error by AppModel.error.collectAsState()
    val version by AppModel.version.collectAsState()
    val pending by Graph.db.txns().pendingFlow().collectAsState(initial = emptyList())

    LaunchedEffect(version, pending.size) { AppModel.refresh() }
    // Goals: show the cached copy at once, then refresh quietly.
    var goals by remember { mutableStateOf<List<Goal>>(Graph.prefs.cachedPlan?.let { runCatching { parsePlan(org.json.JSONObject(it)).first }.getOrNull() } ?: emptyList()) }
    LaunchedEffect(version) { runCatching { loadPlan().first }.onSuccess { goals = it } }

    var pulling by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = pulling,
        onRefresh = { scope.launch { pulling = true; AppModel.refresh(); pulling = false } },
        modifier = Modifier.fillMaxSize().padding(contentPadding),
    ) {
        HomeContent(
            summary = summary, pending = pending.map { it.toRow() }, loading = loading, error = error,
            access = hasNotificationAccess(ctx), onEnableAccess = { openNotificationAccess(ctx) },
            onOpenTxn = onOpenTxn, onSeeAll = onSeeAll, onOpenInsights = onOpenInsights, listState = listState, onOpenSettings = onOpenSettings,
            checkCount = checks, onOpenReview = onOpenReview, goals = goals, onOpenGoals = onOpenGoals,
            onAdd = onAdd, onOpenReport = onOpenReport, onOpenBudget = onOpenBudget,
            staleSince = rememberOnResume {
                val last = Graph.prefs.lastSourceNotif
                if (last > 0 && System.currentTimeMillis() - last > java.util.concurrent.TimeUnit.HOURS.toMillis(my.douitrack.work.TrackingWatchWorker.STALE_HOURS))
                    my.douitrack.work.TrackingWatchWorker.staleSince(last) else null
            },
            onFixTracking = { openAppDetails(ctx) },
            updateBanner = {
                Column {
                    UpdateBanner(auto = true, modifier = Modifier.padding(bottom = 12.dp))
                    TrackAppSuggestion(Modifier.padding(bottom = 12.dp))
                    SetupBudgetCard(summary, onOpenBudget, Modifier.padding(bottom = 12.dp))
                }
            },
        )
    }
}

/** Stateless dashboard — everything comes in as parameters (also used by screenshot tests). */
@Composable
fun HomeContent(
    summary: Summary?, pending: List<TxnRow>, loading: Boolean, error: String?, access: Boolean,
    onEnableAccess: () -> Unit, onOpenTxn: (TxnRow) -> Unit, onSeeAll: (String?) -> Unit,
    updateBanner: @Composable () -> Unit = {},
    onOpenInsights: () -> Unit = {},
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    onOpenSettings: () -> Unit = {},
    checkCount: Int = 0,
    onOpenReview: () -> Unit = {},
    staleSince: String? = null,
    onFixTracking: () -> Unit = {},
    goals: List<Goal> = emptyList(),
    onOpenGoals: () -> Unit = {},
    onAdd: () -> Unit = {},
    onOpenReport: () -> Unit = {},
    onOpenBudget: () -> Unit = {},
) {
    val sem = LocalSemantic.current
    var allBudgets by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 104.dp)) {
        item { Greeting(onOpenSettings) }
        item { updateBanner() }

        // At most ONE alert at a time — the most important one.
        item {
            val alert: (@Composable () -> Unit)? = when {
                !access -> { { Banner(Icons.Rounded.NotificationsOff, tr("Tracking is off", "Penjejakan dimatikan"),
                    MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer, tr("Turn on", "Hidupkan"), onEnableAccess) } }
                staleSince != null -> { { Banner(Icons.Rounded.WarningAmber,
                    tr("Nothing tracked since $staleSince. Check battery settings and add anything you paid.",
                        "Tiada yang dijejak sejak $staleSince. Semak tetapan bateri dan tambah bayaran yang tertinggal."),
                    MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer, tr("Fix", "Betulkan"), onFixTracking) } }
                checkCount > 0 -> { { Banner(Icons.Rounded.WarningAmber,
                    tr(if (checkCount > 1) "$checkCount payments need a look" else "1 payment needs a look",
                        "$checkCount bayaran perlu disemak"),
                    sem.warning, sem.warningContainer, tr("Check", "Semak")) { onOpenReview() } } }
                error != null -> { { Banner(Icons.Rounded.CloudOff, error, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant) } }
                pending.isNotEmpty() -> { { Banner(Icons.Rounded.CloudUpload, tr("Saving ${pending.size}…", "Menyimpan ${pending.size}…"),
                    MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer) } }
                else -> null
            }
            if (alert != null) Box(Modifier.padding(bottom = 16.dp)) { alert() }
        }

        val s = summary
        if (s == null) {
            item { if (loading) HeroSkeleton() else EmptyState(Icons.Rounded.ReceiptLong, tr("Nothing here yet", "Belum ada apa-apa"),
                tr("Pull down to refresh.", "Tarik ke bawah untuk muat semula.")) }
            return@LazyColumn
        }

        item { Hero(s, onOpenInsights) }
        item { QuickActions(onAdd, onOpenReport, onOpenGoals, onOpenBudget) }

        // Budgets: colourful rings, the ones that need attention first. Swipe for the rest.
        val sorted = s.lines.sortedByDescending { it.fraction }
        if (sorted.isNotEmpty()) {
            item { SectionHeader(tr("Budgets", "Bajet"), action = tr("Edit", "Ubah"), onAction = onOpenBudget) }
            item {
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(end = 4.dp),
                ) { items(sorted.size) { k -> BudgetRing(sorted[k], onClick = onOpenInsights) } }
            }
        }

        if (goals.isNotEmpty()) {
            item { SectionHeader(tr("Saving for", "Simpan untuk"), action = tr("Open", "Buka"), onAction = onOpenGoals) }
            item {
                SurfaceCard(onClick = onOpenGoals) {
                    goals.take(3).forEachIndexed { i, g ->
                        HomeGoalRow(g)
                        if (i < minOf(goals.size, 3) - 1) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = sem.hairline)
                    }
                }
            }
        }

        item { SectionHeader(tr("Recent", "Terkini"), action = tr("See all", "Lihat semua"), onAction = { onSeeAll(null) }) }
        item {
            SurfaceCard {
                val rows = pending + s.recent.filter { r -> pending.none { it.id == r.id } }
                if (rows.isEmpty()) {
                    EmptyState(Icons.Rounded.ReceiptLong, tr("No payments yet", "Belum ada bayaran"),
                        tr("They show up here when you pay.", "Akan muncul di sini bila anda bayar."))
                } else rows.take(4).forEachIndexed { i, t ->
                    TxnListItem(t, onClick = { if (!t.pending) onOpenTxn(t) }, showDate = true)
                    if (i < minOf(rows.size, 4) - 1) HorizontalDivider(Modifier.padding(start = 70.dp), color = sem.hairline)
                }
            }
        }
    }
}

@Composable
private fun Greeting(onOpenSettings: () -> Unit) {
    val h = LocalTime.now(my.douitrack.parser.NotificationParser.MY_ZONE).hour
    val hello = when (h) {
        in 5..11 -> tr("Good morning", "Selamat pagi"); in 12..18 -> tr("Good afternoon", "Selamat petang"); else -> tr("Good evening", "Selamat malam")
    }
    val name = Graph.prefs.ownNames.firstOrNull()?.split(" ")?.let { w -> w.getOrNull(1) ?: w.first() }
        ?.lowercase()?.replaceFirstChar { it.uppercase() }
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(monthLabel(YearMonth.from(today())), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (name != null) "$hello, $name" else hello, style = MaterialTheme.typography.headlineSmall)
        }
        androidx.compose.material3.IconButton(onClick = onOpenSettings,
            modifier = Modifier.size(44.dp).border(1.dp, LocalSemantic.current.hairline, CircleShape)) {
            Icon(Icons.Rounded.Settings, tr("Settings", "Tetapan"))
        }
    }
}

@Composable
private fun Hero(s: Summary, onOpenInsights: () -> Unit) {
    val t = today()
    val daysInMonth = t.lengthOfMonth()
    val daysLeft = daysInMonth - t.dayOfMonth + 1
    val pace = t.dayOfMonth.toFloat() / daysInMonth
    val spentFrac = if (s.totalBudget > 0) s.totalSpent / s.totalBudget else 0.0
    val over = s.left < 0
    val (status, dot) = when {
        over -> tr("Over budget", "Lebih bajet") to Color(0xFFF87171)
        spentFrac > pace + 0.08 -> tr("Spending fast", "Belanja laju") to Color(0xFFFBBF24)
        else -> tr("On track", "Terkawal") to Color(0xFF5EEAD4)
    }
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Brand.HeroGradient)
            // Soft glow in the status colour, top-right: tells you how it's going before you read anything.
            .background(androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(dot.copy(alpha = 0.28f), Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, 0f), radius = 700f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
    ) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (over) tr("Over budget by", "Terlebih bajet") else tr("Left to spend", "Baki boleh belanja"),
                    color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(CircleShape).background(dot.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                    Box(Modifier.size(7.dp).background(dot, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(status, color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.height(6.dp))
            // Counts up when Home opens, then glides to new values.
            val target = kotlin.math.abs(s.left).toFloat()
            val shown = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(target) { shown.animateTo(target, androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
            Text(rm(shown.value.toDouble()), style = Money.Hero, color = Color.White)
            Text(
                if (over) tr("${rm(s.totalSpent)} of ${rmShort(s.totalBudget)}", "${rm(s.totalSpent)} daripada ${rmShort(s.totalBudget)}")
                else tr("${rm(s.left / daysLeft)} a day · $daysLeft days left", "${rm(s.left / daysLeft)} sehari · $daysLeft hari lagi"),
                color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(18.dp))
            BudgetBar(spentFrac, height = 6.dp, pace = pace, onBrand = true)
            Spacer(Modifier.height(16.dp))
        }
        // Today / this week strip along the bottom of the card.
        Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onOpenInsights).padding(horizontal = 24.dp, vertical = 12.dp)) {
            HeroFigure(tr("Today", "Hari ini"), rm(s.today), Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(34.dp).background(Color.White.copy(alpha = 0.12f)))
            HeroFigure(tr("This week", "Minggu ini"), rm(s.week), Modifier.weight(1f).padding(start = 16.dp))
        }
    }
}

@Composable
private fun HeroFigure(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f))
        Text(value, style = Money.Small, color = Color.White, maxLines = 1)
    }
}

/** Shortcuts, bank-app style: the things people look for, one tap away. */
@Composable
private fun QuickActions(onAdd: () -> Unit, onReport: () -> Unit, onGoals: () -> Unit, onBudget: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        QuickAction(Icons.Rounded.Add, tr("Add", "Tambah"), Color(0xFF0F766E), onAdd)
        QuickAction(Icons.Rounded.Insights, tr("Report", "Laporan"), Color(0xFF7C3AED), onReport)
        QuickAction(Icons.Rounded.Flag, tr("Goals", "Matlamat"), Color(0xFF0284C7), onGoals)
        QuickAction(Icons.Rounded.Tune, tr("Budget", "Bajet"), Color(0xFFEA580C), onBudget)
    }
}

@Composable
private fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(76.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 6.dp)) {
        GlyphTile(icon, color, size = 52.dp)
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** A budget as a coloured ring: how full, what's left. */
@Composable
private fun BudgetRing(l: Line, onClick: () -> Unit) {
    val sem = LocalSemantic.current
    val v = lineVisual(l.line)
    val over = l.left < 0
    val ring = when { over -> MaterialTheme.colorScheme.error; l.fraction >= 0.85 -> sem.warning; else -> v.color }
    val track = MaterialTheme.colorScheme.surfaceVariant
    val anim by androidx.compose.animation.core.animateFloatAsState(l.fraction.toFloat().coerceIn(0f, 1f), androidx.compose.animation.core.tween(800), label = "ring")
    Column(
        Modifier.width(128.dp).clip(MaterialTheme.shapes.large).background(sem.card)
            .border(1.dp, sem.hairline, MaterialTheme.shapes.large).clickable(onClick = onClick).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val st = androidx.compose.ui.graphics.drawscope.Stroke(width = 7.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawArc(track, -90f, 360f, false, style = st)
                if (anim > 0f) drawArc(ring, -90f, 360f * anim, false, style = st)
            }
            Icon(v.icon, null, tint = v.color, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(l.line, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(if (over) tr("${rmShort(-l.left)} over", "Lebih ${rmShort(-l.left)}") else tr("${rmShort(l.left)} left", "Baki ${rmShort(l.left)}"),
            style = MaterialTheme.typography.bodySmall, color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HeroSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Skeleton(Modifier.fillMaxWidth().height(190.dp), RoundedCornerShape(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(3) { Skeleton(Modifier.weight(1f).height(64.dp), RoundedCornerShape(24.dp)) }
        }
        Skeleton(Modifier.fillMaxWidth().height(260.dp), RoundedCornerShape(24.dp))
    }
}

/** First-run nudge for people who haven't set their income/budget yet (e.g. a new family member). */
@Composable
private fun SetupBudgetCard(s: Summary?, onOpenBudget: () -> Unit, modifier: Modifier = Modifier) {
    var hidden by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(Graph.prefs.budgetSetupDismissed) }
    if (s == null || s.monthlyIncome != null || hidden) return
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("Set your budget", "Tetapkan bajet anda"), style = MaterialTheme.typography.titleSmall)
            Text(tr("Enter your monthly income and we'll suggest a budget.", "Masukkan pendapatan bulanan, kami cadangkan bajet."),
                style = MaterialTheme.typography.bodySmall)
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.TextButton(onClick = { Graph.prefs.budgetSetupDismissed = true; hidden = true }) { Text(tr("Later", "Nanti")) }
                androidx.compose.material3.Button(onClick = onOpenBudget) { Text(tr("Set up", "Tetapkan")) }
            }
        }
    }
}

/** One goal on Home: icon, name, "RM 500/month to make it", progress bar. */
@Composable
private fun HomeGoalRow(g: Goal) {
    val v = planVisual(g.icon, "savings")
    val done = g.total >= g.target
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphTile(v.icon, v.color, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(g.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                val per = g.perMonth
                Text(when {
                    done -> tr("Reached — well done!", "Tercapai — syabas!")
                    per != null -> tr("Put aside ${rm(per)} a month", "Simpan ${rm(per)} sebulan")
                    else -> tr("${rm(g.target - g.total)} to go", "Lagi ${rm(g.target - g.total)}")
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${rmShort(g.total)} / ${rmShort(g.target)}", style = MaterialTheme.typography.labelLarge)
        }
        BudgetBar(g.fraction, progress = true, tint = v.color)
    }
}
