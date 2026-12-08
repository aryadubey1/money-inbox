package tech.aryadubey.moneyinbox.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin

val Gutter = 20.dp

/** Width of the amount column, like the margin of a khata page. Grows with the font size. */
@Composable
fun marginWidth(): Dp = 100.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.8f)

/** A thin horizontal rule. */
@Composable
fun Rule(modifier: Modifier = Modifier, strong: Boolean = false) {
    val l = LocalLedger.current
    Box(modifier.fillMaxWidth().height(if (strong) 2.dp else 1.dp).background(if (strong) l.ink.copy(alpha = .55f) else l.rules))
}

/**
 * One ledger line: text on the left, amount in the margin column on the right, separated by a vertical rule
 * that joins up with the lines above and below.
 */
@Composable
fun LedgerLine(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    margin: Boolean = true,
    amount: @Composable () -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    val l = LocalLedger.current
    val mw = if (margin) marginWidth() else 56.dp
    val click = if (onClick != null) Modifier.clickable(onClickLabel = clickLabel, role = Role.Button, onClick = onClick) else Modifier
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(click)
            .drawBehind {
                val x = size.width - mw.toPx()
                if (margin) drawLine(l.rules, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                drawLine(l.rules, Offset(0f, size.height - .5f), Offset(size.width, size.height - .5f), strokeWidth = 1.dp.toPx())
            }
            .padding(start = Gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).padding(vertical = 10.dp, horizontal = 0.dp).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            content()
        }
        Box(Modifier.width(mw).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) { amount() }
    }
}

@Composable
fun Amount(
    v: Double,
    credit: Boolean = false,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    weight: FontWeight = FontWeight.Medium,
    color: Color? = null,
) {
    val l = LocalLedger.current
    Text(
        Fmt.inr(v, plus = credit),
        style = style.copy(fontFeatureSettings = TNUM),
        fontWeight = weight,
        color = color ?: if (credit) l.moneyIn else l.ink,
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    val l = LocalLedger.current
    Row(
        modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 28.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = l.inkSoft, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

/** Every character rolls into place when the big number changes. Reduced motion: no roll. */
@Composable
fun RollingText(text: String, style: TextStyle, color: Color, contentDescription: String = text) {
    if (LocalReduceMotion.current) {
        Text(text, style = style, color = color, modifier = Modifier.semantics { this.contentDescription = contentDescription })
        return
    }
    Row(Modifier.clearAndSetSemantics { this.contentDescription = contentDescription }) {
        text.forEachIndexed { i, ch ->
            AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    val up = targetState > initialState
                    (slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) { if (up) it else -it } + fadeIn())
                        .togetherWith(slideOutVertically { if (up) -it else it } + fadeOut())
                },
                label = "digit$i",
            ) { c -> Text(c.toString(), style = style, color = color) }
        }
    }
}

/** The one filled button per screen, in khata red. */
@Composable
fun KhataButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    val l = LocalLedger.current
    Row(
        modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) l.red else l.rules)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (enabled) l.onRed else l.inkSoft, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) l.onRed else l.inkSoft)
    }
}

/** Quiet outlined button for secondary actions. */
@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val l = LocalLedger.current
    Box(
        modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (enabled) l.inkSoft.copy(alpha = .6f) else l.rules, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) l.ink else l.inkSoft)
    }
}

/** Category chip: ruled outline; selected fills with ink. */
@Composable
fun LedgerChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val l = LocalLedger.current
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) l.ink else Color.Transparent)
            .border(1.dp, if (selected) l.ink else l.rules, RoundedCornerShape(10.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.contentDescription = if (selected) "$text, selected" else text }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) l.bg else l.ink)
    }
}

object LedgerIcons {
    /** Backspace key for the cash keypad. */
    val Backspace: ImageVector = ImageVector.Builder("Backspace", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, fill = null, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(8.5f, 5f); lineTo(20f, 5f); quadTo(21f, 5f, 21f, 6f); lineTo(21f, 18f); quadTo(21f, 19f, 20f, 19f)
            lineTo(8.5f, 19f); lineTo(2.5f, 12f); close()
            moveTo(11f, 9f); lineTo(17f, 15f); moveTo(17f, 9f); lineTo(11f, 15f)
        }
    }.build()

    /** An open khata: two ruled pages. Used for the brand mark and empty states. */
    val Khata: ImageVector = ImageVector.Builder("Khata", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, fill = null, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(12f, 6f); quadTo(8f, 4f, 3f, 4.5f); lineTo(3f, 18.5f); quadTo(8f, 18f, 12f, 20f)
            quadTo(16f, 18f, 21f, 18.5f); lineTo(21f, 4.5f); quadTo(16f, 4f, 12f, 6f); close()
            moveTo(12f, 6f); lineTo(12f, 20f)
            moveTo(5.5f, 9f); lineTo(9.5f, 9.6f); moveTo(5.5f, 12.5f); lineTo(9.5f, 13.1f)
            moveTo(14.5f, 9.6f); lineTo(18.5f, 9f); moveTo(14.5f, 13.1f); lineTo(18.5f, 12.5f)
        }
    }.build()

    /** Cloud with a slash, for offline. */
    val Offline: ImageVector = ImageVector.Builder("Offline", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, fill = null, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(7f, 18f); lineTo(17.5f, 18f); quadTo(21f, 18f, 21f, 14.5f); quadTo(21f, 11.2f, 17.6f, 11f)
            quadTo(16.8f, 6f, 12f, 6f); quadTo(9.6f, 6f, 8.2f, 7.6f)
            moveTo(6.2f, 10.2f); quadTo(3f, 10.8f, 3f, 14f); quadTo(3f, 18f, 7f, 18f)
            moveTo(3f, 3f); lineTo(21f, 21f)
        }
    }.build()

    /** Clock for "not sent yet". */
    val Clock: ImageVector = ImageVector.Builder("Clock", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, fill = null, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, true, 3f, 12f); arcTo(9f, 9f, 0f, true, true, 21f, 12f); close()
            moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f)
        }
    }.build()
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = LocalLedger.current.inkSoft, modifier = modifier)
}

@Composable
fun SoftColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.padding(horizontal = Gutter)) { content() }
}
