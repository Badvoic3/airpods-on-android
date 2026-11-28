package app.pods.media

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent

/** Play/pause through the active media session. No special permission needed. */
class MediaControl(context: Context) {
    val audio: AudioManager = context.getSystemService(AudioManager::class.java)

    val isPlaying: Boolean get() = audio.isMusicActive

    fun pause() = key(KeyEvent.KEYCODE_MEDIA_PAUSE)
    fun play() = key(KeyEvent.KEYCODE_MEDIA_PLAY)

    private fun key(code: Int) {
        val t = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }
}
