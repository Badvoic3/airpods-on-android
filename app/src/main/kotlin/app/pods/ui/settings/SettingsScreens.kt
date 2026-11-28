package app.pods.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pods.R
import app.pods.aap.ControlCommand
import app.pods.aap.NoiseMode
import app.pods.aap.Step
import app.pods.aap.toHex
import app.pods.app
import app.pods.presence.BleScanner
import app.pods.data.PopupStyle
import app.pods.service.PopupReason
import app.pods.state.PodsState
import app.pods.ui.components.ChoiceRow
import app.pods.ui.components.NavRow
import app.pods.ui.components.SettingsGroup
import app.pods.ui.components.icon
import app.pods.ui.popup.FastPairStylePopup
import app.pods.ui.popup.IosStylePopup
import app.pods.ui.theme.Radius
import app.pods.ui.theme.Space

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), contentDescription = "Back") }
                },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = Space.xxl), content = content)
    }
}

@Composable
fun PressHoldScreen(onBack: () -> Unit) {
    val app = LocalContext.current.app
    val state by app.repository.state.collectAsStateWithLifecycle()
    val c = app.controller
    val settings by app.prefs.settings.collectAsStateWithLifecycle()
    val cycle = settings.cycleModes

    SubScreen("Noise Control & Press", onBack) {
        item {
            SettingsGroup("Switch Between", footer = "Pick at least two. Used when you press and hold the stem, and by the tile, widget and notification.") {
                NoiseMode.entries.filter { it != NoiseMode.ADAPTIVE || state.model.hasAdaptive }.forEach { mode ->
                    val checked = mode in cycle
                    val canUncheck = cycle.size > 2
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(Radius.row),
                        modifier = Modifier.fillMaxWidth().toggleable(
                            value = checked, enabled = !checked || canUncheck, role = Role.Checkbox,
                        ) { on -> c.setCycleModes(if (on) cycle + mode else cycle - mode) },
                    ) {
                        Row(Modifier.padding(horizontal = Space.l, vertical = Space.m), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(mode.icon()), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.padding(start = Space.l))
                            Text(mode.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Checkbox(checked = checked, onCheckedChange = null, enabled = !checked || canUncheck)
                        }
                    }
                }
            }
        }
        item { StepGroup("Press Speed", "Default", "Slower", "Slowest", state, ControlCommand.DOUBLE_CLICK_INTERVAL) }
        item { StepGroup("Press and Hold Duration", "Default", "Shorter", "Shortest", state, ControlCommand.CLICK_HOLD_INTERVAL) }
        item { StepGroup("Volume Swipe Speed", "Default", "Longer", "Longest", state, ControlCommand.VOLUME_SWIPE_INTERVAL) }
    }
}

@Composable
private fun StepGroup(title: String, a: String, b: String, cLabel: String, state: PodsState, cmd: ControlCommand) {
    val app = LocalContext.current.app
    val current = Step.of(state.control(cmd.id) ?: 0)
    SettingsGroup(title) {
        listOf(Step.DEFAULT to a, Step.SLOWER to b, Step.SLOWEST to cLabel).forEach { (step, label) ->
            ChoiceRow(label, step, step == current, enabled = state.canControl) { app.controller.setValue(cmd, it.code) }
        }
    }
}

@Composable
fun PopupStyleScreen(onBack: () -> Unit) {
    val app = LocalContext.current.app
    val settings by app.prefs.settings.collectAsStateWithLifecycle()
    val state by app.repository.state.collectAsStateWithLifecycle()
    val canOverlay = android.provider.Settings.canDrawOverlays(LocalContext.current)
    val ctx = LocalContext.current

    SubScreen("Popup Style", onBack) {
        item {
            Column(Modifier.padding(horizontal = Space.l), verticalArrangement = Arrangement.spacedBy(Space.l)) {
                StyleOption(
                    "iPhone", "Floating card with large art and battery rings",
                    settings.popupStyle == PopupStyle.IPHONE,
                    onSelect = { app.prefs.update { it.copy(popupStyle = PopupStyle.IPHONE) } },
                ) { IosStylePopup(state, showConnect = false, onAction = {}, onDismiss = {}) }
                StyleOption(
                    "Fast Pair", "Material sheet docked to the bottom edge",
                    settings.popupStyle == PopupStyle.FAST_PAIR,
                    onSelect = { app.prefs.update { it.copy(popupStyle = PopupStyle.FAST_PAIR) } },
                ) { FastPairStylePopup(state, showConnect = false, onAction = {}, onDismiss = {}, onSettings = {}) }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(Space.l), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                FilledTonalButton(onClick = { app.popup.show(PopupReason.TEST, force = true) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Show Test Popup")
                }
                if (!canOverlay) {
                    OutlinedButton(
                        onClick = {
                            ctx.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:${ctx.packageName}"),
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Allow Display Over Other Apps") }
                    Text(
                        "Without it, the popup appears as a notification instead.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleOption(title: String, subtitle: String, selected: Boolean, onSelect: () -> Unit, preview: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(Radius.card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect),
    ) {
        Column(Modifier.padding(Space.l)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected, onClick = null)
                Column(Modifier.padding(start = Space.m)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(Space.l))
            // Non-interactive live preview of the real popup component.
            Box(Modifier.fillMaxWidth()) { preview() }
        }
    }
}

@Composable
fun DiagnosticsScreen(onBack: () -> Unit, onGuidedTest: () -> Unit) {
    val app = LocalContext.current.app
    val state by app.repository.state.collectAsStateWithLifecycle()
    val settings by app.prefs.settings.collectAsStateWithLifecycle()
    val log by app.repository.log.collectAsStateWithLifecycle()
    val advert = app.nearby.lastAdvert

    SubScreen("Diagnostics", onBack) {
        item {
            SettingsGroup(footer = "Walks you through the checks that need your hands, and saves the results for Claude to read.") {
                NavRow("Run Guided Test", subtitle = "About 10 minutes · AirPods, case and iPhone needed", onClick = onGuidedTest)
            }
        }
        item {
            SettingsGroup("Status") {
                NavRow("AirPods controls", value = state.capability.name.lowercase().replace('_', ' ')) {}
                NavRow("Link", value = state.link.name.lowercase().replace('_', ' ')) {}
                NavRow("Model code", value = advert?.let { "%04X".format(it.modelCode) } ?: "—") {}
                NavRow("Proximity keys", value = if (app.prefs.irk != null && app.prefs.encKey != null) "stored" else "not yet") {}
                NavRow("Fingerprint", value = settings.fingerprint ?: "not learned", subtitle = "Tap to re-learn next time the case opens nearby") {
                    app.nearby.forgetFingerprint()
                }
                NavRow("Scan Nearby for 12 s", subtitle = "Logs every Apple Bluetooth advert the phone hears") {
                    BleScanner.diagnosticScan(app)
                }
            }
        }
        item {
            SettingsGroup("Last advert", footer = advert?.let { "RSSI ${app.nearby.lastRssi} dBm" }) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Text(
                        advert?.raw?.toHex() ?: "No advert received yet",
                        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(Space.l),
                    )
                }
            }
        }
        item {
            Text(
                "Packet log", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = Space.xxl, top = Space.xl, bottom = Space.s),
            )
        }
        items(log.reversed()) { line ->
            Text(
                line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = Space.xl, vertical = 2.dp),
            )
        }
    }
}
