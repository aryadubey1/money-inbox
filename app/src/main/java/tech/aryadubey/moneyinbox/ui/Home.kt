package tech.aryadubey.moneyinbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import tech.aryadubey.moneyinbox.data.Entry
import tech.aryadubey.moneyinbox.data.OutboxItem
import tech.aryadubey.moneyinbox.data.Status
import tech.aryadubey.moneyinbox.net.Bill
import tech.aryadubey.moneyinbox.net.DaySpend
import tech.aryadubey.moneyinbox.net.Summary
import tech.aryadubey.moneyinbox.net.Txn
import tech.aryadubey.moneyinbox.sms.SmsFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** One row in the day-by-day ledger. */
data class LineItem(
    val key: String,
    val title: String,
    val sub: String,
    val amount: Double,
    val credit: Boolean,
    val unsent: Boolean,
    val at: ZonedDateTime,
) {
    val date: LocalDate get() = at.toLocalDate()
}

data class HomeUi(
    val summary: Summary?,
    val lines: List<LineItem>,
    val review: List<Txn>,
    val syncLabel: String,
    val offline: Boolean = false,
    val needsSetup: Boolean = false,
    val authError: Boolean = false,
    val today: LocalDate,
    /** Cash and alerts not on the server yet; the summary doesn't know them. */
    val unsentToday: Double = 0.0,
)

private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

/** Summary rows are the truth; local rows only fill in what isn't sent yet. */
fun buildLines(summary: Summary?, unsent: List<Entry>, outbox: List<OutboxItem>, zone: ZoneId = ZoneId.systemDefault()): List<LineItem> {
    val out = ArrayList<LineItem>()
    summary?.recent?.forEachIndexed { i, t ->
        val at = Fmt.parseTs(t.ts, zone) ?: return@forEachIndexed
        val cash = t.channel == "cash" || t.account.equals("cash", ignoreCase = true)
        out += LineItem(
            key = "s-" + (t.key ?: "$i"),
            title = t.merchant ?: t.note?.let(::cap) ?: if (cash) "Cash" else "Bank",
            sub = listOfNotNull(t.category ?: "no category", if (cash) "cash" else t.account).joinToString(" · "),
            amount = t.amount, credit = t.direction == "credit", unsent = false, at = at,
        )
    }
    outbox.filter { it.kind == "cash" && it.amount != null }.forEach { o ->
        out += LineItem(
            key = "o-" + o.id,
            title = o.note?.let(::cap) ?: "Cash",
            sub = listOfNotNull(o.category ?: "no category", "cash").joinToString(" · "),
            amount = o.amount!!, credit = o.direction == "credit", unsent = true,
            at = Instant.ofEpochMilli(o.createdAt).atZone(zone),
        )
    }
    unsent.filter { it.status != Status.SYNCED && it.amount != null }.forEach { e ->
        out += LineItem(
            key = "e-" + e.id,
            title = e.merchant ?: SmsFilter.normalizeSender(e.sender),
            sub = if (e.channel == "notif") "bank notification" else "bank SMS",
            amount = e.amount!!, credit = e.direction == "credit", unsent = true,
            at = Instant.ofEpochMilli(e.receivedAt).atZone(zone),
        )
    }
    return out.sortedByDescending { it.at }
}

@Composable
fun HomeContent(
    ui: HomeUi,
    snack: SnackbarHostState = remember { SnackbarHostState() },
    onSettings: () -> Unit = {},
    onCash: () -> Unit = {},
    onReview: (Txn) -> Unit = {},
    onBills: () -> Unit = {},
    onRefresh: () -> Unit = {},
) {
    val l = LocalLedger.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val selDate = selected?.let { LocalDate.parse(it) }
    val reduce = LocalReduceMotion.current
    val s = ui.summary
    val empty = s == null && ui.lines.isEmpty()

    Scaffold(
        containerColor = l.bg,
        snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = {
            KhataButton("Cash", onCash, icon = Icons.Rounded.Add, modifier = Modifier.semantics { contentDescription = "Add cash" })
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 96.dp)) {
            item(key = "top") { TopLine(ui, onSettings, onRefresh) }

            if (ui.needsSetup || ui.authError) item(key = "banner") {
                LedgerLine(onClick = onSettings, clickLabel = "Open settings", margin = false, amount = {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = l.inkSoft)
                }) {
                    Icon(Icons.Rounded.Warning, null, tint = l.warn, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(if (ui.authError) "The server rejected the token" else "Connect your server", style = MaterialTheme.typography.titleSmall, color = l.ink)
                        Hint(if (ui.authError) "Check the token in Settings. Nothing is lost; it all waits on the phone." else "Add the server URL and token in Settings. Alerts wait on the phone until then.")
                    }
                }
            }

            if (empty) {
                item(key = "empty") { EmptyState() }
                return@LazyColumn
            }

            item(key = "today") {
                val isToday = selDate == null || selDate == ui.today
                val value = if (isToday) (s?.today ?: 0.0) + ui.unsentToday
                else s?.week?.firstOrNull { it.date == selected }?.spent ?: 0.0
                val label = if (isToday) "Today" else Fmt.dayLabel(selDate!!, ui.today)
                Column(Modifier.padding(horizontal = Gutter).padding(top = 8.dp)) {
                    Text(label, style = MaterialTheme.typography.titleMedium, color = l.inkSoft)
                    RollingText(Fmt.inr(value), MaterialTheme.typography.displayLarge, l.ink, contentDescription = "$label, spent ${Fmt.inr(value)}")
                }
            }

            if (s != null && s.week.isNotEmpty()) item(key = "week") {
                WeekBars(s.week, selDate ?: ui.today, ui.today) { d -> selected = if (d == ui.today) null else d.toString() }
            }

            if (s != null) item(key = "month") { MonthLine(s) }

            item(key = "r1") { Spacer(Modifier.height(20.dp)); Rule() }

            s?.balance?.let { b ->
                item(key = "balance") {
                    LedgerLine(amount = { Amount(b.amount, weight = FontWeight.SemiBold) }) {
                        Column {
                            Text("In bank", style = MaterialTheme.typography.labelMedium, color = l.inkSoft)
                            Text(listOfNotNull(b.account, if (b.estimated) "estimated" else null).joinToString(" · ").ifEmpty { "Balance" },
                                style = MaterialTheme.typography.bodyLarge, color = l.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            s?.bills?.minByOrNull { it.daysLeft ?: Int.MAX_VALUE }?.let { b ->
                item(key = "bill") { BillLine(b, label = "Next bill", onClick = onBills) }
            }

            if (ui.review.isNotEmpty()) {
                item(key = "review-h") { SectionTitle("Needs a category (${ui.review.size})") }
                item(key = "review-r") { Rule() }
                items(ui.review, key = { "r-" + (it.key ?: it.hashCode().toString()) }) { t ->
                    val at = Fmt.parseTs(t.ts)
                    LedgerLine(
                        modifier = if (reduce) Modifier else Modifier.animateItem(),
                        onClick = { onReview(t) }, clickLabel = "Choose a category",
                        amount = { Amount(t.amount, credit = t.direction == "credit") },
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.merchant ?: t.note?.let(::cap) ?: "Unknown", style = MaterialTheme.typography.bodyLarge, color = l.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Hint(at?.let { (Fmt.dayLabel(it.toLocalDate(), ui.today) + " " + Fmt.time(it)).lowercase().replaceFirstChar { c -> c.uppercase() } } ?: "")
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = l.inkSoft)
                    }
                }
            }

            val lines = if (selDate != null) ui.lines.filter { it.date == selDate } else ui.lines
            val days = lines.groupBy { it.date }
            if (days.isEmpty()) item(key = "noday") {
                Hint("Nothing on this day.", Modifier.padding(Gutter))
            }
            days.forEach { (day, rows) ->
                item(key = "d-$day") {
                    Spacer(Modifier.height(20.dp))
                    Rule()
                    LedgerLine(
                        modifier = Modifier.background(l.surface),
                        amount = { Amount(rows.filter { !it.credit }.sumOf { it.amount }, weight = FontWeight.Bold) },
                    ) {
                        Text(Fmt.dayLabel(day, ui.today), style = MaterialTheme.typography.titleSmall, color = l.ink)
                    }
                }
                items(rows, key = { it.key }) { r -> TxnLine(r, if (reduce) Modifier else Modifier.animateItem()) }
            }
        }
    }
}

@Composable
private fun TopLine(ui: HomeUi, onSettings: () -> Unit, onRefresh: () -> Unit) {
    val l = LocalLedger.current
    // At large font sizes the sync line moves under the title instead of squeezing it.
    val stacked = LocalDensity.current.fontScale > 1.3f
    val sync = @Composable {
        Row(
            Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Refresh", onClick = onRefresh).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (ui.offline) {
                Icon(LedgerIcons.Offline, null, tint = l.warn, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(ui.syncLabel, style = MaterialTheme.typography.bodySmall, color = if (ui.offline) l.warn else l.inkSoft)
        }
    }
    Column {
        Row(Modifier.fillMaxWidth().padding(start = Gutter, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(LedgerIcons.Khata, null, tint = l.red, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text("Money Inbox", style = MaterialTheme.typography.titleMedium, color = l.ink, modifier = Modifier.weight(1f))
            if (!stacked) sync()
            IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = l.ink)
            }
        }
        if (stacked) Box(Modifier.padding(start = Gutter - 8.dp)) { sync() }
    }
}

@Composable
private fun WeekBars(week: List<DaySpend>, selected: LocalDate, today: LocalDate, onSelect: (LocalDate) -> Unit) {
    val l = LocalLedger.current
    val max = (week.maxOfOrNull { it.spent } ?: 0.0).coerceAtLeast(1.0)
    Row(Modifier.fillMaxWidth().padding(horizontal = Gutter - 6.dp).padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        week.forEach { d ->
            val date = runCatching { LocalDate.parse(d.date) }.getOrNull() ?: return@forEach
            val isSel = date == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = "Show this day") { onSelect(date) }
                    .semantics {
                        this.selected = isSel
                        contentDescription = "${Fmt.weekdayLong(date)}, spent ${Fmt.inr(d.spent)}"
                    }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(64.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    val frac = (d.spent / max).toFloat()
                    Box(
                        Modifier
                            .width(18.dp)
                            .fillMaxHeight(if (d.spent <= 0) .04f else frac.coerceIn(.06f, 1f))
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(
                                when {
                                    d.spent <= 0 -> l.rules
                                    isSel -> l.ink
                                    else -> l.inkSoft.copy(alpha = .38f)
                                },
                            ),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    Fmt.weekdayLetter(date),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSel) l.ink else l.inkSoft,
                    fontWeight = if (isSel || date == today) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun MonthLine(s: Summary) {
    val l = LocalLedger.current
    val m = s.month
    val text = buildAnnotatedString {
        append("This month ")
        withStyle(SpanStyle(color = l.ink, fontWeight = FontWeight.SemiBold, fontFeatureSettings = TNUM)) { append(Fmt.inr(m.spent)) }
        m.lastMonthSameDays?.let { last ->
            val diff = last - m.spent
            if (kotlin.math.abs(diff) >= 1) {
                append(" · ")
                withStyle(SpanStyle(fontFeatureSettings = TNUM)) { append(Fmt.inr(kotlin.math.abs(diff))) }
                append(if (diff > 0) " less than last month by now" else " more than last month by now")
            } else {
                append(" · same as last month by now")
            }
        }
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = l.inkSoft, modifier = Modifier.padding(horizontal = Gutter).padding(top = 14.dp))
}

@Composable
fun BillLine(b: Bill, label: String?, onClick: (() -> Unit)?) {
    val l = LocalLedger.current
    LedgerLine(onClick = onClick, clickLabel = "See all bills", amount = { b.amount?.let { Amount(it, weight = FontWeight.SemiBold) } }) {
        Column(Modifier.weight(1f)) {
            if (label != null) Text(label, style = MaterialTheme.typography.labelMedium, color = l.inkSoft)
            Text(listOfNotNull(b.name, Fmt.dueWords(b.daysLeft)).joinToString(" · "), style = MaterialTheme.typography.bodyLarge, color = l.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Fmt.coveredWords(b.covered)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (b.covered == true) l.moneyIn else l.warn, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun TxnLine(r: LineItem, modifier: Modifier) {
    val l = LocalLedger.current
    LedgerLine(modifier = modifier, amount = { Amount(r.amount, credit = r.credit) }) {
        Column(Modifier.weight(1f)) {
            Text(r.title, style = MaterialTheme.typography.bodyLarge, color = l.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (r.unsent) {
                    Icon(LedgerIcons.Clock, contentDescription = "Not sent yet", tint = l.warn, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(5.dp))
                }
                Hint(r.sub + " · " + Fmt.time(r.at))
            }
        }
    }
}

@Composable
private fun EmptyState() {
    val l = LocalLedger.current
    Column(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 56.dp)) {
        Icon(LedgerIcons.Khata, null, tint = l.red, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(18.dp))
        Text("A clean page", style = MaterialTheme.typography.headlineSmall, color = l.ink)
        Spacer(Modifier.height(8.dp))
        Text(
            "Bank alerts land here as they arrive. Cash you add with the button below shows up straight away, even offline.",
            style = MaterialTheme.typography.bodyLarge, color = l.inkSoft,
        )
        Spacer(Modifier.height(20.dp))
        repeat(4) { Rule(Modifier.padding(vertical = 14.dp)) }
    }
}
