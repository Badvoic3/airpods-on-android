package app.pods.media

import android.os.SystemClock
import app.pods.aap.NoiseMode
import app.pods.aap.SpeechLevel

/**
 * Conversational Awareness: when the AirPods hear you speak they ask the *host* to lower media,
 * exactly as an iPhone does. We duck to ~25% and restore the user's volume afterwards.
 *
 * Two signals, because firmware differs:
 *  - Speech levels 01/02 (start) and 03 (stop), as documented for AirPods Pro 2.
 *  - AirPods Pro 3 seen on this project only send "normal" (08/09) levels, but switch themselves to
 *    Transparency while you talk and back afterwards, with a 0x4B message right before each switch.
 *    A Transparency switch preceded by 0x4B is therefore speech; stem presses and our own commands don't send 0x4B.
 *    The 0x4B that trails each switch (milliseconds after it) doesn't count, so a stem press right after a
 *    conversation isn't mistaken for speech.
 */
class ConversationDucker(
    private val media: Player,
    private val enabled: () -> Boolean,
    private val log: (String) -> Unit = {},
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    private enum class Reason { LEVEL, MODE }

    private var savedVolume: Int? = null
    private var reason: Reason? = null
    private var lastSignalAt = Long.MIN_VALUE / 2
    private var lastModeAt = Long.MIN_VALUE / 2

    fun onSpeech(level: SpeechLevel) {
        val t = now()
        if (t - lastModeAt > TRAILING_MS) lastSignalAt = t
        when (level) {
            SpeechLevel.STARTED_SPEAKING, SpeechLevel.STILL_SPEAKING -> duck(Reason.LEVEL)
            SpeechLevel.STOPPED_SPEAKING -> restore()
            // A mode-triggered duck is followed by a "normal" level within milliseconds; don't undo it.
            SpeechLevel.NORMAL -> if (reason == Reason.LEVEL) restore()
            SpeechLevel.UNKNOWN -> Unit
        }
    }

    /** Listening mode reported by the AirPods (raw 0x0D value). */
    fun onModeChange(code: Int) {
        val t = now()
        val fromAirPods = t - lastSignalAt <= SIGNAL_WINDOW_MS
        lastSignalAt = Long.MIN_VALUE / 2
        lastModeAt = t
        when {
            code == NoiseMode.TRANSPARENCY.code && fromAirPods -> duck(Reason.MODE)
            code != NoiseMode.TRANSPARENCY.code && reason == Reason.MODE -> restore()
        }
    }

    private fun duck(why: Reason) {
        if (!enabled() || savedVolume != null || !media.isPlaying) return
        val current = media.volume
        val target = (current * 0.25f).toInt().coerceAtLeast(1)
        if (target >= current) return
        savedVolume = current
        reason = why
        media.volume = target
        log("Conversation: ducked media $current → $target (${why.name.lowercase()})")
    }

    fun restore() {
        val v = savedVolume ?: return
        savedVolume = null
        reason = null
        media.volume = v
        log("Conversation: restored volume $v")
    }

    private companion object {
        const val SIGNAL_WINDOW_MS = 2_500L
        const val TRAILING_MS = 500L
    }
}
