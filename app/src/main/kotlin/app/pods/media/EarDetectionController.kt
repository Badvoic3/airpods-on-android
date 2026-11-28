package app.pods.media

import app.pods.aap.EarState

/**
 * iPhone-style automatic ear detection.
 * - Take an AirPod out → pause. Put it back → resume, but only if *we* paused and within [resumeWindowMs].
 * - Listening with one AirPod and take it out → pause; put it back → resume.
 */
class EarDetectionController(
    private val media: MediaControl,
    private val enabled: () -> Boolean,
    private val resumeEnabled: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    private val resumeWindowMs: Long = 3 * 60_000L,
    private val log: (String) -> Unit = {},
) {
    private var lastCount: Int? = null
    private var pausedByUs = false
    private var pausedAt = 0L
    private var countWhenPaused = 0

    fun onEarState(primary: EarState, secondary: EarState) {
        val count = listOf(primary, secondary).count { it == EarState.IN_EAR }
        val prev = lastCount
        lastCount = count
        if (prev == null || prev == count || !enabled()) return

        if (count < prev) {
            if (media.isPlaying) {
                media.pause()
                log("Ear: paused ($count in ear)")
                pausedByUs = true
                pausedAt = now()
                countWhenPaused = prev
            }
        } else if (pausedByUs && count >= countWhenPaused) {
            pausedByUs = false
            if (resumeEnabled() && now() - pausedAt <= resumeWindowMs && !media.isPlaying) {
                media.play()
                log("Ear: resumed ($count in ear)")
            }
        }
    }

    /** User pressed play themselves, or the link dropped: forget pending resume. */
    fun reset() {
        lastCount = null
        pausedByUs = false
    }
}
