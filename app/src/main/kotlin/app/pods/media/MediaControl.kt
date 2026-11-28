package app.pods.media

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent

/** What ear detection and conversation ducking need from the phone's media; faked in tests. */
interface Player {
    val isPlaying: Boolean
    fun play()
    fun pause()
    /** Media (music) stream volume, in the stream's own steps. */
    var volume: Int
}

/** Play/pause through the active media session. No special permission needed. */
class MediaControl(context: Context) : Player {
    private val audio: AudioManager = context.getSystemService(AudioManager::class.java)

    override val isPlaying: Boolean get() = audio.isMusicActive

    override fun pause() = key(KeyEvent.KEYCODE_MEDIA_PAUSE)
    override fun play() = key(KeyEvent.KEYCODE_MEDIA_PLAY)

    override var volume: Int
        get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(v) = audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)

    private fun key(code: Int) {
        val t = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }
}
