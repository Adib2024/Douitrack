package my.douitrack.ui

import androidx.compose.material.icons.rounded.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val summary by AppModel.summary.collectAsState()
    val loading by AppModel.loading.collectAsState()
    val error by AppModel.error.collectAsState()
    val version by AppModel.version.collectAsState()
    val pending by Graph.db.txns().pendingFlow().collectAsState(initial = emptyList())

    LaunchedEffect(version, pending.size) { AppModel.refresh() }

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
) {
    val sem = LocalSemantic.current
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            item { Greeting(onOpenSettings) }
            item { updateBanner() }

            // Alerts — only what needs attention.
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                    if (!access) {
                        Banner(Icons.Rounded.NotificationsOff, "Tracking is paused — notification access is off.",
                            MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer, "Turn on", onEnableAccess)
                    }
                    AnimatedVisibility(error != null) {
                        Banner(Icons.Rounded.CloudOff, error ?: "", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
                    }
                    AnimatedVisibility(pending.isNotEmpty()) {
                        Banner(Icons.Rounded.CloudUpload, "${pending.size} transaction${if (pending.size > 1) "s" else ""} waiting to sync",
                            MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                    }
                }
            }

            val s = summary
            if (s == null) {
                item { if (loading) HeroSkeleton() else EmptyState(Icons.Rounded.ReceiptLong, "No data yet", "Connect your token in Settings → Sync, then pull down to refresh.") }
                return@LazyColumn
            }

            item { Hero(s) }
            item { QuickStats(s, onOpenInsights) }

            // Heads-up for budget lines close to or over the limit.
            val hot = s.lines.filter { it.fraction >= 0.85 }.sortedByDescending { it.fraction }
            val unverified = s.recent.count { it.category == Categories.UNVERIFIED || it.category == Categories.MISC }
            if (hot.isNotEmpty() || unverified > 0) {
                item {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        hot.forEach { l ->
                            val over = l.spent > l.budget
                            Banner(
                                Icons.Rounded.WarningAmber,
                                if (over) "${l.line} is over budget by ${rm(-l.left)}" else "${l.line} — ${(l.fraction * 100).toInt()}% used, ${rm(l.left)} left",
                                if (over) MaterialTheme.colorScheme.error else sem.warning,
                                if (over) MaterialTheme.colorScheme.errorContainer else sem.warningContainer,
                            )
                        }
                        if (unverified > 0) {
                            Banner(Icons.Rounded.WarningAmber, if (unverified > 1) "$unverified recent transactions need a category" else "1 recent transaction needs a category",
                                sem.warning, sem.warningContainer, "Review") { onSeeAll(Categories.UNVERIFIED) }
                        }
                    }
                }
            }

            item { SectionHeader("Budgets") }
            item {
                SurfaceCard {
                    s.lines.forEachIndexed { i, l ->
                        BudgetRow(l)
                        if (i < s.lines.lastIndex) HorizontalDivider(Modifier.padding(start = 70.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            item { SectionHeader("Recent", action = "See all", onAction = { onSeeAll(null) }) }
            item {
                SurfaceCard {
                    val rows = pending + s.recent.filter { r -> pending.none { it.id == r.id } }
                    if (rows.isEmpty()) {
                        EmptyState(Icons.Rounded.ReceiptLong, "No transactions yet", "Pay with MAE, your card, Setel or TNG — it shows up here automatically.")
                    } else rows.take(10).forEachIndexed { i, t ->
                        TxnListItem(t, onClick = { if (!t.pending) onOpenTxn(t) }, showDate = true)
                        if (i < minOf(rows.size, 10) - 1) HorizontalDivider(Modifier.padding(start = 70.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
}

@Composable
private fun Greeting(onOpenSettings: () -> Unit) {
    val h = LocalTime.now(my.douitrack.parser.NotificationParser.MY_ZONE).hour
    val hello = when (h) { in 5..11 -> "Good morning"; in 12..18 -> "Good afternoon"; else -> "Good evening" }
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(hello, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(monthLabel(YearMonth.from(today())), style = MaterialTheme.typography.headlineMedium)
        }
        androidx.compose.material3.FilledTonalIconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Settings, "Settings")
        }
    }
}

@Composable
private fun Hero(s: Summary) {
    val t = today()
    val daysInMonth = t.lengthOfMonth()
    val daysLeft = daysInMonth - t.dayOfMonth + 1
    val pace = t.dayOfMonth.toFloat() / daysInMonth
    val spentFrac = if (s.totalBudget > 0) s.totalSpent / s.totalBudget else 0.0
    val over = s.left < 0
    val status = when {
        over -> "Over budget"
        spentFrac > pace + 0.08 -> "Spending fast"
        else -> "On track"
    }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brand.HeroGradient).padding(22.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (over) "Over budget this month" else "Left to spend", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Box(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Rounded.TrendingUp, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(status, color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(rm(kotlin.math.abs(s.left)), style = Money.Hero, color = Color.White)
            Text(
                if (over) "You've spent ${rm(s.totalSpent)} of ${rm(s.totalBudget)}"
                else "≈ ${rm(s.left / daysLeft)} a day for the next $daysLeft day${if (daysLeft > 1) "s" else ""}",
                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(18.dp))
            BudgetBar(spentFrac, height = 10.dp, pace = pace, onBrand = true)
            Spacer(Modifier.height(10.dp))
            Row {
                Text("Spent ${rm(s.totalSpent)}", color = Color.White.copy(alpha = 0.85f), style = Money.Small, modifier = Modifier.weight(1f))
                Text("Budget ${rmShort(s.totalBudget)}", color = Color.White.copy(alpha = 0.85f), style = Money.Small)
            }
            s.income?.let { inc ->
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.18f)))
                Spacer(Modifier.height(10.dp))
                Row {
                    Text((if (s.incomeTotal > 0) "Income " else "Expected income ") + rm(inc), color = Color.White.copy(alpha = 0.85f), style = Money.Small, modifier = Modifier.weight(1f))
                    val saved = inc - s.totalSpent
                    Text(if (saved >= 0) "Saved ${rm(saved)}" else "${rm(-saved)} over income", color = Color.White, style = Money.Small)
                }
            }
        }
    }
}

@Composable
private fun QuickStats(s: Summary, onOpenInsights: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("Today", rm(s.today), Modifier.weight(1f), onOpenInsights)
        StatTile("This week", rm(s.week), Modifier.weight(1f), onOpenInsights)
        StatTile("Not counted", rm(s.outOfBudget), Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier, onClick: (() -> Unit)? = null) {
    Column(
        modifier.clip(MaterialTheme.shapes.large).background(LocalSemantic.current.card)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(value, style = Money.Medium, maxLines = 1)
    }
}

@Composable
private fun BudgetRow(l: Line) {
    val sem = LocalSemantic.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(lineVisual(l.line))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(l.line, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(
                    if (l.left >= 0) "${rm(l.left)} left" else "${rm(-l.left)} over",
                    style = Money.Small,
                    color = when { l.left < 0 -> MaterialTheme.colorScheme.error; l.fraction >= 0.85 -> sem.warning; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                )
            }
            Spacer(Modifier.height(8.dp))
            BudgetBar(l.fraction)
            Spacer(Modifier.height(6.dp))
            Text("${rm(l.spent)} of ${rmShort(l.budget)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
            Text("Make the budget yours", style = MaterialTheme.typography.titleSmall)
            Text("Enter your monthly income and Douitrack suggests a budget you can adjust — lines, amounts and categories.",
                style = MaterialTheme.typography.bodySmall)
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.TextButton(onClick = { Graph.prefs.budgetSetupDismissed = true; hidden = true }) { Text("Later") }
                androidx.compose.material3.Button(onClick = onOpenBudget) { Text("Set up budget") }
            }
        }
    }
}
