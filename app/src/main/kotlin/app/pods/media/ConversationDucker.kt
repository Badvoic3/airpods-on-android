package app.pods.media

import android.media.AudioManager
import app.pods.aap.SpeechLevel

/**
 * Conversational Awareness: when the AirPods hear you speak they ask the *host* to lower media,
 * exactly as an iPhone does. We duck to ~25% and restore the user's volume afterwards.
 */
class ConversationDucker(
    private val media: MediaControl,
    private val enabled: () -> Boolean,
    private val log: (String) -> Unit = {},
) {
    private var savedVolume: Int? = null

    fun onSpeech(level: SpeechLevel) {
        val audio = media.audio
        when (level) {
            SpeechLevel.STARTED_SPEAKING, SpeechLevel.STILL_SPEAKING -> {
                if (!enabled() || savedVolume != null || !media.isPlaying) return
                val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                savedVolume = current
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (current * 0.25f).toInt().coerceAtLeast(1), 0)
                log("Conversation: ducked media $current → ${(current * 0.25f).toInt().coerceAtLeast(1)}")
            }
            SpeechLevel.STOPPED_SPEAKING, SpeechLevel.NORMAL -> restore()
            SpeechLevel.UNKNOWN -> Unit
        }
    }

    fun restore() {
        val v = savedVolume ?: return
        savedVolume = null
        media.audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
        log("Conversation: restored volume $v")
    }
}
