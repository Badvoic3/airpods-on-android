package app.pods.ui.popup

import androidx.compose.foundation.background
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

/** iPhone-style: floating card, big art, battery rings, one wide button. */
@Composable
fun IosStylePopup(
    state: PodsState,
    showConnect: Boolean,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = Space.m, end = Space.m, bottom = Space.m + bottomInset),
        shape = RoundedCornerShape(Radius.popupFloating),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 12.dp,
        tonalElevation = 2.dp,
    ) {
        Box {
            Column(
                Modifier.padding(horizontal = Space.xl, vertical = Space.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    state.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Space.xxl),
                )
                Spacer(Modifier.height(Space.l))
                PodsArt(Modifier.fillMaxWidth(0.78f))
                Spacer(Modifier.height(Space.xl))
                BatteryRings(state.battery, Modifier.fillMaxWidth(), diameter = 60.dp)
                Spacer(Modifier.height(Space.xl))
                Button(
                    onClick = onAction,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text(if (showConnect) "Connect" else "Done", style = MaterialTheme.typography.titleMedium) }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(Space.m)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close", modifier = Modifier.size(16.dp))
            }
        }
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
