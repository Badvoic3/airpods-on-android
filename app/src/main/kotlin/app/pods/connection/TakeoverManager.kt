package app.pods.connection

import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import app.pods.PodsApp
import app.pods.data.SwitchingMode
import app.pods.state.Link

/**
 * Automatic switching, Apple-style: when you start playing something on this phone while your AirPods are
 * in your ears but connected to another device (iPhone/iPad/Mac), take them over.
 *
 * Apple devices don't reclaim AirPods from a non-iCloud device on their own, so PodsService also auto-releases
 * them (after a pause, or when cased) to let the user pick them again on the iPhone/Mac.
 * Uses AudioManager's playback callback — no polling, no extra permission.
 */
class TakeoverManager(private val app: PodsApp) {
    private val audio = app.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var wasPlaying = false
    private var lastAttemptAt = 0L

    private val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            val playing = audio.isMusicActive
            if (playing && !wasPlaying) onPlaybackStarted()
            wasPlaying = playing
        }
    }

    fun start() {
        audio.registerAudioPlaybackCallback(callback, main)
    }

    private fun onPlaybackStarted() {
        val settings = app.prefs.current
        if (settings.switching != SwitchingMode.AUTO || settings.deviceAddress == null) return
        val state = app.repository.state.value
        if (state.link == Link.CONNECTED || state.link == Link.CONNECTING) return
        // Only when we've seen the AirPods in someone's ears very recently — i.e. they're being worn right now.
        if (!state.nearbyInEar || app.repository.lastAdvertAgeMs() > 60_000) return
        val now = System.currentTimeMillis()
        if (now - lastAttemptAt < 20_000) return
        lastAttemptAt = now
        app.repository.log("Auto takeover: playback started on this phone")
        app.controller.connect()
    }
}
