@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package my.douitrack.ui

import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.fillMaxSize
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import org.json.JSONArray
import org.json.JSONObject
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Account(
    val id: String, val name: String, val kind: String, val balance: Double, val current: Double, val adjustedBy: Double,
    val sources: List<String>, val cardLimit: Double?, val dueDay: Int?,
) {
    val isCard get() = kind == "card"
    val kindLabel get() = when (kind) { "bank" -> "Bank"; "ewallet" -> tr("E-wallet", "E-dompet"); "card" -> tr("Credit card", "Kad kredit"); else -> tr("Cash", "Tunai") }
    /** Next payment due date for a card. */
    val nextDue get() = dueDay?.let { d ->
        val t = today()
        val thisMonth = t.withDayOfMonth(minOf(d, t.lengthOfMonth()))
        if (!thisMonth.isBefore(t)) thisMonth else t.plusMonths(1).let { it.withDayOfMonth(minOf(d, it.lengthOfMonth())) }
    }
}
data class AccountsData(val accounts: List<Account>, val assets: Double, val debt: Double, val net: Double)

suspend fun loadAccounts(): AccountsData {
    val j = JSONObject(Graph.api.accounts())
    val a = j.getJSONArray("accounts")
    return AccountsData((0 until a.length()).map { a.getJSONObject(it) }.map { o ->
        val src = o.optJSONArray("sources") ?: JSONArray()
        Account(o.getString("id"), o.getString("name"), o.getString("kind"), o.getDouble("balance"), o.getDouble("current"),
            o.optDouble("adjusted_by", 0.0), (0 until src.length()).map { src.getString(it) },
            if (o.isNull("card_limit")) null else o.getDouble("card_limit"), if (o.isNull("due_day")) null else o.getInt("due_day"))
    }, j.getDouble("assets"), j.getDouble("debt"), j.getDouble("net"))
}

/** Card colours: the bank's own colours by name, else by kind. (dark text on light cards) */
private fun cardStyle(a: Account): Pair<Brush, Color> {
    val n = a.name.lowercase()
    fun g(c1: Long, c2: Long) = Brush.linearGradient(listOf(Color(c1), Color(c2)))
    return when {
        // Credit cards: each bank's own colours, darker than its bank account so the two don't look alike.
        a.isCard && (n.contains("maybank") || n.contains("mae")) -> g(0xFF1C1917, 0xFF92400E) to Color.White   // black + Maybank gold
        a.isCard && (n.contains("public") || n.contains("pb")) -> g(0xFF7F1D1D, 0xFFDC2626) to Color.White
        a.isCard && n.contains("uob") -> g(0xFF0B1F4D, 0xFF1E40AF) to Color.White
        a.isCard && n.contains("cimb") -> g(0xFF450A0A, 0xFFB91C1C) to Color.White
        a.isCard && (n.contains("rhb")) -> g(0xFF0C4A6E, 0xFF0284C7) to Color.White
        a.isCard && (n.contains("hong leong") || n.contains("hlb")) -> g(0xFF0F172A, 0xFF1D4ED8) to Color.White
        a.isCard && n.contains("ambank") -> g(0xFF7F1D1D, 0xFFEA580C) to Color.White
        a.isCard -> g(0xFF0F172A, 0xFF334155) to Color.White
        n.contains("mae") || n.contains("maybank") -> g(0xFFFACC15, 0xFFEAB308) to Color(0xFF0F172A)
        n.contains("gx") -> g(0xFF312E81, 0xFF4C1D95) to Color.White
        n.contains("touch") || n.contains("tng") -> g(0xFF1D4ED8, 0xFF1E3A8A) to Color.White
        n.contains("cimb") || n.contains("public") || n.contains("pb") -> g(0xFFDC2626, 0xFF991B1B) to Color.White
        n.contains("uob") -> g(0xFF1E40AF, 0xFF0C4A6E) to Color.White
        n.contains("shopee") -> g(0xFFF97316, 0xFFEA580C) to Color.White
        a.kind == "cash" -> g(0xFF15803D, 0xFF166534) to Color.White
        else -> g(0xFF0F766E, 0xFF134E4A) to Color.White
    }
}

/** "RM 1,320.00" / "−RM 76.00" — plain signs (rm() shows negatives as refunds). */
private fun money(v: Double) = (if (v < -0.004) "−" else "") + rm(kotlin.math.abs(v))
private fun moneyShort(v: Double) = (if (v < -0.004) "−" else "") + rmShort(kotlin.math.abs(v))

private val dueFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private const val PEEK = 64
private const val CARD_H = 196

/** Net worth + a wallet-style stack of account cards. Tap a card to bring it forward; tap the front card to edit. */
@Composable
fun AccountsSection(data: AccountsData, onEdit: (Account) -> Unit) {
    val sem = LocalSemantic.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Ink hero: net worth, then what you have and what you owe side by side.
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(my.douitrack.ui.theme.Brand.HeroGradient)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape).padding(22.dp)) {
            Text(tr("Net worth", "Nilai bersih").uppercase(), style = MaterialTheme.typography.labelMedium, color = Color(0xFF5EEAD4))
            Spacer(Modifier.height(8.dp))
            Text(money(data.net), style = Money.Hero.copy(fontSize = Money.Hero.fontSize * 0.85f), color = Color.White, maxLines = 1)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
            Spacer(Modifier.height(14.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    Text(tr("You have", "Anda ada"), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.65f))
                    Text(moneyShort(data.assets), style = Money.Medium, color = Color(0xFF5EEAD4))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(tr("You owe", "Hutang"), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.65f))
                    Text(moneyShort(data.debt), style = Money.Medium, color = if (data.debt > 0.004) Color(0xFFF87171) else Color.White)
                }
            }
        }
        if (data.accounts.isEmpty()) return@Column
        SectionHeader(tr("Your cards", "Kad anda"))
        CardStack(data.accounts, onEdit)
        SectionHeader(tr("All accounts", "Semua akaun"))
        SurfaceCard {
            data.accounts.forEachIndexed { i, a ->
                AccountRow(a) { onEdit(a) }
                if (i < data.accounts.lastIndex) androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 64.dp), color = sem.hairline)
            }
        }
        Text(tr("Balances update from the payments Douitrack sees. Tap the front card to correct a balance, or swipe it down to put it back.", "Baki dikemas kini daripada bayaran yang Douitrack nampak. Ketik kad depan untuk betulkan baki, atau leret ke bawah untuk simpan semula."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Wallet-style stack. Last in [order] is the front card, drawn whole; the rest show a strip each.
 * Motion: cards fan in on first show, a tapped card springs to the front (with a light tick),
 * and dragging the front card down tucks it to the back.
 */
@Composable
private fun CardStack(accounts: List<Account>, onEdit: (Account) -> Unit) {
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val order = remember { mutableStateListOf<String>() }
    // Keep the user's order across refreshes; new accounts join at the back, removed ones drop out.
    val ids = accounts.map { it.id }
    val shown = order.filter { it in ids }.let { kept -> ids.filter { it !in kept } + kept }
    val moveTo = { id: String, front: Boolean ->
        val next = shown - id
        order.clear(); order.addAll(if (front) next + id else listOf(id) + next)
    }
    val byId = accounts.associateBy { it.id }
    val tick = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    val drag = remember { Animatable(0f) }
    val tuckPx = with(density) { 72.dp.toPx() }
    val motion = spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

    Box(Modifier.fillMaxWidth().height((PEEK * (shown.size - 1).coerceAtLeast(0) + CARD_H).dp)) {
        shown.forEachIndexed { i, id ->
            val a = byId[id] ?: return@forEachIndexed
            key(id) {
                val isFront = i == shown.lastIndex
                val depth = shown.lastIndex - i
                // Fan in: each card drops into place a beat after the one above it.
                val enter = remember { Animatable(0f) }
                LaunchedEffect(Unit) { delay(45L * i); enter.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
                val y by animateFloatAsState(with(density) { (PEEK * i).dp.toPx() }, motion, label = "y")
                val scale by animateFloatAsState(if (isFront) 1f else 1f - 0.012f * depth.coerceAtMost(4), motion, label = "scale")
                val dragY = if (isFront) drag.value else 0f
                AccountCard(
                    a,
                    Modifier
                        .zIndex(i.toFloat())
                        .graphicsLayer {
                            val e = enter.value
                            translationY = y * e + (1f - e) * -with(density) { 24.dp.toPx() } + dragY
                            alpha = e
                            scaleX = scale * (1f - 0.04f * (dragY / tuckPx).coerceIn(0f, 1f)); scaleY = scaleX
                        }
                        .then(if (isFront && shown.size > 1) Modifier.pointerInput(id, shown.size) {
                            // Only a downward drag is ours; an upward one is left to the page scroll.
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val start = awaitVerticalTouchSlopOrCancellation(down.id) { c, over ->
                                    if (over > 0) c.consume()
                                } ?: return@awaitEachGesture
                                scope.launch { drag.snapTo((start.positionChange().y).coerceAtLeast(0f)) }
                                val ok = verticalDrag(start.id) { c ->
                                    val dy = c.positionChange().y; c.consume()
                                    scope.launch { drag.snapTo((drag.value + dy).coerceAtLeast(0f)) }
                                }
                                scope.launch {
                                    if (ok && drag.value > tuckPx) { tick(); moveTo(id, false); drag.snapTo(0f) }
                                    else drag.animateTo(0f, motion)
                                }
                            }
                        } else Modifier),
                    onClick = {
                        if (isFront) onEdit(a) else { tick(); moveTo(id, true) }
                    },
                )
            }
        }
    }
}

@Composable
private fun AccountCard(a: Account, modifier: Modifier, onClick: () -> Unit) {
    val (bg, ink) = cardStyle(a)
    Column(
        modifier.fillMaxWidth().height(CARD_H.dp).shadow(8.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp))
            .background(bg).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(a.name, color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            Text(money(a.current), color = ink, style = Money.Medium)
        }
        Text(a.kindLabel + if (a.adjustedBy != 0.0) " · ${if (a.adjustedBy < 0) "−" else "+"}${rm(kotlin.math.abs(a.adjustedBy))} since you updated" else "",
            color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.weight(1f))
        if (a.isCard) {
            val credit = a.current < -0.004
            Text(if (credit) tr("In credit (you overpaid)", "Lebihan bayaran") else tr("You owe", "Hutang anda"), color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rm(kotlin.math.abs(a.current)), color = ink, style = Money.Large, modifier = Modifier.weight(1f))
                a.nextDue?.let { Text("Pay by ${it.format(dueFmt)}", style = MaterialTheme.typography.labelMedium, color = Color(0xFF7F1D1D),
                    modifier = Modifier.background(Color(0xFFFECACA), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) }
            }
            a.cardLimit?.takeIf { it > 0 }?.let { lim ->
                Spacer(Modifier.height(8.dp))
                BudgetBar((a.current / lim).coerceAtLeast(0.0), height = 5.dp, tint = Color(0xFFFCA5A5))
                Text("${(a.current / lim * 100).coerceAtLeast(0.0).toInt()}% of ${rmShort(lim)} limit used", color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp))
            }
        } else {
            Text(tr("Balance", "Baki"), color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
            Text(money(a.current), color = ink, style = Money.Large)
        }
    }
}

/** Add / edit an account. Sources = which payments adjust its balance. */
@Composable
fun AccountSheet(a: Account?, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(a?.name ?: "") }
    var kind by remember { mutableStateOf(a?.kind ?: "bank") }
    var balance by remember { mutableStateOf(a?.current?.let { String.format(Locale.US, "%.2f", it) } ?: "") }
    var limit by remember { mutableStateOf(a?.cardLimit?.let { String.format(Locale.US, "%.0f", it) } ?: "") }
    var due by remember { mutableStateOf(a?.dueDay?.toString() ?: "") }
    val sources = remember { mutableStateListOf<String>().apply { addAll(a?.sources.orEmpty()) } }
    var err by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Sources seen recently, plus the common ones.
    val known = remember {
        (listOf("MAE", "MAE QR", "MAE Transfer", "MAE Debit", "Maybank CC", "M2U", "PB CC", "UOB", "GXBank", "Touch 'n Go", "Setel", "Samsung Wallet", "Cash") +
            (AppModel.summary.value?.recent.orEmpty().mapNotNull { it.source }) + sources).distinct()
    }
    fun close() = scope.launch { state.hide(); onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (a == null) tr("New account", "Akaun baru") else tr("Edit account", "Ubah akaun"), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("bank" to "Bank", "ewallet" to "E-wallet", "card" to "Card", "cash" to "Cash").forEach { (k, l) ->
                    FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(l) })
                }
            }
            OutlinedTextField(name, { name = it.take(40) }, label = { Text(tr("Name", "Nama")) }, placeholder = { Text("e.g. MAE, Maybank Ikhwan Mastercard") },
                singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(balance, { balance = it.filter { c -> c.isDigit() || c == '.' || c == '-' } },
                label = { Text(if (kind == "card") tr("Amount you owe now", "Hutang sekarang") else tr("Balance now", "Baki sekarang")) }, prefix = { Text("RM ") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            if (kind == "card") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(limit, { limit = it.filter(Char::isDigit) }, label = { Text(tr("Limit", "Had")) }, prefix = { Text("RM ") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f))
                OutlinedTextField(due, { due = it.filter(Char::isDigit).take(2) }, label = { Text(tr("Due day", "Hari matang")) }, placeholder = { Text("18") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f))
            }
            Text(tr("Payments from these update the balance", "Bayaran dari sini mengemas kini baki"), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                known.forEach { s -> FilterChip(selected = s in sources, onClick = { if (s in sources) sources.remove(s) else sources.add(s) }, label = { Text(s) }) }
            }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (a != null) OutlinedButton(onClick = {
                    if (!confirmDelete) { confirmDelete = true; return@OutlinedButton }
                    scope.launch {
                        try { Graph.api.accountsOp(JSONObject().put("op", "delete").put("id", a.id)); onSaved(); close() } catch (e: Exception) { err = friendlyError(e) }
                    }
                }, modifier = Modifier.height(50.dp)) { Text(if (confirmDelete) tr("Confirm delete", "Sahkan padam") else tr("Delete", "Padam"), color = MaterialTheme.colorScheme.error) }
                Button(
                    enabled = name.isNotBlank() && balance.toDoubleOrNull() != null,
                    onClick = {
                        scope.launch {
                            try {
                                Graph.api.accountsOp(JSONObject().put("op", "save").put("data", JSONObject().apply {
                                    a?.let { put("id", it.id) }
                                    put("name", name.trim()); put("kind", kind); put("balance", balance.toDouble())
                                    put("sources", JSONArray(sources.toList()))
                                    put("card_limit", limit.toDoubleOrNull()?.takeIf { kind == "card" } ?: JSONObject.NULL)
                                    put("due_day", due.toIntOrNull()?.takeIf { kind == "card" && it in 1..31 } ?: JSONObject.NULL)
                                }))
                                onSaved(); close()
                            } catch (e: Exception) { err = friendlyError(e) }
                        }
                    },
                    modifier = Modifier.weight(1f).height(50.dp),
                ) { Text(tr("Save", "Simpan")) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}


/** Bottom-bar tab: net worth and the card stack, with add / edit. */
@Composable
fun AccountsScreen(contentPadding: androidx.compose.foundation.layout.PaddingValues) {
    var data by remember { mutableStateOf<AccountsData?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var reload by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var pulling by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Account?>(null) }
    var adding by remember { mutableStateOf(false) }
    val version by AppModel.version.collectAsState()

    androidx.compose.runtime.LaunchedEffect(reload, version) {
        try { data = loadAccounts(); err = null } catch (e: Exception) { err = friendlyError(e) }
        pulling = false
    }

    Box(Modifier.fillMaxSize().padding(contentPadding)) {
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = pulling, onRefresh = { pulling = true; reload++ }, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Accounts", "Akaun"), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 20.dp))
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                val d = data
                when {
                    d == null -> if (err == null) SurfaceCard { SkeletonRows(3) }
                    d.accounts.isEmpty() -> EmptyState(Icons.Rounded.AccountBalance, tr("All your money in one place", "Semua duit anda di satu tempat"),
                        tr("Add your bank, e-wallets and cards with today's balance. Douitrack keeps them up to date from your payments and shows your net worth.", "Tambah bank, e-dompet dan kad dengan baki hari ini. Douitrack kemas kini dari bayaran anda dan tunjuk nilai bersih."),
                        action = tr("Add account", "Tambah akaun"), onAction = { adding = true })
                    else -> AccountsSection(d, onEdit = { edit = it })
                }
            }
        }
        androidx.compose.material3.ExtendedFloatingActionButton(
            onClick = { adding = true },
            icon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Add, null) }, text = { Text(tr("Add account", "Tambah akaun")) },
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
    if (adding || edit != null) AccountSheet(edit, onDismiss = { adding = false; edit = null }, onSaved = { reload++ })
}

/** One account in the list: brand-coloured tile, name, type (and due date for cards), balance. */
@Composable
private fun AccountRow(a: Account, onClick: () -> Unit) {
    val icon = when (a.kind) {
        "card" -> Icons.Rounded.CreditCard; "ewallet" -> Icons.Rounded.AccountBalanceWallet
        "cash" -> Icons.Rounded.Payments; else -> Icons.Rounded.AccountBalance
    }
    val tint = when (a.kind) { "card" -> Color(0xFF7C3AED); "ewallet" -> Color(0xFF0284C7); "cash" -> Color(0xFF16A34A); else -> Color(0xFF0F766E) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphTile(icon, tint, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            val sub = listOfNotNull(a.kindLabel, a.nextDue?.let { tr("due", "matang") + " " + it.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Lang.locale)) })
            Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val owe = a.isCard && a.current > 0.004
        Text(if (a.isCard) money(-a.current) else money(a.current), style = Money.Small,
            color = if (owe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}
