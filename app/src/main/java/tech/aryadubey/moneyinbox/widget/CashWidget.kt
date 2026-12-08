package tech.aryadubey.moneyinbox.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import tech.aryadubey.moneyinbox.MainActivity
import tech.aryadubey.moneyinbox.R

fun cashIntent(ctx: Context): Intent =
    Intent(ctx, MainActivity::class.java)
        .setAction(MainActivity.ACTION_CASH)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

/** Home-screen button for cash. It never shows amounts. */
class CashWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val intent = cashIntent(context)
        provideContent {
            Row(
                GlanceModifier
                    .fillMaxSize()
                    .cornerRadius(20.dp)
                    .background(ColorProvider(day = Color(0xFFA3231F), night = Color(0xFFE5675C)))
                    .clickable(actionStartActivity(intent))
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    ImageProvider(R.drawable.ic_widget_plus), contentDescription = null, modifier = GlanceModifier.size(22.dp),
                    colorFilter = ColorFilter.tint(ColorProvider(day = Color.White, night = Color(0xFF14110F))),
                )
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    "Add cash",
                    style = TextStyle(
                        color = ColorProvider(day = Color.White, night = Color(0xFF14110F)),
                        fontSize = 16.sp, fontWeight = FontWeight.Medium,
                    ),
                )
            }
        }
    }
}

class CashWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CashWidget()
}

/** Quick Settings tile: one tap to the cash sheet. */
class CashTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.tile_cash)
            updateTile()
        }
    }

    override fun onClick() {
        val intent = cashIntent(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
