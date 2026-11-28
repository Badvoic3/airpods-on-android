package app.pods.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.pods.PodsApp
import app.pods.R
import app.pods.aap.NoiseMode
import app.pods.app
import app.pods.state.BatterySource
import app.pods.state.Level
import app.pods.state.Link
import app.pods.state.PodsState
import app.pods.ui.MainActivity
import app.pods.ui.components.icon
import app.pods.ui.components.shortLabel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What widgets show. Kept small so distinctUntilChanged filters out irrelevant state churn. */
private data class WidgetModel(
    val name: String, val left: Level?, val right: Level?, val case: Level?,
    val source: BatterySource, val minute: Long, val link: Link, val mode: NoiseMode?, val canControl: Boolean,
)

private fun PodsState.toWidget() = WidgetModel(
    name, battery.left, battery.right, battery.case, battery.source, battery.updatedAt / 60_000, link, noiseMode, canControl,
)

object WidgetUpdater {
    @OptIn(FlowPreview::class)
    fun start(app: PodsApp) {
        app.scope.launch {
            var lastNearbyPush = 0L
            app.repository.state
                .map { it.toWidget() }
                .distinctUntilChanged()
                .debounce(400)
                .collect { m ->
                    // Nearby adverts can change often; cap widget redraws from them to one per 30 s.
                    val now = System.currentTimeMillis()
                    if (m.source == BatterySource.NEARBY && m.link == Link.NEARBY && now - lastNearbyPush < 30_000) return@collect
                    if (m.source == BatterySource.NEARBY) lastNearbyPush = now
                    app.repository.persistSnapshot()
                    val mgr = GlanceAppWidgetManager(app)
                    if (mgr.getGlanceIds(BatteryWidget::class.java).isNotEmpty()) BatteryWidget().updateAll(app)
                    if (mgr.getGlanceIds(ControlWidget::class.java).isNotEmpty()) ControlWidget().updateAll(app)
                }
        }
    }
}

// ---------- Shared pieces ----------

/**
 * RemoteViews can't draw arcs, so gauges are tiny bitmaps. 270° gauge open at the bottom, matching
 * One UI's Batteries widget so the two sit naturally side by side.
 */
private fun ring(level: Level?, color: Int, track: Int, sizePx: Int = 132): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val stroke = sizePx * 0.085f
    val r = RectF(stroke / 2, stroke / 2, sizePx - stroke / 2, sizePx - stroke / 2)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
    p.color = track
    c.drawArc(r, 135f, 270f, false, p)
    if (level != null && level.percent > 0) {
        p.color = color
        c.drawArc(r, 135f, 270f * level.percent / 100f, false, p)
    }
    return bmp
}

@Composable
private fun RingCell(label: String, level: Level?, ringSize: androidx.compose.ui.unit.Dp, icon: Int) {
    val ctx = LocalContext.current
    val onSurface = GlanceTheme.colors.onSurface.getColor(ctx).toArgb()
    // One UI colours: green while charging or healthy, red when low.
    val color = when {
        level == null -> onSurface
        level.percent <= 15 && !level.charging -> 0xFFE5484D.toInt()
        else -> 0xFF3DDC84.toInt()
    }
    val track = (onSurface and 0x00FFFFFF) or 0x26000000
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(GlanceModifier.size(ringSize), contentAlignment = Alignment.Center) {
            Image(ImageProvider(ring(level, color, track)), contentDescription = "$label ${level?.percent ?: "unknown"}%", modifier = GlanceModifier.size(ringSize))
            Image(
                ImageProvider(icon), contentDescription = null,
                colorFilter = androidx.glance.ColorFilter.tint(GlanceTheme.colors.onSurface),
                modifier = GlanceModifier.size(ringSize * 0.42f),
            )
        }
        Spacer(GlanceModifier.height(2.dp))
        Text(
            level?.let { if (it.charging) "⚡${it.percent}" else "${it.percent}" } ?: "–",
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium),
        )
    }
}

private fun freshness(s: PodsState): String = when {
    s.link == Link.CONNECTED -> "Connected"
    s.battery.updatedAt == 0L -> "Not seen yet"
    else -> {
        val m = (System.currentTimeMillis() - s.battery.updatedAt) / 60_000
        when {
            m < 1 -> "Nearby · now"
            m < 60 -> "$m min ago"
            else -> "${m / 60} h ago"
        }
    }
}

@Composable
private fun Rings(s: PodsState, ringSize: androidx.compose.ui.unit.Dp) {
    Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        RingCell("Left", s.battery.left, ringSize, R.drawable.ic_bud_left)
        Spacer(GlanceModifier.width(14.dp))
        RingCell("Right", s.battery.right, ringSize, R.drawable.ic_bud_right)
        Spacer(GlanceModifier.width(14.dp))
        RingCell("Case", s.battery.case, ringSize, R.drawable.ic_case)
    }
}

// ---------- Battery widget ----------

class BatteryWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 56.dp), DpSize(180.dp, 110.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = context.app.repository
        provideContent {
            val s by repo.state.collectAsState()
            GlanceTheme { BatteryContent(s) }
        }
    }

    @Composable
    private fun BatteryContent(s: PodsState) {
        val tall = LocalSize.current.height >= 100.dp
        Column(
            GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(24.dp)
                .padding(12.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (tall) {
                Text(s.name, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Text(freshness(s), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp))
                Spacer(GlanceModifier.height(10.dp))
            }
            Rings(s, if (tall) 44.dp else 34.dp)
        }
    }
}

class BatteryWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BatteryWidget()
}

// ---------- Control widget ----------

private val ModeKey = ActionParameters.Key<String>("mode")

class ModeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val mode = parameters[ModeKey]?.let { runCatching { NoiseMode.valueOf(it) }.getOrNull() } ?: return
        context.app.controller.setNoiseMode(mode)
    }
}

class ConnectAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.app.controller.connect()
    }
}

class ControlWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(250.dp, 80.dp), DpSize(250.dp, 150.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = context.app.repository
        provideContent {
            val s by repo.state.collectAsState()
            GlanceTheme { ControlContent(s) }
        }
    }

    @Composable
    private fun ControlContent(s: PodsState) {
        val tall = LocalSize.current.height >= 140.dp
        Column(
            GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(24.dp)
                .padding(12.dp),
        ) {
            Row(GlanceModifier.fillMaxWidth().clickable(actionStartActivity<MainActivity>()), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    Text(s.name, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    Text(
                        if (s.canControl || s.link == Link.CONNECTED) batteryText(s) else "${freshness(s)} · ${batteryText(s)}",
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp), maxLines = 1,
                    )
                }
                if (!s.canControl) {
                    Box(
                        GlanceModifier
                            .background(GlanceTheme.colors.primary)
                            .cornerRadius(16.dp)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clickable(actionRunCallback<ConnectAction>()),
                    ) {
                        Text("Connect", style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium))
                    }
                }
            }
            if (tall) {
                Spacer(GlanceModifier.height(10.dp))
                Rings(s, 38.dp)
            }
            Spacer(GlanceModifier.height(10.dp))
            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                val modes = listOf(NoiseMode.OFF, NoiseMode.TRANSPARENCY, NoiseMode.ADAPTIVE, NoiseMode.NOISE_CANCELLATION)
                modes.forEachIndexed { i, mode ->
                    ModeButton(mode, selected = s.noiseMode == mode && s.canControl, enabled = s.canControl)
                    if (i < modes.lastIndex) Spacer(GlanceModifier.width(6.dp))
                }
            }
            if (!s.canControl) {
                Text(
                    "Tap Connect to control", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp),
                    modifier = GlanceModifier.padding(top = 4.dp),
                )
            }
        }
    }

    @Composable
    private fun androidx.glance.layout.RowScope.ModeButton(mode: NoiseMode, selected: Boolean, enabled: Boolean) {
        val bg = if (selected) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer
        val fg = if (selected) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer
        val action = if (enabled) actionRunCallback<ModeAction>(actionParametersOf(ModeKey to mode.name)) else actionRunCallback<ConnectAction>()
        Column(
            GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .background(bg)
                .cornerRadius(16.dp)
                .padding(4.dp)
                .clickable(action),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                ImageProvider(mode.icon()), contentDescription = mode.label,
                colorFilter = androidx.glance.ColorFilter.tint(fg), modifier = GlanceModifier.size(20.dp),
            )
            Text(mode.shortLabel, style = TextStyle(color = fg, fontSize = 10.sp), maxLines = 1)
        }
    }

    private fun batteryText(s: PodsState): String {
        fun f(l: String, v: Level?) = v?.let { "$l ${it.percent}%" }
        return listOfNotNull(f("L", s.battery.left), f("R", s.battery.right), f("Case", s.battery.case)).joinToString(" · ").ifEmpty { "—" }
    }
}

class ControlWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ControlWidget()
}

