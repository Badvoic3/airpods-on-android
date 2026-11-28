package app.pods.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pods.R
import app.pods.aap.NoiseMode
import app.pods.ui.theme.Radius
import app.pods.ui.theme.Space

@DrawableRes
fun NoiseMode.icon(): Int = when (this) {
    NoiseMode.NOISE_CANCELLATION -> R.drawable.ic_mode_anc
    NoiseMode.TRANSPARENCY -> R.drawable.ic_mode_transparency
    NoiseMode.ADAPTIVE -> R.drawable.ic_mode_adaptive
    NoiseMode.OFF -> R.drawable.ic_mode_off
}

val NoiseMode.shortLabel: String get() = when (this) {
    NoiseMode.NOISE_CANCELLATION -> "Noise Cancel"
    NoiseMode.TRANSPARENCY -> "Transparency"
    NoiseMode.ADAPTIVE -> "Adaptive"
    NoiseMode.OFF -> "Off"
}

/** Four-way noise control, one tap per mode. Disabled (dimmed) when we can't talk to the AirPods. */
@Composable
fun NoiseModeSelector(
    selected: NoiseMode?,
    modes: List<NoiseMode>,
    enabled: Boolean,
    onSelect: (NoiseMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.group))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(Space.xs)
            .selectableGroup()
            .alpha(if (enabled) 1f else 0.5f),
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        modes.forEach { mode ->
            val isSel = mode == selected
            val bg by animateColorAsState(
                if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, label = "seg",
            )
            val fg by animateColorAsState(
                if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, label = "segfg",
            )
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(Radius.group - Space.xs))
                    .background(bg)
                    .selectable(selected = isSel, enabled = enabled, role = Role.RadioButton) { onSelect(mode) }
                    .heightIn(min = 64.dp)
                    .padding(vertical = Space.m, horizontal = Space.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(painterResource(mode.icon()), contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                Spacer(Modifier.size(Space.xs))
                Text(
                    mode.shortLabel, style = MaterialTheme.typography.labelSmall, color = fg,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** iOS-like grouped list: one rounded container, rows separated by small gaps (Material 3 Expressive). */
@Composable
fun SettingsGroup(title: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.l)) {
        if (title != null) {
            Text(
                title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = Space.l, bottom = Space.s, top = Space.xl),
            )
        }
        Column(
            Modifier.clip(RoundedCornerShape(Radius.group)),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
        if (footer != null) {
            Text(
                footer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Space.l, end = Space.l, top = Space.s),
            )
        }
    }
}

@Composable
private fun RowSurface(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(Radius.row),
        content = content,
    )
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    RowSurface(Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)) {
        RowContent(title, subtitle, icon, enabled) { Switch(checked = checked, onCheckedChange = null, enabled = enabled) }
    }
}

@Composable
fun NavRow(
    title: String,
    value: String? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    onClick: () -> Unit,
) {
    RowSurface(Modifier.clickable(enabled = enabled, onClick = onClick)) {
        RowContent(title, subtitle, icon, enabled) {
            if (value != null) {
                Text(
                    value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp),
                )
                Spacer(Modifier.width(Space.s))
            }
            Icon(painterResource(R.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun <T> ChoiceRow(title: String, option: T, selected: Boolean, enabled: Boolean = true, subtitle: String? = null, onSelect: (T) -> Unit) {
    RowSurface(Modifier.selectable(selected, enabled, Role.RadioButton) { onSelect(option) }) {
        RowContent(title, subtitle, null, enabled) {
            androidx.compose.material3.RadioButton(selected = selected, onClick = null, enabled = enabled)
        }
    }
}

@Composable
private fun RowContent(
    title: String,
    subtitle: String?,
    @DrawableRes icon: Int?,
    enabled: Boolean,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier
            .heightIn(min = 60.dp)
            .padding(horizontal = Space.l, vertical = Space.m)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(Space.l))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(Space.m))
        trailing()
    }
}
