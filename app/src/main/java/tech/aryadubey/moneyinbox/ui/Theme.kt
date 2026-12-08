@file:OptIn(ExperimentalTextApi::class)

package tech.aryadubey.moneyinbox.ui

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import tech.aryadubey.moneyinbox.R

/** The bahi-khata palette: warm paper and ink, khata red for the brand, green only for money coming in. */
@Immutable
data class Ledger(
    val bg: Color,
    val surface: Color,
    val ink: Color,
    val inkSoft: Color,
    val rules: Color,
    val red: Color,
    val onRed: Color,
    val moneyIn: Color,
    val warn: Color,
    val dark: Boolean,
)

val DarkLedger = Ledger(
    bg = Color(0xFF14110F), surface = Color(0xFF1F1A17), ink = Color(0xFFF3ECE4), inkSoft = Color(0xFFA89A8E),
    rules = Color(0xFF362E29), red = Color(0xFFE5675C), onRed = Color(0xFF14110F), moneyIn = Color(0xFF6CCB96),
    warn = Color(0xFFE8B25A), dark = true,
)

val LightLedger = Ledger(
    bg = Color(0xFFFBF7F0), surface = Color(0xFFFFFFFF), ink = Color(0xFF1E1714), inkSoft = Color(0xFF6E6058),
    rules = Color(0xFFE4DACD), red = Color(0xFFA3231F), onRed = Color(0xFFFFFFFF), moneyIn = Color(0xFF1F7A4D),
    warn = Color(0xFF8A5A00), dark = false,
)

val LocalLedger = staticCompositionLocalOf { DarkLedger }
val LocalReduceMotion = staticCompositionLocalOf { false }

private fun anek(weight: Int, width: Float = 100f) = Font(
    R.font.anek_latin,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

val Anek = FontFamily(anek(400), anek(500), anek(600), anek(700))

/** Narrower, heavier cut for the one big number per screen. */
val AnekDisplay = FontFamily(anek(600, 88f), anek(700, 88f))

/** Amounts line up in the margin column. */
const val TNUM = "tnum"

private fun typography(): Typography {
    val base = Typography()
    fun TextStyle.a() = copy(fontFamily = Anek)
    return Typography(
        displayLarge = TextStyle(fontFamily = AnekDisplay, fontWeight = FontWeight.SemiBold, fontSize = 64.sp, lineHeight = 68.sp, fontFeatureSettings = TNUM, letterSpacing = (-1).sp),
        displayMedium = TextStyle(fontFamily = AnekDisplay, fontWeight = FontWeight.SemiBold, fontSize = 48.sp, lineHeight = 52.sp, fontFeatureSettings = TNUM),
        displaySmall = base.displaySmall.a(),
        headlineLarge = base.headlineLarge.a(),
        headlineMedium = base.headlineMedium.a(),
        headlineSmall = base.headlineSmall.a().copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.a().copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.a().copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        titleSmall = base.titleSmall.a().copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.a().copy(fontSize = 17.sp, lineHeight = 24.sp),
        bodyMedium = base.bodyMedium.a().copy(fontSize = 15.sp, lineHeight = 21.sp),
        bodySmall = base.bodySmall.a().copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = base.labelLarge.a().copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        labelMedium = base.labelMedium.a().copy(fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.2.sp),
        labelSmall = base.labelSmall.a(),
    )
}

@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), reduceMotion: Boolean? = null, content: @Composable () -> Unit) {
    val l = if (dark) DarkLedger else LightLedger
    val ctx = LocalContext.current
    val reduce = reduceMotion ?: remember {
        runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
    // No dynamic colour: the khata red is the app's face.
    val scheme = if (dark) {
        darkColorScheme(
            primary = l.red, onPrimary = l.onRed, primaryContainer = l.surface, onPrimaryContainer = l.ink,
            secondary = l.ink, onSecondary = l.bg, secondaryContainer = l.rules, onSecondaryContainer = l.ink,
            background = l.bg, onBackground = l.ink, surface = l.bg, onSurface = l.ink,
            surfaceVariant = l.surface, onSurfaceVariant = l.inkSoft, surfaceContainerLowest = l.bg,
            surfaceContainerLow = l.surface, surfaceContainer = l.surface, surfaceContainerHigh = l.surface,
            surfaceContainerHighest = l.rules, outline = l.inkSoft, outlineVariant = l.rules,
            inverseSurface = l.ink, inverseOnSurface = l.bg, inversePrimary = LightLedger.red, scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = l.red, onPrimary = l.onRed, primaryContainer = l.surface, onPrimaryContainer = l.ink,
            secondary = l.ink, onSecondary = l.bg, secondaryContainer = l.rules, onSecondaryContainer = l.ink,
            background = l.bg, onBackground = l.ink, surface = l.bg, onSurface = l.ink,
            surfaceVariant = l.surface, onSurfaceVariant = l.inkSoft, surfaceContainerLowest = l.surface,
            surfaceContainerLow = l.surface, surfaceContainer = l.surface, surfaceContainerHigh = l.surface,
            surfaceContainerHighest = l.rules, outline = l.inkSoft, outlineVariant = l.rules,
            inverseSurface = l.ink, inverseOnSurface = l.bg, inversePrimary = DarkLedger.red, scrim = Color.Black,
        )
    }
    CompositionLocalProvider(LocalLedger provides l, LocalReduceMotion provides reduce) {
        MaterialTheme(colorScheme = scheme, typography = typography(), content = content)
    }
}
