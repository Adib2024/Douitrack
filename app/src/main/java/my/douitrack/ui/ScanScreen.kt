@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package my.douitrack.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import my.douitrack.Graph
import my.douitrack.data.LocalTxn
import my.douitrack.parser.Categories
import my.douitrack.parser.CategoryRules
import my.douitrack.parser.NotificationParser
import my.douitrack.parser.OcrLine
import my.douitrack.parser.Rule
import my.douitrack.parser.ScannedTxn
import my.douitrack.parser.ScreenshotParser
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import my.douitrack.work.UploadWorker
import java.time.YearMonth
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Text recognition on the phone (ML Kit, bundled model) — the image never leaves the device. */
private suspend fun recognise(ctx: Context, uri: Uri): List<OcrLine> = suspendCancellableCoroutine { cont ->
    val image = try { InputImage.fromFilePath(ctx, uri) } catch (e: Exception) { cont.resumeWithException(e); return@suspendCancellableCoroutine }
    val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    client.process(image)
        .addOnSuccessListener { text ->
            cont.resume(text.textBlocks.flatMap { b -> b.lines }.mapNotNull { l ->
                l.boundingBox?.let { r -> OcrLine(l.text, r.left, r.top, r.right, r.bottom) }
            })
            client.close()
        }
        .addOnFailureListener { e -> client.close(); cont.resumeWithException(e) }
}

/** One payment found on the screenshot, with what we'll do with it. */
private class Found(val s: ScannedTxn, category: String, val already: Boolean, val skipReason: String?, val attachTo: TxnRow? = null) {
    var category by mutableStateOf(category)
    /** Receipts default to Cash; change it when you paid by card or QR. */
    var paidWith by mutableStateOf(
        if (s.isReceipt) my.douitrack.Graph.prefs.paidWithFor(s.merchant) ?: "Cash" else if (s.isQr) "MAE QR" else "Screenshot")
    var checked by mutableStateOf(!already && skipReason == null)
    /** What goes in the note: "Restoran X: Roti canai ×2 3.00, Teh tarik 2.80". */
    val receiptNote get() = s.itemsNote?.let { "${s.merchant}: $it" } ?: "Receipt: ${s.merchant}"
    val id get() = "scan-" + NotificationParser.dedupeId("scan", if (s.income) s.amount else -s.amount, s.merchant, s.date.toString())
}

private val CARD_BILL = Regex("master\\s*card|visa|credit card|kad kredit|amex", RegexOption.IGNORE_CASE)
private val SAVINGS = Regex("booster|tabung|simpanan", RegexOption.IGNORE_CASE)
private val PERSON = Regex("\\b(bin|binti|bt|a/l|a/p)\\b", RegexOption.IGNORE_CASE)

/** "Add from screenshot": read shared/picked images, show what's new vs already tracked, add the ticked ones. */
@Composable
fun ScanScreen(contentPadding: PaddingValues, uris: List<Uri>, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val found = remember { mutableStateListOf<Found>() }
    var status by remember { mutableStateOf<String?>("Reading ${uris.size} image${if (uris.size == 1) "" else "s"}…") }
    var picking by remember { mutableStateOf<Found?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(uris) {
        try {
            val today = today()
            val scanned = uris.flatMap { ScreenshotParser.parse(recognise(ctx, it), today) }
                .distinctBy { Triple(it.date, it.amount, it.merchant) }
            val rules = CategoryRules(Graph.db.rules().all().map { Rule(it.keyword, it.category) }.ifEmpty { CategoryRules.DEFAULT_RULES })
            val own = Graph.prefs.ownNames.map { it.lowercase() }
            val months = scanned.map { YearMonth.from(it.date) }.distinct()
            val existing = months.flatMap { m -> runCatching { MonthRepo.fetch(m) }.getOrElse { MonthRepo.cached(m).orEmpty() } } +
                Graph.db.txns().pending(500).map { it.toRow() }
            found.clear()
            scanned.forEach { s ->
                if (s.isReceipt) {
                    // Paid by card/QR? The bank notification already made the payment — add the items to it instead.
                    val match = existing.filter { e ->
                        e.amount > 0 && !e.isIncome && kotlin.math.abs(e.amount - s.amount) < 0.005 &&
                            runCatching { kotlin.math.abs(java.time.LocalDate.parse(e.date).toEpochDay() - s.date.toEpochDay()) <= 1 }.getOrDefault(false)
                    }.minByOrNull { if (it.date == s.date.toString()) 0 else 1 }
                    val cat = match?.category ?: rules.match(s.merchant) ?: rules.match(s.items.joinToString(" ")) ?: Categories.MISC
                    val done = match?.note?.contains(s.itemsNote ?: "\u0000") == true
                    found += Found(s, cat, already = done, skipReason = null, attachTo = match)
                    return@forEach
                }
                val already = existing.any { e -> e.date == s.date.toString() && kotlin.math.abs(kotlin.math.abs(e.amount) - s.amount) < 0.005 }
                val m = s.merchant
                val ownName = own.any { it.isNotBlank() && m.lowercase().contains(it) }
                val (cat, skip) = when {
                    s.income && ownName -> Categories.TRANSFER_OWN to "Money from your own account"
                    s.income -> Categories.INCOME to null
                    CARD_BILL.containsMatchIn(m) -> Categories.TRANSFER_OWN to null
                    SAVINGS.containsMatchIn(m) -> Categories.TRANSFER_OWN to null
                    ownName -> Categories.TRANSFER_OWN to null
                    else -> (rules.match(m) ?: if (PERSON.containsMatchIn(m)) Categories.UNVERIFIED else Categories.MISC) to null
                }
                found += Found(s, cat, already, skip)
            }
            status = if (scanned.isEmpty()) "Couldn't find a total on this image. Try again with the whole receipt flat and in good light, or a screenshot of your bank's transaction history." else null
        } catch (e: Exception) {
            status = "Couldn't read the image: ${e.message ?: "unknown error"}"
        }
    }

    val toAdd = found.filter { it.checked }
    val spend = toAdd.filter { !it.s.income && it.attachTo == null }.sumOf { it.s.amount }

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        Column(Modifier.padding(horizontal = 8.dp)) { SubScreenHeader(if (found.isNotEmpty() && found.all { it.s.isReceipt }) "Scan receipt" else "Add from screenshot", onDone) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                SurfaceCard {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ImageSearch, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${uris.size} image${if (uris.size == 1) "" else "s"} · ${found.size} payment${if (found.size == 1) "" else "s"} found",
                                style = MaterialTheme.typography.titleSmall)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Read on your phone. The image is never uploaded.", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            status?.let { s -> item { Text(s, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) } }

            val attach = found.filter { it.attachTo != null && !it.already }
            if (attach.isNotEmpty()) {
                item { Text("ALREADY TRACKED — ADD THE ITEMS TO IT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
                items(attach) { f ->
                    val t = f.attachTo!!
                    SurfaceCard {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
                            Checkbox(checked = f.checked, onCheckedChange = { f.checked = it })
                            Column(Modifier.weight(1f).padding(top = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(rm(t.amount), style = Money.Medium)
                                }
                                Text("${dayLabel(t.date)}${t.source?.let { " · $it" } ?: ""} · matches this receipt",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Note: ${f.receiptNote}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp), maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            val fresh = found.filter { !it.already && it.skipReason == null && it.attachTo == null }
            val skipped = found.filter { it.already || it.skipReason != null }
            if (fresh.isNotEmpty()) {
                item { Text("NEW — NOT IN DOUITRACK YET", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
                item {
                    SurfaceCard {
                        fresh.forEachIndexed { i, f ->
                            Row(Modifier.fillMaxWidth().clickable { picking = f }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = f.checked, onCheckedChange = { f.checked = it })
                                IconBadge(categoryVisual(f.category), size = 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(f.s.merchant, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${dayLabel(f.s.date.toString())} · ${f.category}", style = MaterialTheme.typography.bodySmall,
                                        color = if (f.category == Categories.UNVERIFIED || f.category == Categories.MISC) LocalSemantic.current.warning else MaterialTheme.colorScheme.onSurfaceVariant)
                                    f.s.itemsNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                                    Text("Paid with ${f.paidWith} · tap to change", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text((if (f.s.income) "+" else "") + rm(f.s.amount), style = Money.Medium,
                                    color = if (f.s.income) LocalSemantic.current.success else MaterialTheme.colorScheme.onSurface)
                            }
                            if (i < fresh.lastIndex) HorizontalDivider(Modifier.padding(start = 64.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
                item { Text("Tap a payment to change its category or what you paid with.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (skipped.isNotEmpty()) {
                item { Text("SKIPPED", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
                items(skipped) { f ->
                    SurfaceCard {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = LocalSemantic.current.success, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.s.merchant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (f.already) "${dayLabel(f.s.date.toString())} · already tracked${if (f.attachTo != null) " with these items" else ""}" else f.skipReason.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(rm(f.s.amount), style = Money.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Button(
            enabled = toAdd.isNotEmpty() && !busy,
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        toAdd.forEach { f ->
                            val t = f.attachTo
                            if (t != null) {
                                val note = listOfNotNull(t.note?.takeIf { it.isNotBlank() }, f.receiptNote).joinToString(" · ").take(500)
                                val local = if (t.pending) Graph.db.txns().pending(500).firstOrNull { it.id == t.id } else null
                                if (local != null) Graph.db.txns().upsert(local.copy(note = note))
                                else Graph.api.updateTxn(t.id, note = note)
                            } else Graph.db.txns().upsert(LocalTxn(
                                id = f.id, date = f.s.date.toString(), amount = f.s.amount, merchant = f.s.merchant,
                                category = f.category,
                                source = f.paidWith,
                                note = if (f.s.isReceipt) f.s.itemsNote ?: "From receipt" else "Added from screenshot",
                                origin = "scan", raw = if (f.s.isReceipt) null else f.s.description,
                            )).also { if (f.s.isReceipt) Graph.prefs.rememberPaidWith(f.s.merchant, f.paidWith) }
                        }
                        UploadWorker.enqueue(Graph.app); AppModel.changed(); onDone()
                    } catch (e: Exception) { status = friendlyError(e) }
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
        ) {
            val newOnes = toAdd.count { it.attachTo == null }; val notes = toAdd.size - newOnes
            Text(when {
                toAdd.isEmpty() -> "Nothing to add"
                newOnes == 0 -> "Add items to the payment"
                else -> "Add $newOnes payment${if (newOnes == 1) "" else "s"}" + (if (spend > 0) " · ${rm(spend)}" else "") + (if (notes > 0) " + items" else "")
            })
        }
    }

    picking?.let { f ->
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text(f.s.merchant) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Paid with", style = MaterialTheme.typography.titleSmall)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        paidWithOptions(f.paidWith).forEach { m ->
                            androidx.compose.material3.FilterChip(selected = f.paidWith == m, onClick = { f.paidWith = m }, label = { Text(m) })
                        }
                    }
                    Text("Category", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                    catalog().map { it.category }.forEach { c ->
                        Row(Modifier.fillMaxWidth().clickable { f.category = c; f.checked = true; picking = null }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(categoryVisual(c), size = 28.dp); Spacer(Modifier.width(10.dp))
                            Text(c, fontWeight = if (c == f.category) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = null }) { Text("Close") } },
        )
    }
}
