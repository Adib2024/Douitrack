package my.douitrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.data.LocalTxn
import my.douitrack.parser.Categories
import my.douitrack.parser.NotificationParser
import my.douitrack.work.UploadWorker
import java.time.LocalDate
import java.util.UUID

/** Manual entry — mostly for cash. */
@Composable
fun AddScreen(modifier: Modifier, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(Categories.FOOD_MEALS) }
    var merchant by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("Cash") }
    var daysAgo by remember { mutableStateOf(0L) }
    var refund by remember { mutableStateOf(false) }
    val value = amount.replace(",", "").toDoubleOrNull()

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Add expense", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = amount, onValueChange = { amount = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
            label = { Text("Amount (RM)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        Picker("Category: $category", Categories.ALL, { it }, { category = it })
        OutlinedTextField(merchant, { merchant = it }, label = { Text("Merchant / where") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0L to "Today", 1L to "Yesterday", 2L to "2 days ago").forEach { (d, l) ->
                FilterChip(selected = daysAgo == d, onClick = { daysAgo = d }, label = { Text(l) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Cash", "Card", "Other").forEach { s ->
                FilterChip(selected = source == s, onClick = { source = s }, label = { Text(s) })
            }
            FilterChip(selected = refund, onClick = { refund = !refund }, label = { Text("Refund") })
        }
        Button(
            enabled = value != null && value > 0,
            onClick = {
                val v = value ?: return@Button
                scope.launch {
                    val date = LocalDate.now(NotificationParser.MY_ZONE).minusDays(daysAgo).toString()
                    Graph.db.txns().upsert(
                        LocalTxn(
                            id = "manual-" + UUID.randomUUID(), date = date, amount = if (refund) -v else v,
                            merchant = merchant.trim().ifEmpty { null }, category = category, source = source,
                            note = note.trim().ifEmpty { null }, origin = "manual",
                        )
                    )
                    UploadWorker.enqueue(Graph.app)
                    onSaved()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save ${value?.let { rm(it) } ?: ""}") }
    }
}
