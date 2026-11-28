package app.pods.ui.popup

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import app.pods.state.Level
import app.pods.ui.components.CaseArt
import app.pods.ui.components.describe
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pods.R
import app.pods.state.Link
import app.pods.state.PodsState
import app.pods.ui.components.BatteryBar
import app.pods.ui.components.BatteryRings
import app.pods.ui.components.PodsArt
import app.pods.ui.theme.Radius
import app.pods.ui.theme.Space

private fun subtitle(s: PodsState) = when (s.link) {
    Link.CONNECTED -> "Connected"
    Link.CONNECTING -> "Connecting…"
    else -> "Not connected to this phone"
}

/** iPhone-style: matches the iOS AirPods card — bold title, pods + case side by side, battery glyphs with %. */
@Composable
fun IosStylePopup(
    state: PodsState,
    showConnect: Boolean,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    val dark = isSystemInDarkTheme()
    val bg = if (dark) Color(0xFF1C1C1E) else Color.White
    val fg = if (dark) Color.White else Color.Black
    val closeBg = if (dark) Color(0xFF3A3A3C) else Color(0xFFE5E5EA)
    val closeFg = if (dark) Color(0xFFAEAEB2) else Color(0xFF8E8E93)
    val b = state.battery

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = Space.s, end = Space.s, bottom = Space.s + bottomInset),
        shape = RoundedCornerShape(44.dp),
        color = bg,
        shadowElevation = 16.dp,
    ) {
        Box {
            Column(
                Modifier.padding(start = Space.xl, end = Space.xl, top = 36.dp, bottom = if (showConnect) Space.xl else 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    state.name, color = fg, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = 30.sp),
                    modifier = Modifier.padding(horizontal = 40.dp),
                )
                Spacer(Modifier.height(40.dp))
                // Like iOS: the case only appears when its battery is known (i.e. it's open nearby).
                val withCase = b.case != null
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.Center) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        PodsArt(Modifier.fillMaxWidth(if (withCase) 0.9f else 0.5f), showCase = false)
                    }
                    if (withCase) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        CaseArt(Modifier.fillMaxWidth(0.69f), lightOn = b.case?.charging == true)
                    }
                }
                Spacer(Modifier.height(28.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) { PodsBattery(b.left, b.right, fg) }
                    if (withCase) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) { IosBattery(b.case, fg) }
                }
                if (showConnect) {
                    Spacer(Modifier.height(32.dp))
                    Button(
                        onClick = onAction,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = fg, contentColor = bg),
                    ) { Text("Connect", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 22.dp, end = 22.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(closeBg)
                    .clickable(onClickLabel = "Close", onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close", tint = closeFg, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** iOS shows one battery for both buds when they're about the same, otherwise L and R separately. */
@Composable
private fun PodsBattery(left: Level?, right: Level?, fg: Color) {
    val together = left != null && right != null &&
        kotlin.math.abs(left.percent - right.percent) <= 5 && left.charging == right.charging
    when {
        together -> IosBattery(if (left!!.percent <= right!!.percent) left else right, fg)
        left == null && right == null -> IosBattery(null, fg)
        else -> Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            IosBattery(left, fg, label = "L")
            IosBattery(right, fg, label = "R")
        }
    }
}

/** Horizontal iOS battery glyph with the percentage underneath. */
@Composable
private fun IosBattery(level: Level?, fg: Color, label: String? = null) {
    val green = Color(0xFF30D158)
    val red = Color(0xFFFF453A)
    val fill = when {
        level == null -> Color.Transparent
        level.charging -> green
        level.percent <= 20 -> red
        else -> green
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = describe(label ?: "Battery", level) },
    ) {
        Canvas(Modifier.size(width = 38.dp, height = 18.dp)) {
            val stroke = 1.6.dp.toPx()
            val tipW = 2.5.dp.toPx()
            val bodyW = size.width - tipW - 1.dp.toPx()
            val r = CornerRadius(5.dp.toPx())
            drawRoundRect(fg.copy(alpha = 0.35f), Offset(stroke / 2, stroke / 2), Size(bodyW - stroke, size.height - stroke), r, style = Stroke(stroke))
            drawRoundRect(
                fg.copy(alpha = 0.35f), Offset(bodyW + 1.dp.toPx() - tipW / 2, size.height * 0.33f),
                Size(tipW, size.height * 0.34f), CornerRadius(tipW),
            )
            if (level != null) {
                val inset = stroke + 1.5.dp.toPx()
                val maxW = bodyW - inset * 2
                drawRoundRect(
                    fill, Offset(inset, inset),
                    Size((maxW * level.percent / 100f).coerceAtLeast(2.dp.toPx()), size.height - inset * 2), CornerRadius(3.dp.toPx()),
                )
                if (level.charging) {
                    val cx = bodyW / 2
                    val h = size.height
                    val bolt = Path().apply {
                        moveTo(cx + h * 0.10f, h * 0.08f)
                        lineTo(cx - h * 0.28f, h * 0.56f)
                        lineTo(cx - h * 0.02f, h * 0.56f)
                        lineTo(cx - h * 0.12f, h * 0.92f)
                        lineTo(cx + h * 0.28f, h * 0.42f)
                        lineTo(cx + h * 0.02f, h * 0.42f)
                        close()
                    }
                    drawPath(bolt, Color.White)
                    drawPath(bolt, Color.Black.copy(alpha = 0.55f), style = Stroke(1.dp.toPx()))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            buildString {
                if (label != null) append("$label  ")
                append(level?.let { "${it.percent}%" } ?: "–")
            },
            color = fg, fontSize = 20.sp, fontWeight = FontWeight.Normal,
        )
    }
}

/** Google Fast Pair-style: Material sheet docked to the bottom edge, compact art + linear bars. */
@Composable
fun FastPairStylePopup(
    state: PodsState,
    showConnect: Boolean,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = Radius.card, topEnd = Radius.card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(start = Space.xl, end = Space.xl, top = Space.m, bottom = Space.l + bottomInset)) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
            )
            Spacer(Modifier.height(Space.l))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(88.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) { PodsArt(Modifier.width(72.dp), showCase = false) }
                Spacer(Modifier.width(Space.l))
                Column(Modifier.weight(1f)) {
                    Text(state.name, style = MaterialTheme.typography.titleLarge)
                    Text(subtitle(state), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(Space.l))
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                BatteryBar("Left", state.battery.left)
                BatteryBar("Right", state.battery.right)
                BatteryBar("Case", state.battery.case)
            }
            Spacer(Modifier.height(Space.l))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onSettings) { Text("Settings") }
                Spacer(Modifier.width(Space.s))
                if (showConnect) {
                    Button(onClick = onAction) { Text("Connect") }
                } else {
                    Button(onClick = onDismiss) { Text("Done") }
                }
            }
        }
    }
}
