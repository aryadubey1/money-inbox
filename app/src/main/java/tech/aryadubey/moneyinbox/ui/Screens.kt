package tech.aryadubey.moneyinbox.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.aryadubey.moneyinbox.data.AppDb
import tech.aryadubey.moneyinbox.data.Entry
import tech.aryadubey.moneyinbox.data.Prefs
import tech.aryadubey.moneyinbox.data.Status
import tech.aryadubey.moneyinbox.net.Api
import tech.aryadubey.moneyinbox.sms.Ingest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun granted(ctx: Context, p: String) =
    ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

private fun money(v: Double) = "₹" + String.format(Locale.US, "%,.2f", v)

private fun startOfToday(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

@Composable
fun App() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "home") {
        composable("home") { HomeScreen(nav) }
        composable("settings") { SettingsScreen(nav) }
        composable("permissions") { PermissionScreen(nav) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: NavController) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).entries() }
    val since = remember { startOfToday() }
    val items by dao.recent().collectAsState(initial = emptyList())
    val pending by dao.pendingCount().collectAsState(initial = 0)
    val spend by dao.spendSince(since).collectAsState(initial = 0.0)
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val prefs = remember { Prefs.get(ctx) }
    val hasSms = granted(ctx, Manifest.permission.RECEIVE_SMS)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Money Inbox") },
                actions = { TextButton(onClick = { nav.navigate("settings") }) { Text("Settings") } },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!hasSms) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("SMS access needed", fontWeight = FontWeight.Bold)
                        Text("Grant it so bank alerts are picked up automatically.")
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { nav.navigate("permissions") }) { Text("Continue") }
                    }
                }
            }
            if (!prefs.configured || prefs.authError) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(if (prefs.authError) "⚠️ Server rejected the token" else "Server not set up", fontWeight = FontWeight.Bold)
                        Text("Add the server URL and token in Settings.")
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Spent today", style = MaterialTheme.typography.labelMedium)
                            Text(money(spend), style = MaterialTheme.typography.headlineMedium)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Pending", style = MaterialTheme.typography.labelMedium)
                            Text("$pending", style = MaterialTheme.typography.headlineMedium)
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        Ingest.enqueue(ctx)
                        scope.launch { snack.showSnackbar("Sync started") }
                    }) { Text("Sync now") }
                    OutlinedButton(onClick = {
                        if (!granted(ctx, Manifest.permission.READ_SMS)) nav.navigate("permissions")
                        else scope.launch {
                            val n = Ingest.importDays(ctx, 30)
                            snack.showSnackbar("Queued $n bank SMS from the last 30 days")
                        }
                    }) { Text("Import last 30 days") }
                }
            }
            if (items.isEmpty()) item {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    Text("No bank SMS yet. New ones show up here as they arrive.")
                }
            }
            items(items, key = { it.id }) { EntryRow(it); HorizontalDivider() }
        }
    }
}

@Composable
private fun EntryRow(e: Entry) {
    val fmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }
    val sign = if (e.direction == "credit") "+" else "−"
    val icon = when (e.status) {
        Status.SYNCED -> "✅"
        Status.PENDING -> "⏳"
        else -> "⚠️"
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(e.merchant ?: e.sender, fontWeight = FontWeight.SemiBold)
            Text(
                listOfNotNull(e.account, fmt.format(Date(e.receivedAt))).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
            AssistChip(onClick = {}, label = { Text(e.category ?: "❓") })
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                e.amount?.let { sign + money(it) } ?: "—",
                color = if (e.direction == "credit") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            Text(icon)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(nav: NavController) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.get(ctx) }
    val dao = remember { AppDb.get(ctx).entries() }
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(prefs.serverUrl) }
    var token by remember { mutableStateOf(prefs.token) }
    var allow by remember { mutableStateOf(prefs.allowList.joinToString("\n")) }
    var msg by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    fun save() {
        prefs.serverUrl = url
        prefs.token = token
        prefs.allowList = allow.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        prefs.authError = false
        scope.launch { dao.retryAuthErrors(); Ingest.enqueue(ctx) }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Settings") },
            navigationIcon = { TextButton(onClick = { nav.popBackStack() }) { Text("Back") } },
        )
    }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(url, { url = it }, label = { Text("Server URL") }, placeholder = { Text("https://example.com") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(token, { token = it }, label = { Text("Token") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { save(); msg = "Saved" }) { Text("Save") }
                OutlinedButton(onClick = {
                    save(); msg = "Testing…"
                    scope.launch {
                        val err = withContext(Dispatchers.IO) { Api.health(prefs.serverUrl, prefs.token) }
                        msg = err?.let { "❌ $it" } ?: "✅ Connected"
                    }
                }) { Text("Test connection") }
            }
            msg?.let { Text(it) }
            HorizontalDivider()
            Text("Bank senders (one per line)", fontWeight = FontWeight.Bold)
            Text("Only SMS from these senders are read. OTP messages are always dropped on the phone.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(allow, { allow = it }, modifier = Modifier.fillMaxWidth(), minLines = 6)
            HorizontalDivider()
            OutlinedButton(onClick = { confirmClear = true }) { Text("Clear local history") }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear local history?") },
        text = { Text("Deletes the SMS list on this phone. Your server ledger is not touched.") },
        confirmButton = {
            TextButton(onClick = { scope.launch { dao.clear() }; confirmClear = false; msg = "History cleared" }) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionScreen(nav: NavController) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        nav.popBackStack()
    }
    Scaffold(topBar = { TopAppBar(title = { Text("SMS access") }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Why Money Inbox needs SMS access", style = MaterialTheme.typography.titleLarge)
            Text("• Receive SMS: to catch new bank alerts (UPI, card, account) the moment they arrive.")
            Text("• Read SMS: only for the one-time \"Import last 30 days\" backfill.")
            Text("What stays private:", fontWeight = FontWeight.Bold)
            Text("• Only senders on your bank list are looked at. Everything else is ignored.")
            Text("• OTPs, PINs and verification codes are dropped on the phone and never stored or sent.")
            Text("• Kept bank alerts go only to the server you set in Settings. No analytics, no ads, no trackers.")
            Button(onClick = {
                launcher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
            }) { Text("Allow SMS access") }
            TextButton(onClick = { nav.popBackStack() }) { Text("Not now") }
        }
    }
}
