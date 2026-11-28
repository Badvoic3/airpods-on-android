package app.pods.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pods.aap.ControlCommand
import app.pods.aap.MicMode
import app.pods.aap.NoiseMode
import app.pods.app
import app.pods.data.ConflictingApps
import app.pods.data.PopupStyle
import app.pods.data.SwitchingMode
import app.pods.state.BatterySource
import app.pods.state.Capability
import app.pods.state.Link
import app.pods.state.PodsState
import app.pods.ui.Screen
import app.pods.ui.components.BatteryRings
import app.pods.ui.components.ChoiceRow
import app.pods.ui.components.NavRow
import app.pods.ui.components.NoiseModeSelector
import app.pods.ui.components.PodsArt
import app.pods.ui.components.SettingsGroup
import app.pods.ui.components.SwitchRow
import app.pods.ui.theme.Radius
import app.pods.ui.theme.Space
import app.pods.ui.test.pinWidget
import app.pods.ui.test.requestTile
import app.pods.ui.widget.BatteryWidgetReceiver
import app.pods.ui.widget.ControlWidgetReceiver
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(onNavigate: (Screen) -> Unit) {
    val app = LocalContext.current.app
    val state by app.repository.state.collectAsStateWithLifecycle()
    val settings by app.prefs.settings.collectAsStateWithLifecycle()
    val c = app.controller
    val canControl = state.canControl
    var renaming by remember { mutableStateOf(false) }
    var choosingMic by remember { mutableStateOf(false) }
    var choosingRelease by remember { mutableStateOf(false) }
    val conflicts = remember { ConflictingApps.installed(app) }

    fun bool(cmd: ControlCommand) = state.control(cmd.id)?.let { it == ControlCommand.ON }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Space.xxl),
    ) {
        item { Hero(state, onConnect = c::connect) }

        if (conflicts.isNotEmpty()) item {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(Radius.group),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.l),
            ) {
                Text(
                    "${conflicts.joinToString(" and ")} is installed. Only one app can control AirPods at a time — disable or uninstall it if controls don't respond.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(Space.l),
                )
            }
        }

        if (state.model.hasAnc) item {
            Column(Modifier.padding(horizontal = Space.l)) {
                Text(
                    "Noise Control", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = Space.l, bottom = Space.s, top = Space.xl),
                )
                val modes = buildList {
                    if (state.control(ControlCommand.ALLOW_OFF_MODE.id) == ControlCommand.ON) add(NoiseMode.OFF)
                    add(NoiseMode.TRANSPARENCY)
                    if (state.model.hasAdaptive) add(NoiseMode.ADAPTIVE)
                    add(NoiseMode.NOISE_CANCELLATION)
                }
                NoiseModeSelector(state.noiseMode, modes, canControl, onSelect = { c.setNoiseMode(it) })
                if (!canControl) {
                    Text(
                        if (state.capability == Capability.BLE_ONLY) "This phone doesn't allow AirPods controls yet. Battery and ear detection still work."
                        else "Connect your AirPods to change modes.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Space.l, top = Space.s),
                    )
                }
            }
        }

        if (state.noiseMode == NoiseMode.ADAPTIVE && canControl) item {
            SettingsGroup(footer = "Lower lets in more of your surroundings; higher blocks more noise.") {
                AdaptiveSlider(state.control(ControlCommand.ADAPTIVE_STRENGTH.id) ?: 50) { c.setValue(ControlCommand.ADAPTIVE_STRENGTH, it) }
            }
        }

        item {
            SettingsGroup("Audio") {
                SwitchRow(
                    "Conversation Awareness", bool(ControlCommand.CONVERSATION_DETECT) ?: false,
                    { c.setBool(ControlCommand.CONVERSATION_DETECT, it) },
                    subtitle = "Lowers media and lets in voices when you start talking",
                    enabled = canControl,
                )
                SwitchRow(
                    "Personalized Volume", bool(ControlCommand.ADAPTIVE_VOLUME) ?: false,
                    { c.setBool(ControlCommand.ADAPTIVE_VOLUME, it) },
                    subtitle = "Adjusts media volume to your environment",
                    enabled = canControl,
                )
                SwitchRow(
                    "Noise Control with One AirPod", bool(ControlCommand.ONE_BUD_ANC) ?: false,
                    { c.setBool(ControlCommand.ONE_BUD_ANC, it) }, enabled = canControl,
                )
            }
        }

        item {
            SettingsGroup("Controls") {
                NavRow("Press and Hold", subtitle = "Modes, press speed and duration", enabled = canControl) { onNavigate(Screen.PRESS_HOLD) }
                SwitchRow(
                    "Volume Swipe", bool(ControlCommand.VOLUME_SWIPE) ?: true,
                    { c.setBool(ControlCommand.VOLUME_SWIPE, it) },
                    subtitle = "Swipe up or down on the stem", enabled = canControl,
                )
                NavRow(
                    "Microphone", value = MicMode.of(state.control(ControlCommand.MIC_MODE.id) ?: 0).label,
                    enabled = canControl,
                ) { choosingMic = true }
            }
        }

        item {
            SettingsGroup("Ear Detection", footer = "Playback only resumes if it was paused by taking an AirPod out.") {
                SwitchRow(
                    "Pause When Removed", settings.earDetection,
                    { v -> app.prefs.update { it.copy(earDetection = v) } },
                )
                SwitchRow(
                    "Resume When Back In", settings.resumeOnInsert,
                    { v -> app.prefs.update { it.copy(resumeOnInsert = v) } }, enabled = settings.earDetection,
                )
                SwitchRow(
                    "Lower Media While Speaking", settings.conversationDucking,
                    { v -> app.prefs.update { it.copy(conversationDucking = v) } },
                    subtitle = "Used by Conversation Awareness",
                )
            }
        }

        item {
            SettingsGroup(
                "Switching",
                footer = "Apple devices only switch automatically between each other. Once this phone lets go, pick your AirPods in Control Center on your iPhone or Mac.",
            ) {
                ChoiceRow(
                    "Automatic", SwitchingMode.AUTO, settings.switching == SwitchingMode.AUTO,
                    subtitle = "Switch here when you play something on this phone",
                ) { m -> app.prefs.update { it.copy(switching = m) } }
                ChoiceRow(
                    "Only When I Tap Connect", SwitchingMode.MANUAL, settings.switching == SwitchingMode.MANUAL,
                ) { m -> app.prefs.update { it.copy(switching = m) } }
                NavRow(
                    "Let Go When Paused",
                    value = if (settings.autoReleaseMinutes == 0) "Never" else "After ${settings.autoReleaseMinutes} min",
                    subtitle = "Frees your AirPods for your other devices",
                ) { choosingRelease = true }
                SwitchRow(
                    "Let Go When Put in Case", settings.releaseInCase,
                    { v -> app.prefs.update { it.copy(releaseInCase = v) } },
                )
            }
        }

        item {
            SettingsGroup("Popup & Widgets") {
                SwitchRow("Battery Popup", settings.popupEnabled, { v -> app.prefs.update { it.copy(popupEnabled = v) } },
                    subtitle = "When you open the case or connect")
                NavRow(
                    "Popup Style",
                    value = if (settings.popupStyle == PopupStyle.IPHONE) "iPhone" else "Fast Pair",
                    enabled = settings.popupEnabled,
                ) { onNavigate(Screen.POPUP_STYLE) }
                NavRow("Add Battery Widget") { pinWidget(app, BatteryWidgetReceiver::class.java) }
                NavRow("Add Controls Widget") { pinWidget(app, ControlWidgetReceiver::class.java) }
                NavRow("Add Quick Settings Tile") { requestTile(app) }
                if (android.os.Build.VERSION.SDK_INT >= 36) {
                    SwitchRow(
                        "Live Update", settings.liveUpdate, { v -> app.prefs.update { it.copy(liveUpdate = v) } },
                        subtitle = "Show battery in the status bar chip while connected",
                    )
                }
            }
        }

        item {
            SettingsGroup("About") {
                NavRow("Name", value = state.name, enabled = canControl) { renaming = true }
                NavRow("Model", value = state.model.displayName) {}
                state.firmware?.let { NavRow("Firmware", value = it) {} }
                NavRow("Diagnostics", value = when (state.capability) {
                    Capability.FULL -> "Full control"
                    Capability.BLE_ONLY -> "Battery only"
                    Capability.UNKNOWN -> null
                }) { onNavigate(Screen.DIAGNOSTICS) }
                NavRow("Use Different AirPods") {
                    app.prefs.update { it.copy(onboarded = false, deviceAddress = null, fingerprint = null) }
                }
            }
        }
    }

    if (renaming) RenameDialog(state.name, onDismiss = { renaming = false }) { c.rename(it); renaming = false }
    if (choosingRelease) ReleaseDialog(settings.autoReleaseMinutes, onDismiss = { choosingRelease = false }) { m ->
        app.prefs.update { it.copy(autoReleaseMinutes = m) }; choosingRelease = false
    }
    if (choosingMic) MicDialog(MicMode.of(state.control(ControlCommand.MIC_MODE.id) ?: 0), onDismiss = { choosingMic = false }) {
        c.setValue(ControlCommand.MIC_MODE, it.code); choosingMic = false
    }
}

@Composable
private fun Hero(state: PodsState, onConnect: () -> Unit) {
    // Re-render the "x min ago" label once a minute; cheap and only while visible.
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = Space.l, vertical = Space.l),
        shape = RoundedCornerShape(Radius.card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
            PodsArt(Modifier.fillMaxWidth(0.7f).widthIn(max = 320.dp))
            Spacer(Modifier.height(Space.l))
            Text(state.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(
                statusLine(state, tick), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Space.xl))
            BatteryRings(state.battery, Modifier.fillMaxWidth())
            AnimatedVisibility(state.link == Link.NEARBY || state.link == Link.AWAY) {
                Button(onClick = onConnect, modifier = Modifier.padding(top = Space.xl).fillMaxWidth()) {
                    Text("Connect to This Phone")
                }
            }
        }
    }
}

private fun statusLine(s: PodsState, @Suppress("UNUSED_PARAMETER") tick: Int): String {
    val age = ago(s.battery.updatedAt)
    return when (s.link) {
        Link.CONNECTED -> if (s.aapReady) "Connected" else "Connected · limited controls"
        Link.CONNECTING -> "Connecting…"
        Link.NEARBY -> "Nearby · not connected to this phone" + (if (s.battery.source == BatterySource.NEARBY) " · $age" else "")
        Link.AWAY -> if (s.battery.isEmpty) "Not nearby" else "Last seen $age"
        Link.NOT_SET_UP -> "Not set up"
    }
}

private fun ago(t: Long): String {
    if (t == 0L) return "a while ago"
    val m = (System.currentTimeMillis() - t) / 60_000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 24 * 60 -> "${m / 60} h ago"
        else -> "${m / (24 * 60)} d ago"
    }
}

@Composable
private fun AdaptiveSlider(value: Int, onCommit: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = Space.l, vertical = Space.m)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Adaptive Audio", style = MaterialTheme.typography.bodyLarge)
                Text("${v.toInt()}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(value = v, onValueChange = { v = it }, valueRange = 0f..100f, onValueChangeFinished = { onCommit(v.toInt()) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Less noise reduction", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("More", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(current) }
    val valid = text.isNotBlank() && text.trim().toByteArray().size <= 32
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename AirPods") },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, singleLine = true, isError = !valid)
                Text(
                    "Other devices show the new name after they reconnect.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Space.s),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = valid) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ReleaseDialog(current: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Let Go When Paused") },
        text = {
            Column {
                listOf(5, 10, 30, 0).forEach { m ->
                    ChoiceRow(if (m == 0) "Never" else "After $m minutes", m, m == current) { onPick(it) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun MicDialog(current: MicMode, onDismiss: () -> Unit, onPick: (MicMode) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Microphone") },
        text = {
            Column(Modifier.navigationBarsPadding()) {
                MicMode.entries.forEach { m -> ChoiceRow(m.label, m, m == current) { onPick(it) } }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

