package app.pods.ui.test

import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.util.Log
import app.pods.PodsApp
import app.pods.R
import app.pods.aap.ControlCommand
import app.pods.data.PopupStyle
import app.pods.service.PopupReason
import app.pods.state.BatterySource
import app.pods.state.Link
import app.pods.state.PodsState
import app.pods.ui.tile.NoiseTileService
import app.pods.ui.widget.BatteryWidgetReceiver
import app.pods.ui.widget.ControlWidgetReceiver
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What a step's detector can look at. */
data class Probe(
    val state: PodsState,
    /** App log lines produced since the step started. */
    val logs: List<String>,
    val playing: Boolean,
    val volume: Int,
    val startVolume: Int,
    val batteryWidgets: Int,
    val controlWidgets: Int,
)

class TestStep(
    val id: String,
    val title: String,
    val instruction: String,
    val actionLabel: String? = null,
    val action: ((PodsApp) -> Unit)? = null,
    /** Returns a description of what was detected, or null while still waiting. Null detector = judge by eye. */
    val detect: ((Probe) -> String?)? = null,
)

private fun List<String>.any(s: String) = any { it.contains(s) }
private fun List<String>.firstWith(s: String) = firstOrNull { it.contains(s) }

val GUIDED_STEPS = listOf(
    TestStep(
        "music", "Start some music",
        "Play a song in Spotify, YouTube Music or any player, with both AirPods in your ears.",
        detect = { p -> if (p.playing && p.state.link == Link.CONNECTED) "Music is playing through the AirPods" else null },
    ),
    TestStep(
        "ear_one_out", "Take one AirPod out",
        "Take ONE AirPod out of your ear and hold it.",
        detect = { p -> p.logs.firstWith("Ear: paused")?.let { "Paused automatically" } },
    ),
    TestStep(
        "ear_one_in", "Put it back",
        "Put that AirPod back in your ear.",
        detect = { p -> p.logs.firstWith("Ear: resumed")?.let { "Resumed automatically" } },
    ),
    TestStep(
        "ear_both", "Both out, then both in",
        "Take BOTH AirPods out, wait 3 seconds, then put both back in.",
        detect = { p -> if (p.logs.any("Ear: paused") && p.logs.any("Ear: resumed")) "Paused, then resumed" else null },
    ),
    TestStep(
        "stem_hold", "Press and hold the stem",
        "Press and hold either stem until you hear the chime. The noise mode should change.",
        detect = { p ->
            val ours = p.logs.any("→ 04 00 04 00 09 00 0D")
            p.logs.firstWith("← 04 00 04 00 09 00 0D")?.takeIf { !ours }?.let { "AirPods switched to ${p.state.noiseMode?.label}" }
        },
    ),
    TestStep(
        "stem_volume", "Swipe the stem",
        "Swipe up or down on a stem to change the volume.",
        detect = { p -> if (p.volume != p.startVolume) "Volume changed ${p.startVolume} → ${p.volume}" else null },
    ),
    TestStep(
        "conversation", "Conversation Awareness",
        "Tap the button to turn Conversation Awareness on, keep music playing, then talk out loud for about 5 seconds.",
        actionLabel = "Turn it on",
        action = { it.controller.setBool(ControlCommand.CONVERSATION_DETECT, true) },
        detect = { p -> p.logs.firstWith("Conversation: ducked")?.let { "Media was lowered while you spoke" } },
    ),
    TestStep(
        "popup_iphone", "iPhone-style popup",
        "Tap the button. Check the card looks right, the battery numbers are sensible, and swiping down dismisses it.",
        actionLabel = "Show popup",
        action = { it.popup.show(PopupReason.TEST, force = true, style = PopupStyle.IPHONE) },
    ),
    TestStep(
        "popup_fastpair", "Fast Pair-style popup",
        "Tap the button and check the bottom sheet the same way.",
        actionLabel = "Show popup",
        action = { it.popup.show(PopupReason.TEST, force = true, style = PopupStyle.FAST_PAIR) },
    ),
    TestStep(
        "widget_battery", "Battery widget",
        "Tap the button and add the battery widget to your home screen. Come back here afterwards.",
        actionLabel = "Add widget",
        action = { pinWidget(it, BatteryWidgetReceiver::class.java) },
        detect = { p -> if (p.batteryWidgets > 0) "Widget added" else null },
    ),
    TestStep(
        "widget_control", "Controls widget",
        "Add the controls widget, then go to the home screen and tap a noise mode on it. Come back here afterwards.",
        actionLabel = "Add widget",
        action = { pinWidget(it, ControlWidgetReceiver::class.java) },
        detect = { p -> if (p.controlWidgets > 0 && p.logs.any("→ 04 00 04 00 09 00 0D")) "Widget added and changed the mode" else null },
    ),
    TestStep(
        "tile", "Quick Settings tile",
        "Tap the button to add the AirPods tile, then pull down Quick Settings and tap the tile.",
        actionLabel = "Add tile",
        action = { requestTile(it) },
        detect = { p -> p.logs.firstWith("→ 04 00 04 00 09 00 0D")?.let { "Tile changed the noise mode" } },
    ),
    TestStep(
        "case_popup", "Case popup",
        "Put both AirPods in the case and close the lid. Wait 10 seconds, then open the lid next to the phone with the screen on.",
        detect = { p -> p.logs.firstWith("Popup: LID_OPENED")?.let { "Popup appeared when the lid opened" }
            ?: p.logs.firstWith("Popup: CONNECTED")?.let { "Popup appeared on connect" } },
    ),
    TestStep(
        "nearby", "Battery while on iPhone",
        "Put the AirPods in your ears and connect them to your iPhone (Control Center → AirPods). Wait about a minute.",
        detect = { p ->
            if (p.state.link == Link.NEARBY && p.state.battery.source == BatterySource.NEARBY)
                "Nearby battery L ${p.state.battery.left?.percent} R ${p.state.battery.right?.percent}" else null
        },
    ),
    TestStep(
        "takeover_auto", "Switch by pressing play",
        "With the AirPods in your ears and connected to the iPhone, start music on THIS phone.",
        detect = { p -> if (p.logs.any("Auto takeover") && p.logs.any("Link: CONNECTED")) "Took over from the iPhone" else null },
    ),
    TestStep(
        "takeover_button", "Switch with Connect",
        "Move the AirPods back to the iPhone in Control Center. Then tap the button.",
        actionLabel = "Connect",
        action = { it.controller.connect() },
        detect = { p -> if (p.logs.any("Link: CONNECTED")) "Connected to this phone" else null },
    ),
    TestStep(
        "release", "Hand back to iPhone",
        "Pause the music and put both AirPods in the case with the lid open. Wait 10 seconds, then pick the AirPods on the iPhone in Control Center.",
        detect = { p ->
            p.logs.firstWith("Release: audio link still up")?.let { "Couldn't disconnect (this phone blocks it)" }
                ?: if (p.logs.any("Releasing AirPods") && p.state.link != Link.CONNECTED) "Released" else null
        },
    ),
)

fun pinWidget(app: PodsApp, receiver: Class<*>) {
    val mgr = app.getSystemService(AppWidgetManager::class.java)
    if (mgr.isRequestPinAppWidgetSupported) mgr.requestPinAppWidget(ComponentName(app, receiver), null, null)
}

fun requestTile(app: PodsApp) {
    if (Build.VERSION.SDK_INT < 33) return
    val sbm = app.getSystemService(StatusBarManager::class.java)
    sbm.requestAddTileService(
        ComponentName(app, NoiseTileService::class.java),
        app.getString(R.string.tile_label),
        Icon.createWithResource(app, R.drawable.ic_stat_pods),
        app.mainExecutor,
    ) { result -> app.repository.log("Tile request result: $result") }
}

/** Appends results to a plain-text report (and logcat tag PodsTest) so they survive app restarts. */
class TestReport(context: Context) {
    val file: File = File(context.getExternalFilesDir(null), "pods-test-report.txt")
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun start(state: PodsState) {
        file.parentFile?.mkdirs()
        write(
            "=== Guided test ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())} ===\n" +
                "device=${Build.MANUFACTURER} ${Build.MODEL} sdk=${Build.VERSION.SDK_INT} " +
                "airpods=${state.model.displayName} '${state.name}' capability=${state.capability} link=${state.link}\n",
        )
    }

    fun result(step: TestStep, verdict: String, detected: String?, recentLogs: List<String>) {
        val sb = StringBuilder("${fmt.format(Date())}  ${step.id.padEnd(16)} ${verdict.uppercase().padEnd(5)}  ${detected ?: "-"}\n")
        if (verdict != "pass") recentLogs.takeLast(25).forEach { sb.append("      | ").append(it).append('\n') }
        write(sb.toString())
    }

    fun note(text: String) = write("${fmt.format(Date())}  $text\n")

    private fun write(s: String) {
        runCatching { file.appendText(s) }
        s.lineSequence().filter { it.isNotBlank() }.forEach { Log.i("PodsTest", it) }
    }
}

fun musicVolume(context: Context) = context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC)
