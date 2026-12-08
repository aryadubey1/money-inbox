package tech.aryadubey.moneyinbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import tech.aryadubey.moneyinbox.net.Bill
import tech.aryadubey.moneyinbox.net.Txn

/** The amount typed so far ("1250.5") → what the sheet shows ("₹1,250.5"). */
fun typedAmount(s: String): String {
    if (s.isEmpty()) return "₹0"
    val int = s.substringBefore('.')
    val dec = if ('.' in s) "." + s.substringAfter('.') else ""
    return "₹" + Fmt.group(int.ifEmpty { "0" }) + dec
}

/** Keypad rules: up to 7 rupee digits, 2 paise digits, one dot, no leading zeros. */
fun keyPress(cur: String, key: Char): String = when (key) {
    '<' -> cur.dropLast(1)
    '.' -> if ('.' in cur) cur else (cur.ifEmpty { "0" } + ".")
    else -> when {
        '.' in cur -> if (cur.substringAfter('.').length >= 2) cur else cur + key
        cur == "0" -> key.toString()
        cur.length >= 7 -> cur
        else -> cur + key
    }
}

/** Most used first, then the server's order; [n] shown before "More". */
fun orderCategories(server: List<String>, use: Map<String, Int>): List<String> {
    val all = (server + use.keys).distinct()
    return all.sortedWith(compareByDescending<String> { use[it] ?: 0 }.thenBy { server.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } })
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = LocalLedger.current.ink, modifier = Modifier.padding(bottom = 14.dp))
}

@Composable
fun SpentReceivedToggle(credit: Boolean, onChange: (Boolean) -> Unit) {
    val l = LocalLedger.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, l.rules, RoundedCornerShape(12.dp)).padding(4.dp),
    ) {
        listOf(false to "Spent", true to "Received").forEach { (v, label) ->
            val on = credit == v
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (on) l.ink else Color.Transparent)
                    .clickable(role = Role.Tab) { onChange(v) }
                    .semantics { selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) l.bg else l.ink)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryChips(categories: List<String>, selected: String?, limit: Int?, onPick: (String?) -> Unit) {
    var more by rememberSaveable { mutableStateOf(false) }
    val shown = if (limit == null || more) categories else categories.take(limit)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { c -> LedgerChip(c, selected == c) { onPick(if (selected == c) null else c) } }
        // A picked category from "More" stays visible after collapsing.
        if (limit != null && !more && selected != null && selected !in shown) LedgerChip(selected, true) { onPick(null) }
        if (limit != null && categories.size > limit) LedgerChip(if (more) "Less" else "More", false) { more = !more }
    }
}

@Composable
fun CashSheetContent(
    categories: List<String>,
    onSave: (amount: Double, credit: Boolean, category: String?, note: String?) -> Unit,
    initialAmount: String = "",
    initialCategory: String? = null,
    initialCredit: Boolean = false,
) {
    val l = LocalLedger.current
    var amount by rememberSaveable { mutableStateOf(initialAmount) }
    var credit by rememberSaveable { mutableStateOf(initialCredit) }
    var category by rememberSaveable { mutableStateOf(initialCategory) }
    var note by rememberSaveable { mutableStateOf("") }
    val value = amount.toDoubleOrNull() ?: 0.0

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 16.dp).navigationBarsPadding()) {
        SpentReceivedToggle(credit) { credit = it }
        Spacer(Modifier.height(18.dp))
        Text(
            typedAmount(amount),
            style = MaterialTheme.typography.displayMedium,
            color = if (amount.isEmpty()) l.inkSoft else if (credit) l.moneyIn else l.ink,
            modifier = Modifier.semantics {
                contentDescription = "Amount ${typedAmount(amount)}"
                liveRegion = LiveRegionMode.Polite
            },
        )
        Rule(Modifier.padding(top = 6.dp, bottom = 16.dp), strong = true)
        CategoryChips(categories, category, limit = 6) { category = it }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            note, { note = it.take(80) },
            placeholder = { Text("Note (optional)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.height(12.dp))
        Keypad { amount = keyPress(amount, it) }
        Spacer(Modifier.height(12.dp))
        KhataButton(
            if (value > 0) "Save ${Fmt.inr(value)}" else "Save",
            onClick = { onSave(value, credit, category, note.trim().ifEmpty { null }) },
            enabled = value > 0,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Keypad(onKey: (Char) -> Unit) {
    val l = LocalLedger.current
    val rows = listOf("123", "456", "789", ".0<")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                r.forEach { k ->
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(l.bg)
                            .clickable(role = Role.Button) { onKey(k) }
                            .semantics { contentDescription = when (k) { '<' -> "Delete"; '.' -> "Decimal point"; else -> k.toString() } },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (k == '<') Icon(LedgerIcons.Backspace, null, tint = l.ink, modifier = Modifier.size(24.dp))
                        else Text(k.toString(), style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = TNUM), color = l.ink)
                    }
                }
            }
        }
    }
}

@Composable
fun CategorySheetContent(t: Txn, categories: List<String>, onSave: (String, String?) -> Unit, initial: String? = null) {
    val l = LocalLedger.current
    var category by rememberSaveable { mutableStateOf(initial ?: t.category) }
    var note by rememberSaveable { mutableStateOf(t.note ?: "") }
    val at = Fmt.parseTs(t.ts)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 16.dp).navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(t.merchant ?: t.note ?: "Unknown", style = MaterialTheme.typography.titleLarge, color = l.ink)
                Hint(listOfNotNull(t.account, at?.let { Fmt.dayLabel(it.toLocalDate(), java.time.LocalDate.now(it.zone)) + " " + Fmt.time(it) }).joinToString(" · "))
            }
            Amount(t.amount, credit = t.direction == "credit", style = MaterialTheme.typography.titleLarge, weight = FontWeight.SemiBold)
        }
        Rule(Modifier.padding(vertical = 16.dp))
        Text("Category", style = MaterialTheme.typography.titleSmall, color = l.inkSoft, modifier = Modifier.padding(bottom = 6.dp))
        CategoryChips(categories, category, limit = null) { category = it }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            note, { note = it.take(80) },
            placeholder = { Text("Note (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.height(16.dp))
        KhataButton("Save", onClick = { category?.let { onSave(it, note.trim().ifEmpty { null }) } }, enabled = category != null, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun BillsSheetContent(bills: List<Bill>) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp).navigationBarsPadding()) {
        Box(Modifier.padding(horizontal = Gutter)) { SheetTitle("Bills") }
        Rule()
        if (bills.isEmpty()) Hint("No bills coming up.", Modifier.padding(Gutter))
        bills.sortedBy { it.daysLeft ?: Int.MAX_VALUE }.forEach { BillLine(it, label = null, onClick = null) }
    }
}
