package tech.aryadubey.moneyinbox.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.aryadubey.moneyinbox.data.AppDb
import tech.aryadubey.moneyinbox.data.Prefs
import tech.aryadubey.moneyinbox.net.Api
import tech.aryadubey.moneyinbox.net.Txn
import tech.aryadubey.moneyinbox.sync.ImportWorker
import tech.aryadubey.moneyinbox.sync.Sync
import java.time.LocalDate

fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

fun hasNotifAccess(ctx: Context) = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)

fun batteryOk(ctx: Context) = ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}

fun Context.openAppInfo() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
fun Context.openNotifAccess() = open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
fun Context.openBattery() = open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))

object Lock {
    fun authenticate(activity: FragmentActivity, title: String, onResult: (Boolean) -> Unit) {
        val prompt = BiometricPrompt(
            activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true)
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false)
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build(),
        )
    }
}

private sealed interface Sheet {
    data object Cash : Sheet
    data class Category(val t: Txn) : Sheet
    data object Bills : Sheet
}

@Composable
fun App(cashRequests: Int, onCashConsumed: () -> Unit, onLockChanged: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.get(ctx) }
    val nav = rememberNavController()
    NavHost(nav, startDestination = if (prefs.onboarded) "home" else "welcome") {
        composable("welcome") { WelcomeRoute(nav) }
        composable("home") { HomeRoute(nav, cashRequests, onCashConsumed) }
        composable("settings") { SettingsRoute(nav, onLockChanged) }
        composable("notif") { NotifRoute(nav) }
    }
}

@Composable
private fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    return tick
}

@Composable
private fun WelcomeRoute(nav: NavController) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.get(ctx) }
    val tick = rememberResumeTick()
    var smsAsked by remember { mutableIntStateOf(0) }
    val sms = remember(tick, smsAsked) { granted(ctx, Manifest.permission.RECEIVE_SMS) }
    val notif = remember(tick) { hasNotifAccess(ctx) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { smsAsked++ }
    FirstRunContent(
        sms = sms, notif = notif, configured = remember(tick) { prefs.configured },
        onSms = { launcher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)) },
        onNotif = { nav.navigate("notif") },
        onServer = { nav.navigate("settings") },
        onStart = {
            prefs.onboarded = true
            nav.navigate("home") { popUpTo("welcome") { inclusive = true } }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeRoute(nav: NavController, cashRequests: Int, onCashConsumed: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.get(ctx) }
    val db = remember { AppDb.get(ctx) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val tick = rememberResumeTick()
    LaunchedEffect(tick) { Sync.load(ctx); Sync.refresh(ctx) }

    val summary by Sync.summary.collectAsState()
    val state by Sync.state.collectAsState()
    val unsent by db.entries().unsent().collectAsState(initial = emptyList())
    val outbox by db.outbox().all().collectAsState(initial = emptyList())
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }

    val pendingCats = outbox.filter { it.kind == "category" }.mapNotNull { it.target }.toSet()
    val today = LocalDate.now()
    val lines = buildLines(summary, unsent, outbox)
    val lastSync = prefs.lastSync
    val ui = HomeUi(
        summary = summary,
        lines = lines,
        review = summary?.review.orEmpty().filter { it.key !in pendingCats },
        syncLabel = when {
            lastSync == 0L -> if (prefs.configured) "not synced yet" else "not connected"
            state.offline -> "offline · " + Fmt.ago(lastSync, now)
            state.refreshing -> "syncing…"
            else -> "synced " + Fmt.ago(lastSync, now)
        },
        offline = state.offline,
        needsSetup = !prefs.configured,
        authError = state.authError || prefs.authError,
        today = today,
        unsentToday = lines.filter { it.unsent && !it.credit && it.date == today }.sumOf { it.amount },
    )

    var sheet by remember { mutableStateOf<Sheet?>(null) }
    LaunchedEffect(cashRequests) { if (cashRequests > 0) { sheet = Sheet.Cash; onCashConsumed() } }

    HomeContent(
        ui, snack,
        onSettings = { nav.navigate("settings") },
        onCash = { sheet = Sheet.Cash },
        onReview = { sheet = Sheet.Category(it) },
        onBills = { sheet = Sheet.Bills },
        onRefresh = { Sync.syncNow(ctx); scope.launch { Sync.refresh(ctx) } },
    )

    val current = sheet
    if (current != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val l = LocalLedger.current
        ModalBottomSheet(onDismissRequest = { sheet = null }, sheetState = sheetState, containerColor = l.surface, contentColor = l.ink) {
            val cats = orderCategories(summary?.categories.orEmpty(), prefs.categoryUse)
            when (current) {
                Sheet.Cash -> CashSheetContent(cats.ifEmpty { listOf("food", "travel", "shopping", "bills", "health", "other") }, onSave = { amount, credit, cat, note ->
                    scope.launch {
                        val id = Sync.addCash(ctx, amount, credit, cat, note, System.currentTimeMillis())
                        sheetState.hide(); sheet = null
                        val r = snack.showSnackbar("Saved ${Fmt.inr(amount)} cash", actionLabel = "Undo", duration = SnackbarDuration.Short)
                        if (r == SnackbarResult.ActionPerformed && !Sync.undo(ctx, id)) snack.showSnackbar("Already sent, so it can't be undone here")
                    }
                })
                is Sheet.Category -> CategorySheetContent(current.t, cats, onSave = { cat, note ->
                    scope.launch {
                        current.t.key?.let { Sync.setCategory(ctx, it, cat, note) }
                        sheetState.hide(); sheet = null
                        snack.showSnackbar("Saved as $cat")
                    }
                })
                Sheet.Bills -> BillsSheetContent(summary?.bills.orEmpty())
            }
        }
    }
}

@Composable
private fun SettingsRoute(nav: NavController, onLockChanged: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.get(ctx) }
    val scope = rememberCoroutineScope()
    val tick = rememberResumeTick()
    var msg by remember { mutableStateOf<String?>(null) }
    var lock by remember { mutableStateOf(prefs.lockEnabled) }
    var confirmClear by remember { mutableStateOf(false) }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { !it }) ctx.openAppInfo()
    }
    val health = remember(tick, msg) {
        Health(
            sms = granted(ctx, Manifest.permission.RECEIVE_SMS) && granted(ctx, Manifest.permission.READ_SMS),
            notif = hasNotifAccess(ctx), battery = batteryOk(ctx),
            lastCaught = prefs.lastCaught, lastSync = prefs.lastSync, now = System.currentTimeMillis(),
        )
    }
    val infos by remember { WorkManager.getInstance(ctx).getWorkInfosForUniqueWorkFlow(Sync.IMPORT) }.collectAsState(initial = emptyList())
    val import = importUi(infos.lastOrNull())

    fun save(u: String, t: String) {
        prefs.serverUrl = u; prefs.token = t; prefs.authError = false
        scope.launch { AppDb.get(ctx).entries().retryAuthErrors(); AppDb.get(ctx).outbox().requeue(); Sync.syncNow(ctx) }
    }

    SettingsContent(
        health = health, url = prefs.serverUrl, token = prefs.token, blocked = prefs.blockedSenders, lock = lock,
        message = msg, import = import,
        a = SettingsActions(
            back = { nav.popBackStack() },
            openSmsPermission = { smsLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)) },
            openNotifAccess = { ctx.openNotifAccess() },
            openBattery = { ctx.openBattery() },
            openAppInfo = { ctx.openAppInfo() },
            saveServer = { u, t -> save(u, t); msg = "Saved" },
            testConnection = { u, t ->
                save(u, t); msg = "Testing…"
                scope.launch {
                    val err = withContext(Dispatchers.IO) { Api.health(prefs.serverUrl, prefs.token) }
                    msg = err ?: "Connected"
                    if (err == null) Sync.refresh(ctx)
                }
            },
            syncNow = { Sync.syncNow(ctx); msg = "Syncing in the background" },
            importYear = {
                if (!granted(ctx, Manifest.permission.READ_SMS)) smsLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
                else Sync.importYear(ctx)
            },
            openNotifSetup = { nav.navigate("notif") },
            saveBlocked = { prefs.blockedSenders = it },
            setLock = { want ->
                val act = ctx as? FragmentActivity
                if (act == null) { prefs.lockEnabled = want; lock = want; onLockChanged(want) }
                else Lock.authenticate(act, if (want) "Turn on lock" else "Turn off lock") { ok ->
                    if (ok) { prefs.lockEnabled = want; lock = want; onLockChanged(want) }
                }
            },
            clearLocal = { confirmClear = true },
        ),
    )
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear history on this phone?") },
        text = { Text("Removes the local list and the saved summary. Anything not sent yet stays queued. Your server's ledger is not touched.") },
        confirmButton = {
            TextButton(onClick = {
                scope.launch { AppDb.get(ctx).entries().clear(); Sync.clearCache(ctx) }
                confirmClear = false; msg = "History cleared"
            }) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

fun importUi(w: WorkInfo?): ImportUi {
    if (w == null) return ImportUi()
    val p = if (w.state.isFinished) w.outputData else w.progress
    val phase = p.getString(ImportWorker.PHASE)
    val done = p.getInt(ImportWorker.DONE, 0)
    val total = p.getInt(ImportWorker.TOTAL, 0)
    val kept = p.getInt(ImportWorker.KEPT, 0)
    return when (w.state) {
        WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> when (phase) {
            "reading" -> ImportUi(true, "Reading $done of $total messages · $kept kept", if (total > 0) done / total.toFloat() else null)
            "sending" -> ImportUi(true, "Sending $done of $total", if (total > 0) done / total.toFloat() else null)
            else -> ImportUi(true, if (w.state == WorkInfo.State.ENQUEUED && w.runAttemptCount > 0) "Waiting for the server, will retry" else "Starting…", null)
        }
        WorkInfo.State.SUCCEEDED -> ImportUi(false, "Done: $kept bank messages from the past year", null)
        WorkInfo.State.FAILED -> ImportUi(false, if (phase == "auth") "The server rejected the token" else "SMS access is needed to import", null)
        WorkInfo.State.CANCELLED -> ImportUi(false, "Import stopped", null)
    }
}

/** Launcher apps; likely money apps first, none ticked by default. */
fun launcherApps(ctx: Context): List<AppChoice> {
    val pm = ctx.packageManager
    val money = Regex("""bank|pay|upi|card|wallet|money|credit|loan|financ|cred|kotak|sbi|yono|axis|hdfc|icici|federal|onecard|kreditbee|kissht|bhim|paytm|phonepe""", RegexOption.IGNORE_CASE)
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        .filter { it.first != ctx.packageName }
        .distinctBy { it.first }
        .map { (pkg, label) -> AppChoice(pkg, label, money.containsMatchIn(pkg) || money.containsMatchIn(label)) }
        .sortedWith(compareByDescending<AppChoice> { it.likelyMoney }.thenBy { it.label.lowercase() })
}

@Composable
private fun NotifRoute(nav: NavController) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.get(ctx) }
    val tick = rememberResumeTick()
    val apps by produceState(emptyList<AppChoice>()) { value = withContext(Dispatchers.IO) { launcherApps(ctx) } }
    var picked by remember { mutableStateOf(prefs.notifApps) }
    NotifSetupContent(
        access = remember(tick) { hasNotifAccess(ctx) },
        banks = prefs.bankNames, apps = apps, picked = picked,
        onBack = { nav.popBackStack() },
        onOpenAccess = { ctx.openNotifAccess() },
        onOpenAppInfo = { ctx.openAppInfo() },
        onBanks = { prefs.bankNames = it },
        onToggleApp = { pkg, on ->
            picked = if (on) picked + pkg else picked - pkg
            prefs.notifApps = picked
        },
    )
}
