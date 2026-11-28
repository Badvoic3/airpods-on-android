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
        level.charging -> c.charging
        level.percent <= 20 -> c.low
        else -> MaterialTheme.colorScheme.onSurface
    }
}

/** Circular battery gauge with the percentage inside and a label underneath (iPhone-popup style). */
@Composable
fun BatteryRing(label: String, level: Level?, modifier: Modifier = Modifier, diameter: Dp = 56.dp) {
    val progress by animateFloatAsState((level?.percent ?: 0) / 100f, Motion.standard(), label = "ring")
    val color = levelColor(level)
    val track = PodsTheme.colors.ringTrack
    Column(
        modifier.semantics(mergeDescendants = true) { contentDescription = describe(label, level) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.09f
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(track, -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                if (level != null) {
                    drawArc(color, -90f, 360f * progress, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            Text(
                text = level?.let { if (it.charging) "⚡${it.percent}" else "${it.percent}" } ?: "–",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (level == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(Space.s))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun BatteryRings(battery: Battery, modifier: Modifier = Modifier, diameter: Dp = 56.dp, showCase: Boolean = true) {
    Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
        BatteryRing("Left", battery.left, diameter = diameter)
        BatteryRing("Right", battery.right, diameter = diameter)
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
