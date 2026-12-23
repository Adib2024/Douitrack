@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package my.douitrack.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material3.Button
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.data.LocalTxn
import my.douitrack.data.RuleEntity
import my.douitrack.parser.Categories
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import my.douitrack.work.UploadWorker
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryGrid(selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        catalog().map { it.category }.forEach { c ->
            val v = categoryVisual(c)
            FilterChip(
                selected = selected == c, onClick = { onSelect(c) },
                label = { Text(c) },
                leadingIcon = { Icon(if (selected == c) Icons.Rounded.Check else v.icon, null, tint = v.color, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
            )
        }
    }
}

/** Transaction detail + re-categorise. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TxnSheet(t: TxnRow, onDismiss: () -> Unit, onTrackItem: ((TxnRow) -> Unit)? = null, onOpenPlan: ((String) -> Unit)? = null) {
    var splitting by remember { mutableStateOf(false) }
    var splitBill by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var cat by remember { mutableStateOf(t.category) }
    var paidWith by remember { mutableStateOf(t.source) }
    var name by remember { mutableStateOf(t.merchant ?: "") }
    var amountText by remember { mutableStateOf(String.format(java.util.Locale.US, "%.2f", kotlin.math.abs(t.amount))) }
    var editing by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(t.date) }
    var noteText by remember { mutableStateOf(t.note ?: "") }
    var pickDate by remember { mutableStateOf(false) }
    // A payment to a person: remember them by default, so the next one is categorised for you.
    var always by remember { mutableStateOf(t.category == Categories.UNVERIFIED) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showRaw by remember { mutableStateOf(false) }
    val line = lineOf(cat)
    val newAmount = amountText.toDoubleOrNull()?.takeIf { it > 0 && it < 10_000_000 }?.let { if (t.amount < 0) -it else it }
    val nameChanged = name.trim().isNotEmpty() && name.trim() != (t.merchant ?: "")
    val amountChanged = newAmount != null && kotlin.math.abs(newAmount - t.amount) > 0.004
    val dateChanged = date != t.date
    val noteChanged = noteText.trim() != (t.note ?: "")

    fun close() = scope.launch { state.hide(); onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                IconBadge(categoryVisual(cat), size = 56.dp)
                Spacer(Modifier.height(12.dp))
                Text(t.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text(t.signedText, style = Money.Large.copy(fontSize = Money.Hero.fontSize * 0.8f),
                    color = if (t.amount < 0 || t.isIncome) LocalSemantic.current.success else MaterialTheme.colorScheme.onSurface)
                t.original?.let { Text("$it · converted at that day's rate", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Spacer(Modifier.height(20.dp))
            SurfaceCard {
                DetailRow(tr("When", "Bila"), dayLabel(t.date))
                if (t.source != null) { SheetHairline(); DetailRow(tr("Paid with", "Dibayar dengan"), t.source, logoFor = t.source) }
                if (t.origin != null && t.origin != "notif") {
                    SheetHairline()
                    DetailRow(tr("Added", "Ditambah"), when (t.origin) {
                        "manual" -> tr("By you", "Oleh anda"); "ocr" -> tr("From a receipt", "Dari resit"); else -> t.origin
                    })
                }
                t.note?.let { SheetHairline(); DetailRow(tr("Note", "Nota"), it) }
                SheetHairline()
                Text(if (editing) tr("Done editing", "Siap ubah") else tr("Edit name, amount, date or note", "Ubah nama, jumlah, tarikh atau nota"),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().clickable { editing = !editing }.padding(horizontal = 16.dp, vertical = 14.dp))
            }
            AnimatedVisibility(editing) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!t.isInstalment && !t.isSplit) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(name, { name = it.take(60) }, label = { Text(tr("Name", "Nama")) }, singleLine = true, modifier = Modifier.weight(1.6f))
                        OutlinedTextField(amountText, { v -> amountText = v.filter { it.isDigit() || it == '.' }.take(10) }, label = { Text("RM") },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    }
                    OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(tr("Date", "Tarikh") + ": ${dayLabel(date)}")
                    }
                    OutlinedTextField(noteText, { noteText = it.take(500) }, label = { Text(tr("Note", "Nota")) }, modifier = Modifier.fillMaxWidth())
                }
            }
            if (pickDate) {
                val zone = java.time.ZoneOffset.UTC
                val picker = rememberDatePickerState(
                    initialSelectedDateMillis = java.time.LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli(),
                    selectableDates = object : SelectableDates {
                        override fun isSelectableDate(utcTimeMillis: Long) =
                            !java.time.Instant.ofEpochMilli(utcTimeMillis).atZone(zone).toLocalDate().isAfter(today())
                    },
                )
                DatePickerDialog(
                    onDismissRequest = { pickDate = false },
                    confirmButton = { TextButton(onClick = {
                        picker.selectedDateMillis?.let { date = java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString() }
                        pickDate = false
                    }) { Text("OK") } },
                    dismissButton = { TextButton(onClick = { pickDate = false }) { Text(tr("Cancel", "Batal")) } },
                ) { DatePicker(picker) }
            }
            SectionHeader(tr("Category", "Kategori"))
            Text(when { cat == Categories.INCOME -> tr("Money in — counts as income", "Wang masuk — dikira pendapatan"); line != null -> tr("Counts toward $line", "Dikira dalam $line"); else -> tr("Tracked, not in budget", "Dijejak, luar bajet") },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            CategoryGrid(cat) { cat = it }
            if (!t.isIncome) {
                SectionHeader(tr("Paid with", "Dibayar dengan"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    paidWithOptions(t.source).forEach { m -> FilterChip(selected = paidWith == m, onClick = { paidWith = m }, label = { Text(m) }) }
                }
            }
            if (t.merchant != null) {
                Spacer(Modifier.height(16.dp))
                SurfaceCard(onClick = { always = !always }) { Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (t.category == Categories.UNVERIFIED) tr("Remember this person", "Ingat orang ini") else tr("Remember this shop", "Ingat kedai ini"), style = MaterialTheme.typography.bodyMedium)
                        Text(tr("Next time “${t.merchant}” goes to $cat automatically", "Lain kali “${t.merchant}” terus masuk $cat"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = always, onCheckedChange = { always = it })
                } }
            }
            val canPlan = !t.isIncome && t.amount > 0
            if (canPlan || t.raw != null) {
                SectionHeader(tr("More", "Lagi"))
                SurfaceCard {
                    val rows = mutableListOf<@Composable () -> Unit>()
                    if (canPlan && t.isInstalment && onOpenPlan != null) rows += { SettingsRow(Icons.Rounded.CalendarMonth,
                        tr("Part ${t.part} of ${t.parts}", "Ansuran ${t.part}/${t.parts}"), tr("See the whole plan", "Lihat pelan penuh"),
                        tint = androidx.compose.ui.graphics.Color(0xFF7C3AED), onClick = { onOpenPlan(t.planId!!); onDismiss() }) }
                    else if (canPlan && !t.isInstalment) rows += { SettingsRow(Icons.Rounded.CalendarMonth, tr("Pay in instalments", "Bayar ansuran"),
                        tr("Spread it over a few months", "Bahagi kepada beberapa bulan"), tint = androidx.compose.ui.graphics.Color(0xFF7C3AED), onClick = { splitting = true }) }
                    if (canPlan && !t.isInstalment && !t.isSplit) rows += { SettingsRow(Icons.Rounded.Groups, tr("Split bill", "Kongsi bil"),
                        tr("Only your share counts", "Hanya bahagian anda dikira"), tint = androidx.compose.ui.graphics.Color(0xFF0284C7), onClick = { splitBill = true }) }
                    if (canPlan && onTrackItem != null) rows += { SettingsRow(Icons.Rounded.Inventory2, tr("Track as item", "Jejak sebagai barang"),
                        tr("See its cost per day", "Lihat kos sehari"), tint = androidx.compose.ui.graphics.Color(0xFFD97706), onClick = { onTrackItem(t); onDismiss() }) }
                    if (t.raw != null) rows += {
                        SettingsRow(Icons.AutoMirrored.Rounded.Notes, if (showRaw) tr("Hide original notification", "Sembunyi notifikasi asal")
                            else tr("Original notification", "Notifikasi asal"), tint = androidx.compose.ui.graphics.Color(0xFF64748B), onClick = { showRaw = !showRaw })
                        AnimatedVisibility(showRaw) {
                            Text(t.raw, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small).padding(12.dp))
                        }
                    }
                    rows.forEachIndexed { k, r -> r(); if (k < rows.lastIndex) HorizontalDivider(Modifier.padding(start = 64.dp), color = LocalSemantic.current.hairline) }
                }
            }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        if (!confirmDelete) { confirmDelete = true; return@OutlinedButton }
                        busy = true
                        scope.launch {
                            try {
                                Graph.api.deleteTxn(t.id)
                                // Keep a hidden local copy so the same notification read again is recognised and skipped.
                                Graph.db.txns().markUploaded(t.id, t.category)
                                AppModel.changed(); close()
                            }
                            catch (e: Exception) { err = friendlyError(e) }
                            busy = false
                        }
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(52.dp),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                    if (confirmDelete) { Spacer(Modifier.width(6.dp)); Text(tr("Delete?", "Padam?")) }
                }
                Button(
                    enabled = !busy && newAmount != null && (cat != t.category || always || paidWith != t.source || nameChanged || amountChanged || dateChanged || noteChanged),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                val newSource = paidWith?.takeIf { it != t.source }
                                val local = if (t.pending) Graph.db.txns().pending(500).firstOrNull { it.id == t.id } else null
                                val newName = name.trim().takeIf { nameChanged }
                                val amt = newAmount?.takeIf { amountChanged }
                                val newNote = if (noteChanged) noteText.trim() else null
                                val newDate = date.takeIf { dateChanged }
                                if (local != null) Graph.db.txns().upsert(local.copy(category = cat, source = newSource ?: local.source,
                                    merchant = newName ?: local.merchant, amount = amt ?: local.amount, date = newDate ?: local.date,
                                    note = if (noteChanged) newNote?.ifEmpty { null } else local.note))
                                else Graph.api.updateTxn(t.id, category = cat, always = always, source = newSource, amount = amt, merchant = newName,
                                    note = newNote, date = newDate)
                                if (newSource != null) Graph.prefs.rememberPaidWith(newName ?: t.merchant, newSource)
                                val ruleName = newName ?: t.merchant
                                if (always && ruleName != null) {
                                    Graph.db.rules().upsert(RuleEntity(ruleName.lowercase().trim(), cat)); Graph.invalidateParser()
                                }
                                AppModel.changed(); close()
                            } catch (e: Exception) { err = friendlyError(e) }
                            busy = false
                        }
                    },
                    modifier = Modifier.weight(1f).height(52.dp),
                ) { Text(if (busy) tr("Saving…", "Menyimpan…") else tr("Save changes", "Simpan perubahan")) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (splitBill) SplitSheet(t, onDismiss = { splitBill = false; close() })
    if (splitting) SplitInstalmentsDialog(t, onDismiss = { splitting = false }, onDone = { splitting = false; close() })
}

/** Manual entry, mostly cash. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(onDismiss: () -> Unit, initialMethod: String = "Cash", onScan: (() -> Unit)? = null, onCamera: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(Categories.FOOD_MEALS) }
    var merchant by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(if (initialMethod == "QR") "MAE QR" else initialMethod) }
    var methodTouched by remember { mutableStateOf(false) }
    // Same shop as before? Start with what you paid with last time.
    LaunchedEffect(merchant) { if (!methodTouched) Graph.prefs.paidWithFor(merchant)?.let { method = it } }
    var daysAgo by remember { mutableLongStateOf(0L) }
    var refund by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val value = amount.toDoubleOrNull()
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Text(tr("Add payment", "Tambah bayaran"), style = MaterialTheme.typography.titleLarge)
            if (onScan != null || onCamera != null) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onCamera != null) Button(onClick = onCamera, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Receipt", "Resit"), maxLines = 1)
                }
                if (onScan != null) OutlinedButton(onClick = onScan, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.DocumentScanner, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Screenshot", "Tangkap layar"), maxLines = 1)
                }
            }
            Spacer(Modifier.height(16.dp))
            // Big centred amount — the one thing that matters.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("RM", style = Money.Large, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = amount,
                    onValueChange = { s ->
                        val clean = s.replace(',', '.').filter { it.isDigit() || it == '.' }
                        if (clean.count { it == '.' } <= 1 && (clean.substringAfter('.', "").length <= 2)) amount = clean
                    },
                    textStyle = Money.Hero.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Start),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.width(IntrinsicWidth(amount)).focusRequester(focus),
                    decorationBox = { inner ->
                        if (amount.isEmpty()) Text("0.00", style = Money.Hero, color = MaterialTheme.colorScheme.outline)
                        inner()
                    },
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(tr("Category", "Kategori"), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            CategoryGrid(category) { category = it }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(merchant, { merchant = it }, label = { Text(tr("Where", "Di mana")) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(note, { note = it }, label = { Text(tr("Note (optional)", "Nota (pilihan)")) }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium)
            Spacer(Modifier.height(12.dp))
            Text(tr("When", "Bila"), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0L to tr("Today", "Hari ini"), 1L to tr("Yesterday", "Semalam"), 2L to tr("2 days ago", "2 hari lepas")).forEach { (d, l) ->
                    FilterChip(selected = daysAgo == d, onClick = { daysAgo = d }, label = { Text(l) })
                }
            }
            Text(tr("Paid with", "Dibayar dengan"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                paidWithOptions(method).forEach { m ->
                    FilterChip(selected = method == m, onClick = { method = m; methodTouched = true }, label = { Text(m) })
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("This is a refund", "Ini bayaran balik"), style = MaterialTheme.typography.bodyLarge)
                    Text(tr("Money back — reduces spending", "Wang dipulangkan — kurangkan perbelanjaan"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = refund, onCheckedChange = { refund = it })
            }
            Spacer(Modifier.height(8.dp))
            Button(
                enabled = value != null && value > 0,
                onClick = {
                    val v = value ?: return@Button
                    scope.launch {
                        Graph.db.txns().upsert(
                            LocalTxn(
                                id = "manual-" + UUID.randomUUID(), date = today().minusDays(daysAgo).toString(),
                                amount = if (refund) -v else v, merchant = merchant.trim().ifEmpty { null },
                                category = category, source = method,
                                note = note.trim().ifEmpty { null }, origin = "manual",
                            )
                        )
                        Graph.prefs.rememberPaidWith(merchant, method)
                        UploadWorker.enqueue(Graph.app)
                        state.hide(); onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (value != null && value > 0) tr("Add ${rm(value)}", "Tambah ${rm(value)}") else tr("Enter an amount", "Masukkan jumlah")) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Grow the amount field with its content so "RM" stays snug against the number. */
private fun IntrinsicWidth(text: String) = (maxOf(text.length, 4) * 24 + 8).dp

/** Label on the left, value on the right — the payment sheet's details card. */
@Composable
private fun DetailRow(label: String, value: String, logoFor: String? = null) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp).weight(1f))
        if (logoFor != null) {
            val logo = remember(logoFor) { SourceIcons.icon(ctx, logoFor) }
            if (logo != null) {
                androidx.compose.foundation.Image(logo, null, Modifier.size(18.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp)))
                Spacer(Modifier.width(8.dp))
            }
        }
        Text(value, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, maxLines = 3,
            modifier = Modifier.weight(2f, fill = false))
    }
}

@Composable
private fun SheetHairline() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = LocalSemantic.current.hairline)
