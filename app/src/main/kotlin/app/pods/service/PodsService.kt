package app.pods.service

import android.annotation.SuppressLint
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.IBinder
import android.util.Log
import app.pods.aap.AapMessage
import app.pods.aap.AapPackets
import app.pods.aap.ControlCommand
import app.pods.aap.EarState
import app.pods.aap.ProximityAdvert
import app.pods.app
import app.pods.bt.AapConnection
import app.pods.media.ConversationDucker
import app.pods.media.EarDetectionController
import app.pods.media.MediaControl
import app.pods.notify.Notifications
import app.pods.presence.BleScanner
import app.pods.state.Capability
import app.pods.state.Link
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Runs only while the AirPods are connected to this phone (or while taking them over).
 * Holds the AAP link; everything is event driven.
 */
@SuppressLint("MissingPermission")
class PodsService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val graph get() = app
    private val repo get() = graph.repository
    private val link get() = graph.audioLink
    private lateinit var media: MediaControl
    private lateinit var ear: EarDetectionController
    private lateinit var ducker: ConversationDucker

    private var connection: AapConnection? = null
    private var connectJob: Job? = null
    private var shownPopupThisSession = false
    private var releaseJob: Job? = null
    private var caseJob: Job? = null

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) = scheduleIdleRelease()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        media = MediaControl(this)
        ear = EarDetectionController(
            media, { graph.prefs.current.earDetection }, { graph.prefs.current.resumeOnInsert }, log = repo::log,
        )
        ducker = ConversationDucker(media, { graph.prefs.current.conversationDucking }, log = repo::log)
        startForeground(
            Notifications.STATUS_ID,
            Notifications.status(this, repo.state.value, graph.prefs.current.liveUpdate),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        graph.controller.attach(this)
        media.audio.registerAudioPlaybackCallback(playbackCallback, Handler(mainLooper))
        observeForNotification()
    }

    @OptIn(FlowPreview::class)
    private fun observeForNotification() = scope.launch {
        combine(repo.state, graph.prefs.settings) { s, p -> s to p.liveUpdate }
            .distinctUntilChanged()
            .debounce(250)
            .collect { (s, live) -> Notifications.updateStatus(this@PodsService, s, live) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_LINK_UP, null -> onLinkUp()
            ACTION_TAKEOVER -> takeover()
            ACTION_LINK_DOWN -> onLinkDown()
            ACTION_STOP -> shutdown()
        }
        return START_NOT_STICKY
    }

    private val device get() = link.device(graph.prefs.current.deviceAddress)

    private fun onLinkUp() {
        val d = device ?: return shutdown()
        if (link.isAudioConnected(d)) repo.setLink(Link.CONNECTED) else repo.setLink(Link.CONNECTING)
        ensureAap()
        scheduleIdleRelease()
        BleScanner.refresh(this)
        // What Android itself (and Samsung's Batteries widget) sees, reported by the AirPods over HFP.
        scope.launch {
            delay(5_000)
            val sys = runCatching { BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(d) as Int }.getOrNull()
            repo.log("System battery level: ${sys ?: "unavailable"}")
        }
    }

    private fun onLinkDown() {
        val d = device
        if (d != null && link.isAudioConnected(d)) return
        val wasInEar = repo.state.value.let { it.primaryEar == EarState.IN_EAR || it.secondaryEar == EarState.IN_EAR }
        if (wasInEar) Notifications.movedAway(this, repo.state.value.name)
        shutdown()
    }

    /** Opens the AAP channel with a short bounded retry. Falls back to BLE-only mode if the stack refuses it. */
    private fun ensureAap(onReady: (() -> Unit)? = null) {
        if (connection?.isOpen == true) { onReady?.invoke(); return }
        if (connectJob?.isActive == true) return
        val d = device ?: return
        val adapter = link.adapter ?: return
        connectJob = scope.launch {
            for (wait in longArrayOf(0, 1500, 4000)) {
                delay(wait)
                val c = AapConnection(
                    adapter, d, scope,
                    onPacket = { incoming, bytes -> repo.log(if (incoming) "←" else "→", bytes) },
                    onMessage = { msg -> scope.launch { handle(msg) } },
                    onClosed = { err -> scope.launch { onAapClosed(err) } },
                )
                try {
                    c.open()
                    connection = c
                    repo.setCapability(Capability.FULL)
                    repo.setAapReady(true)
                    repo.log("AAP connected")
                    onReady?.invoke()
                    return@launch
                } catch (t: Throwable) {
                    repo.log("AAP connect failed: ${t.message}")
                    Log.w(TAG, "AAP connect failed", t)
                    if (t is UnsupportedOperationException) break
                }
            }
            repo.setCapability(Capability.BLE_ONLY)
            onReady?.invoke()
        }
    }

    private fun onAapClosed(err: Throwable?) {
        connection = null
        repo.setAapReady(false)
        ducker.restore()
        ear.reset()
        repo.log("AAP closed ${err?.message ?: ""}")
        val d = device
        if (d != null && link.isAudioConnected(d)) {
            scope.launch { delay(2000); ensureAap() }
        }
    }

    private fun handle(msg: AapMessage) {
        repo.onAap(msg)
        when (msg) {
            is AapMessage.EarDetection -> {
                ear.onEarState(msg.primary, msg.secondary)
                onCaseState(msg.primary == EarState.IN_CASE && msg.secondary == EarState.IN_CASE)
            }
            is AapMessage.Conversation -> ducker.onSpeech(msg.level)
            is AapMessage.Battery -> if (!shownPopupThisSession && repo.state.value.link == Link.CONNECTED) {
                shownPopupThisSession = true
                graph.popup.show(PopupReason.CONNECTED)
            }
            else -> Unit
        }
    }

    /** BLE-only fallback for phones without L2CAP: ear detection from adverts while audio is connected. */
    fun onAdvert(a: ProximityAdvert) {
        if (connection?.isOpen == true || repo.state.value.link != Link.CONNECTED) return
        fun s(inEar: Boolean) = if (inEar) EarState.IN_EAR else EarState.OUT_OF_EAR
        ear.onEarState(s(a.leftInEar), s(a.rightInEar))
    }

    /**
     * Take the AirPods from an iPhone/iPad/Mac: open AAP (brings up the ACL link), claim ownership,
     * and ask for audio. The AirPods then route audio here, exactly like moving between Apple devices.
     */
    private fun takeover() {
        val d = device ?: return shutdown()
        if (link.isAudioConnected(d) && connection?.isOpen == true) return
        repo.setLink(Link.CONNECTING)
        link.tryConnectAudio(d)
        ensureAap {
            connection?.write(AapPackets.control(ControlCommand.OWNS_CONNECTION, 0x01))
            scope.launch {
                repeat(20) {
                    if (link.isAudioConnected(d)) {
                        repo.setLink(Link.CONNECTED)
                        scheduleIdleRelease()
                        return@launch
                    }
                    if (it == 4) link.tryConnectAudio(d)
                    delay(500)
                }
                repo.log("Takeover: audio did not come up")
                Notifications.takeoverFailed(this@PodsService, repo.state.value.name)
                shutdown()
            }
        }
    }

    fun send(packet: ByteArray): Boolean = connection?.write(packet) == true

    /**
     * Apple devices won't take AirPods back from a non-iCloud device by themselves, so we let go:
     * after [AppSettings.autoReleaseMinutes] without playback, or when both AirPods are back in the case.
     */
    private fun scheduleIdleRelease() {
        val minutes = graph.prefs.current.autoReleaseMinutes
        if (media.isPlaying || minutes <= 0 || repo.state.value.link != Link.CONNECTED) {
            releaseJob?.cancel()
            releaseJob = null
            return
        }
        if (releaseJob?.isActive == true) return
        releaseJob = scope.launch {
            delay(minutes * 60_000L)
            release("paused for $minutes min")
        }
    }

    private fun onCaseState(bothInCase: Boolean) {
        caseJob?.cancel()
        if (!bothInCase || !graph.prefs.current.releaseInCase) return
        caseJob = scope.launch {
            delay(4_000) // ignore a quick drop-in / take-out
            release("both AirPods in the case")
        }
    }

    private fun release(reason: String) {
        val d = device ?: return
        repo.log("Releasing AirPods: $reason")
        connection?.write(AapPackets.control(ControlCommand.OWNS_CONNECTION, 0x00))
        link.tryDisconnectAudio(d)
        scope.launch {
            delay(3_000)
            if (link.isAudioConnected(d)) {
                repo.log("Release: audio link still up (disconnect is privileged on this phone)")
            } else {
                shutdown()
            }
        }
    }

    private fun shutdown() {
        connection?.close()
        connection = null
        ducker.restore()
        repo.setLink(if (graph.prefs.current.deviceAddress == null) Link.NOT_SET_UP else Link.NEARBY)
        repo.persistSnapshot()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        graph.controller.detach(this)
        media.audio.unregisterAudioPlaybackCallback(playbackCallback)
        connection?.close()
        scope.cancel()
        BleScanner.refresh(this)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PodsService"
        const val ACTION_LINK_UP = "app.pods.LINK_UP"
        const val ACTION_LINK_DOWN = "app.pods.LINK_DOWN"
        const val ACTION_TAKEOVER = "app.pods.TAKEOVER"
        const val ACTION_STOP = "app.pods.STOP"

        /** After an update, force-stop or reboot the AirPods may already be connected with no service running. */
        @SuppressLint("MissingPermission")
        fun ensureRunningIfConnected(context: Context) {
            val app = context.app
            if (app.controller.serviceRunning) return
            val d = app.audioLink.device(app.prefs.current.deviceAddress) ?: return
            if (runCatching { app.audioLink.isAudioConnected(d) }.getOrDefault(false)) start(context, ACTION_LINK_UP)
        }

        fun start(context: Context, action: String) {
            // Nothing to tear down if we aren't running; avoid spinning up a service just to stop it.
            if (action == ACTION_LINK_DOWN && !context.app.controller.serviceRunning) {
                context.app.repository.setLink(app.pods.state.Link.AWAY)
                return
            }
            val i = Intent(context, PodsService::class.java).setAction(action)
            runCatching { context.startForegroundService(i) }
                .onFailure { Log.w(TAG, "could not start service for $action", it) }
        }
    }
}

enum class PopupReason { CONNECTED, LID_OPENED, TEST }
