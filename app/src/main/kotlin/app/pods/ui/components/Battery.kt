package app.pods.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pods.state.Battery
import app.pods.state.Level
import app.pods.ui.theme.Motion
import app.pods.ui.theme.PodsTheme
import app.pods.ui.theme.Space

@Composable
fun levelColor(level: Level?): Color {
    val c = PodsTheme.colors
    return when {
        level == null -> MaterialTheme.colorScheme.onSurfaceVariant
        // Like the Apple widget: neutral ring, charging is shown by the bolt; red only when low and not charging.
        level.percent <= 20 && !level.charging -> c.low
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
    }
}

/**
 * Geometry of the battery ring, measured from the macOS/iOS Batteries widget: full circle starting at 12 o'clock,
 * stroke 9.35% of the ring's outer diameter, track = ring colour at 10%, round caps. While charging, a lightning
 * bolt about twice the stroke height sits across the ring at 12 o'clock and replaces the start cap.
 * Shared by the Compose ring and the widget bitmap so both look the same.
 */
object RingGeometry {
    const val STROKE = 0.0935f
    const val TRACK_ALPHA = 0.10f
    const val BOLT_BODY_ALPHA = 0.95f
    const val BOLT_SPIKE_ALPHA = 0.80f

    /** Bolt outline in units of the stroke width; origin = ring centre line at 12 o'clock, y pointing down. */
    private val BOLT = floatArrayOf(0.30f, -1.0f, -0.64f, 0.05f, -0.12f, 0.12f, -0.30f, 1.0f, 0.64f, -0.05f, 0.12f, -0.12f)

    /**
     * Start angle and sweep (degrees, 0 = 3 o'clock) of the butt-capped arc: from 12 o'clock for progress × 360°,
     * round caps centred on both ends (fitted against the macOS widget's pixels). Null = nothing to draw.
     */
    fun arc(progress: Float): Pair<Float, Float>? {
        val total = 360f * progress.coerceIn(0f, 1f)
        return if (total <= 0f) null else -90f to total
    }

    /** Outer diameter that leaves room for the bolt to overhang the ring inside a [box]-sized square. */
    fun outerDiameter(box: Float) = box / (1f + STROKE)

    /** Bolt polygon as x,y pairs for a ring centred at ([cx], [cy]) with centre-line radius [rm] and [stroke]. */
    fun bolt(cx: Float, cy: Float, rm: Float, stroke: Float): FloatArray =
        FloatArray(BOLT.size) { i -> if (i % 2 == 0) cx + BOLT[i] * stroke else cy - rm + BOLT[i] * stroke }
}

/** Draws the ring into this scope's square. [fill] is the arc colour; track and bolt are derived from it. */
fun DrawScope.drawBatteryRing(progress: Float, fill: Color, charging: Boolean, known: Boolean) {
    val d = RingGeometry.outerDiameter(size.minDimension)
    val s = d * RingGeometry.STROKE
    val rm = d / 2 - s / 2
    val c = center
    val bolt = Path().apply {
        val pts = RingGeometry.bolt(c.x, c.y, rm, s)
        moveTo(pts[0], pts[1])
        for (i in 2 until pts.size step 2) lineTo(pts[i], pts[i + 1])
        close()
    }
    val band = Path().apply {
        addOval(Rect(c, rm + s / 2))
        addOval(Rect(c, rm - s / 2))
        fillType = PathFillType.EvenOdd
    }
    val ringPart: DrawScope.() -> Unit = {
        drawCircle(fill.copy(alpha = fill.alpha * RingGeometry.TRACK_ALPHA), rm, c, style = Stroke(s))
        val a = RingGeometry.arc(progress)
        if (known && a != null) {
            val (start, sweep) = a
            drawArc(fill, start, sweep, false, Offset(c.x - rm, c.y - rm), Size(rm * 2, rm * 2), style = Stroke(s, cap = StrokeCap.Butt))
            fun cap(deg: Float) = Offset(c.x + rm * kotlin.math.cos(Math.toRadians(deg.toDouble())).toFloat(), c.y + rm * kotlin.math.sin(Math.toRadians(deg.toDouble())).toFloat())
            drawCircle(fill, s / 2, cap(start + sweep))
            if (!charging) drawCircle(fill, s / 2, cap(start))
        }
    }
    if (!charging) { ringPart(); return }
    clipPath(bolt, ClipOp.Difference) { ringPart() }
    clipPath(band) { drawPath(bolt, fill.copy(alpha = fill.alpha * RingGeometry.BOLT_BODY_ALPHA)) }
    clipPath(band, ClipOp.Difference) { drawPath(bolt, fill.copy(alpha = fill.alpha * RingGeometry.BOLT_SPIKE_ALPHA)) }
}

/** Circular battery gauge with the percentage inside and a label underneath. */
@Composable
fun BatteryRing(label: String, level: Level?, modifier: Modifier = Modifier, diameter: Dp = 56.dp) {
    val progress by animateFloatAsState((level?.percent ?: 0) / 100f, Motion.standard(), label = "ring")
    val color = levelColor(level)
    Column(
        modifier.semantics(mergeDescendants = true) { contentDescription = describe(label, level) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawBatteryRing(progress, color, charging = level?.charging == true, known = level != null)
            }
            Text(
                text = level?.let { "${it.percent}" } ?: "–",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (level == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(Space.s))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

enum class BudSlot(val label: String) { BOTH("AirPods"), LEFT("Left"), RIGHT("Right") }

/**
 * Apple's grouping: one ring for both buds when they're in the same state (same charging state, within 5%),
 * otherwise a ring per bud; a bud that isn't reporting (e.g. left in the case while you use the other) is left out.
 */
fun budGroups(left: Level?, right: Level?): List<Pair<BudSlot, Level?>> = when {
    left == null && right == null -> listOf(BudSlot.BOTH to null)
    left == null -> listOf(BudSlot.RIGHT to right)
    right == null -> listOf(BudSlot.LEFT to left)
    left.charging == right.charging && kotlin.math.abs(left.percent - right.percent) <= 5 ->
        listOf(BudSlot.BOTH to if (left.percent <= right.percent) left else right)
    else -> listOf(BudSlot.LEFT to left, BudSlot.RIGHT to right)
}

@Composable
fun BatteryRings(battery: Battery, modifier: Modifier = Modifier, diameter: Dp = 56.dp, showCase: Boolean = true) {
    Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
        for ((slot, level) in budGroups(battery.left, battery.right)) BatteryRing(slot.label, level, diameter = diameter)
        if (showCase) BatteryRing("Case", battery.case, diameter = diameter)
    }
}

/** Compact linear bar (Fast Pair style). */
@Composable
fun BatteryBar(label: String, level: Level?, modifier: Modifier = Modifier) {
    val progress by animateFloatAsState((level?.percent ?: 0) / 100f, Motion.standard(), label = "bar")
    val color = levelColor(level)
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = describe(label, level) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(48.dp))
        val track = PodsTheme.colors.ringTrack
        Box(
            Modifier
                .weight(1f)
                .height(8.dp)
                .clip(CircleShape)
                .background(track),
        ) {
            if (level != null) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(8.dp).clip(CircleShape).background(color))
            }
        }
        Text(
            level?.let { "${it.percent}%" } ?: "–",
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            modifier = Modifier.width(52.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

fun describe(label: String, level: Level?): String = when {
    level == null -> "$label battery unavailable"
    level.charging -> "$label ${level.percent} percent, charging"
    else -> "$label ${level.percent} percent"
}
