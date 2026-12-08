package tech.aryadubey.moneyinbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Rule
import java.util.TimeZone
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tech.aryadubey.moneyinbox.data.OutboxItem
import tech.aryadubey.moneyinbox.net.Balance
import tech.aryadubey.moneyinbox.net.Bill
import tech.aryadubey.moneyinbox.net.CategorySpend
import tech.aryadubey.moneyinbox.net.DaySpend
import tech.aryadubey.moneyinbox.net.Month
import tech.aryadubey.moneyinbox.net.Summary
import tech.aryadubey.moneyinbox.net.Txn
import java.time.LocalDate
import java.time.ZoneId

/** Made-up data only. The PNGs land in app/build/screenshots and are uploaded by CI. */
object Fake {
    val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    val today: LocalDate = LocalDate.of(2026, 12, 8)
    private fun ts(daysAgo: Long, hm: String) = "${today.minusDays(daysAgo)}T$hm:00+05:30"
    private fun t(id: Int, amount: Double, merchant: String?, cat: String?, account: String?, ts: String, note: String? = null, credit: Boolean = false, cash: Boolean = false, review: Boolean = false) =
        Txn(JsonPrimitive(id), amount, if (credit) "credit" else "debit", merchant, cat, account, note, ts, if (cash) "cash" else "sms", review)

    val categories = listOf("food", "travel", "shopping", "bills", "health", "fun", "home", "education", "gifts", "other")

    val summary = Summary(
        asOf = ts(0, "19:05"),
        today = 460.0,
        week = listOf(310.0, 640.0, 120.0, 980.0, 420.0, 890.0, 460.0).mapIndexed { i, v -> DaySpend(today.minusDays(6L - i).toString(), v) },
        month = Month(6200.0, 6500.0, listOf(CategorySpend("food", 2100.0), CategorySpend("travel", 1400.0), CategorySpend("?", 300.0))),
        balance = Balance("Bank a/c ••1234", 18450.0, ts(0, "18:00"), estimated = true),
        bills = listOf(
            Bill(JsonPrimitive(1), "Phone EMI", 1500.0, today.plusDays(9).toString(), 9, true),
            Bill(JsonPrimitive(2), "Credit card", 4210.0, today.plusDays(12).toString(), 12, false),
            Bill(JsonPrimitive(3), "Internet", 589.0, today.plusDays(20).toString(), 20, null),
        ),
        categories = categories,
        review = listOf(
            t(31, 140.0, "ANIL STORE", null, "Bank a/c ••1234", ts(0, "18:20"), review = true),
            t(32, 1299.0, "someone@okaxis", null, "Bank a/c ••1234", ts(1, "13:05"), review = true),
        ),
        recent = listOf(
            t(1, 40.0, null, "food", null, ts(0, "17:45"), note = "tea stall", cash = true),
            t(2, 420.0, "Bus card", "travel", "bank ••1234", ts(0, "09:10")),
            t(3, 25000.0, "Salary", "income", "bank ••1234", ts(1, "10:00"), credit = true),
            t(4, 650.0, "Medplus", "health", "card ••5678", ts(1, "19:30")),
            t(5, 240.0, null, "food", null, ts(1, "13:30"), note = "lunch", cash = true),
            t(6, 120.0, "Metro", "travel", "bank ••1234", ts(2, "08:40")),
        ),
    )

    val unsentCash = listOf(
        OutboxItem("u1", "cash", "/v1/cash", "{}", today.atTime(19, 2).atZone(zone).toInstant().toEpochMilli(), amount = 60.0, direction = "debit", category = "food", note = "samosa"),
    )

    fun ui(summary: Summary? = this.summary, offline: Boolean = false, outbox: List<OutboxItem> = emptyList(), setup: Boolean = false): HomeUi {
        val lines = buildLines(summary, emptyList(), outbox, zone)
        return HomeUi(
            summary = summary, lines = lines, review = summary?.review.orEmpty(),
            syncLabel = if (offline) "offline · 3 h ago" else if (setup) "not connected" else "synced 2 min ago",
            offline = offline, needsSetup = setup, today = today,
            unsentToday = lines.filter { it.unsent && !it.credit && it.date == today }.sumOf { it.amount },
        )
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h880dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Before fun zone() { TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata")) }

    private fun shot(name: String, dark: Boolean, fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            AppTheme(dark = dark, reduceMotion = true) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) { content() }
            }
        }
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    /** A sheet drawn over the dimmed home screen, as it looks on the phone. */
    @Composable
    private fun OverHome(sheet: @Composable () -> Unit) {
        val l = LocalLedger.current
        Box(Modifier.fillMaxSize()) {
            HomeContent(Fake.ui())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .45f)))
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(l.surface).padding(top = 10.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(l.inkSoft.copy(alpha = .5f)))
                Box(Modifier.height(18.dp))
                sheet()
            }
        }
    }

    @Test fun homeDark() = shot("home_dark", true) { HomeContent(Fake.ui()) }
    @Test fun homeLight() = shot("home_light", false) { HomeContent(Fake.ui()) }
    @Test fun homeDarkFont200() = shot("home_dark_font200", true, 2f) { HomeContent(Fake.ui()) }
    @Test fun homeLightFont200() = shot("home_light_font200", false, 2f) { HomeContent(Fake.ui()) }

    @Test fun offlineDark() = shot("offline_dark", true) { HomeContent(Fake.ui(offline = true, outbox = Fake.unsentCash)) }
    @Test fun offlineLight() = shot("offline_light", false) { HomeContent(Fake.ui(offline = true, outbox = Fake.unsentCash)) }

    @Test fun emptyDark() = shot("empty_dark", true) { HomeContent(Fake.ui(summary = null, setup = true)) }
    @Test fun emptyLight() = shot("empty_light", false) { HomeContent(Fake.ui(summary = null, setup = true)) }

    @Test fun cashDark() = shot("cash_sheet_dark", true) { OverHome { CashSheetContent(Fake.categories, { _, _, _, _ -> }, initialAmount = "120", initialCategory = "food") } }
    @Test fun cashLight() = shot("cash_sheet_light", false) { OverHome { CashSheetContent(Fake.categories, { _, _, _, _ -> }, initialAmount = "120", initialCategory = "food") } }
    @Test fun cashDarkFont200() = shot("cash_sheet_dark_font200", true, 2f) {
        Box(Modifier.fillMaxSize().background(LocalLedger.current.surface).padding(top = 24.dp)) { CashSheetContent(Fake.categories, { _, _, _, _ -> }, initialAmount = "120") }
    }

    @Test fun categoryDark() = shot("category_sheet_dark", true) { OverHome { CategorySheetContent(Fake.summary.review[0], Fake.categories, { _, _ -> }, initial = "food") } }
    @Test fun categoryLight() = shot("category_sheet_light", false) { OverHome { CategorySheetContent(Fake.summary.review[0], Fake.categories, { _, _ -> }, initial = "food") } }

    @Test fun billsDark() = shot("bills_sheet_dark", true) { OverHome { BillsSheetContent(Fake.summary.bills) } }

    @Test fun firstRunDark() = shot("first_run_dark", true) { FirstRunContent(false, false, false, {}, {}, {}, {}) }
    @Test fun firstRunLight() = shot("first_run_light", false) { FirstRunContent(true, false, false, {}, {}, {}, {}) }
    @Test fun firstRunFont200() = shot("first_run_dark_font200", true, 2f) { FirstRunContent(false, false, false, {}, {}, {}, {}) }

    private val health = Health(sms = true, notif = false, battery = false, lastCaught = 1_000L, lastSync = 61_000L, now = 181_000L)
    @Test fun settingsDark() = shot("settings_dark", true) {
        SettingsContent(health, "https://example.com", "secret-token", listOf("AMAZON"), false, null, ImportUi(true, "Sending 120 of 640", 120 / 640f), SettingsActions())
    }
    @Test fun settingsLight() = shot("settings_light", false) {
        SettingsContent(health, "https://example.com", "secret-token", emptyList(), true, "Connected", ImportUi(), SettingsActions())
    }

    @Test fun notifSetupDark() = shot("notif_setup_dark", true) {
        NotifSetupContent(
            false, tech.aryadubey.moneyinbox.sms.NotifFilter.DEFAULT_BANKS,
            listOf(AppChoice("a", "Card app", true), AppChoice("b", "Bank app", true), AppChoice("c", "Camera", false), AppChoice("d", "Maps", false)),
            setOf("a"), {}, {}, {}, {}, { _, _ -> },
        )
    }

    @Test fun lockDark() = shot("lock_dark", true) { LockContent {} }
}
