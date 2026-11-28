package app.pods.ui.test

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pods.app
import app.pods.ui.theme.PodsTheme
import app.pods.ui.theme.Radius
import app.pods.ui.theme.Space
import app.pods.ui.widget.BatteryWidget
import app.pods.ui.widget.ControlWidget
import kotlinx.coroutines.delay

/**
 * Walks the user through the checks that need hands (ears, case, iPhone), detects results from app events
 * where possible, and writes everything to a report Claude can read over adb.
 */
@Composable
fun GuidedTestScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.app
    val report = remember { TestReport(ctx) }
    val log by app.repository.log.collectAsStateWithLifecycle()
    var index by remember { mutableIntStateOf(0) }
    val results = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) { report.start(app.repository.state.value) }

    if (index >= GUIDED_STEPS.size) {
        Finished(results, report.file.absolutePath, onBack)
        return
    }
    val step = GUIDED_STEPS[index]

    // Per-step baseline, reset whenever the step changes.
    val since = remember(index) { app.repository.logTotal }
    val startVolume = remember(index) { musicVolume(ctx) }
    var detected by remember(index) { mutableStateOf<String?>(null) }
    @Suppress("UNUSED_VARIABLE") val observeLog = log // recompose on new lines
    val newLogs = app.repository.logsSince(since)

    // Light polling only while this screen is open: playback, volume and widget counts aren't events we own.
    LaunchedEffect(index) {
        val detect = step.detect ?: return@LaunchedEffect
        val mgr = GlanceAppWidgetManager(ctx)
        while (detected == null) {
            val probe = Probe(
                state = app.repository.state.value,
                logs = app.repository.logsSince(since),
                playing = musicPlaying(ctx),
                volume = musicVolume(ctx),
                startVolume = startVolume,
                batteryWidgets = mgr.getGlanceIds(BatteryWidget::class.java).size,
                controlWidgets = mgr.getGlanceIds(ControlWidget::class.java).size,
            )
            detected = detect(probe)
            delay(700)
        }
    }

    fun finish(verdict: String) {
        report.result(step, verdict, detected, newLogs)
        results += "${step.title}: $verdict"
        index++
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(Space.xl),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text("Guided test", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${index + 1} of ${GUIDED_STEPS.size}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(Space.s))
        LinearProgressIndicator(progress = { index / GUIDED_STEPS.size.toFloat() }, modifier = Modifier.fillMaxWidth())

        AnimatedContent(step, label = "step", modifier = Modifier.weight(1f)) { s ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = Space.xxl)) {
                Text(s.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(Space.m))
                Text(s.instruction, style = MaterialTheme.typography.bodyLarge)
                if (s.actionLabel != null && s.action != null) {
                    Spacer(Modifier.height(Space.xl))
                    FilledTonalButton(onClick = { s.action.invoke(app) }) { Text(s.actionLabel) }
                }
                Spacer(Modifier.height(Space.xl))
                val waiting = s.detect != null && detected == null
                Surface(
                    shape = RoundedCornerShape(Radius.group),
                    color = when {
                        detected != null -> PodsTheme.colors.charging.copy(alpha = 0.18f)
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            detected != null -> "✓ Detected: $detected"
                            waiting -> "Waiting for it to happen…"
                            else -> "Check it by eye, then choose a result."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(Space.l),
                    )
                }
                if (newLogs.isNotEmpty()) {
                    Spacer(Modifier.height(Space.l))
                    Text(
                        newLogs.takeLast(4).joinToString("\n") { it.take(90) },
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            OutlinedButton(onClick = { finish("fail") }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Didn't work") }
            Button(onClick = { finish("pass") }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Text(if (detected != null) "Next" else "Worked")
            }
        }
        TextButton(onClick = { finish("skip") }, modifier = Modifier.fillMaxWidth()) { Text("Skip this one") }
    }
}

@Composable
private fun Finished(results: List<String>, path: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(Space.xl)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text("All done", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(Space.m))
            Text("Results are saved. Tell Claude you're done and it will read the report.", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(Space.l))
            results.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(Space.l))
            Text(path, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Close") }
    }
}

private fun musicPlaying(ctx: android.content.Context) =
    ctx.getSystemService(android.media.AudioManager::class.java).isMusicActive
