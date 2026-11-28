package app.pods.ui.popup

import android.content.Intent
import android.graphics.PixelFormat
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.pods.PodsApp
import app.pods.data.PopupStyle
import app.pods.notify.Notifications
import app.pods.service.PopupReason
import app.pods.state.Link
import app.pods.ui.MainActivity
import app.pods.ui.theme.Motion
import app.pods.ui.theme.PodsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shows the battery popup over any app (TYPE_APPLICATION_OVERLAY). Falls back to a heads-up notification
 * when "Display over other apps" isn't granted. Only one popup at a time; it renders live state.
 */
class PopupController(private val app: PodsApp) {
    private val wm = app.getSystemService(WindowManager::class.java)
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null

    fun show(reason: PopupReason, force: Boolean = false, style: PopupStyle? = null) {
        val settings = app.prefs.current
        if (!force && !settings.popupEnabled) return
        val showConnect = app.repository.state.value.link != Link.CONNECTED
        if (!Settings.canDrawOverlays(app)) {
            Notifications.popupFallback(app, app.repository.state.value, showConnect)
            return
        }
        app.repository.log("Popup: $reason (${(style ?: settings.popupStyle)})")
        if (view != null) return // already visible; it updates live

        val navInset = wm.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom
        val o = OverlayOwner().also { it.start() }
        val v = ComposeView(app).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE) { dismissRequested?.invoke(); true } else false }
            setContent {
                PodsTheme {
                    PopupHost(
                        style = style ?: settings.popupStyle,
                        showConnect = showConnect,
                        navInsetPx = navInset,
                        onConnect = { app.controller.connect() },
                        onSettings = {
                            app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        registerDismiss = { dismissRequested = it },
                        onGone = { remove() },
                    )
                }
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM
            fitInsetsTypes = 0
            windowAnimations = 0
            title = "Pods popup"
        }
        runCatching { wm.addView(v, lp) }.onFailure {
            o.stop()
            Notifications.popupFallback(app, app.repository.state.value, showConnect)
            return
        }
        view = v
        owner = o
    }

    private var dismissRequested: (() -> Unit)? = null

    private fun remove() {
        val v = view ?: return
        view = null
        dismissRequested = null
        runCatching { wm.removeView(v) }
        owner?.stop()
        owner = null
    }

    @Composable
    private fun PopupHost(
        style: PopupStyle,
        showConnect: Boolean,
        navInsetPx: Int,
        onConnect: () -> Unit,
        onSettings: () -> Unit,
        registerDismiss: ((() -> Unit)) -> Unit,
        onGone: () -> Unit,
    ) {
        val state by app.repository.state.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val offset = remember { Animatable(1f) } // fraction of own height, 1 = hidden below the screen
        var heightPx by remember { mutableIntStateOf(1) }
        var drag by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        val inset = with(density) { navInsetPx.toDp() }

        fun dismiss() = scope.launch {
            offset.animateTo(1f, Motion.snappy())
            onGone()
        }
        LaunchedEffect(Unit) {
            registerDismiss { dismiss() }
            offset.animateTo(0f, Motion.standard())
        }
        // Auto-dismiss; restarts if the user starts dragging.
        LaunchedEffect(drag) {
            delay(if (style == PopupStyle.IPHONE) 7_000 else 8_000)
            dismiss()
        }
        // Once connected via the popup, it has done its job.
        LaunchedEffect(state.link) {
            if (showConnect && state.link == Link.CONNECTED) { delay(1_500); dismiss() }
        }

        val dragState = rememberDraggableState { delta ->
            scope.launch { offset.snapTo((offset.value + delta / heightPx).coerceIn(0f, 1f)) }
        }
        val mod = Modifier
            .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
            .graphicsLayer { translationY = offset.value * heightPx }
            .draggable(
                dragState, Orientation.Vertical,
                onDragStarted = { drag++ },
                onDragStopped = { v ->
                    if (offset.value > 0.3f || v > 1500f) dismiss() else scope.launch { offset.animateTo(0f, Motion.snappy()) }
                },
            )
        val action = { if (showConnect && state.link != Link.CONNECTED) onConnect() else dismiss() }
        when (style) {
            PopupStyle.IPHONE -> IosStylePopup(state, showConnect && state.link != Link.CONNECTED, { action() }, { dismiss() }, mod, inset)
            PopupStyle.FAST_PAIR -> FastPairStylePopup(
                state, showConnect && state.link != Link.CONNECTED, { action() }, { dismiss() },
                { onSettings(); dismiss() }, mod, inset,
            )
        }
    }
}

/** Minimal lifecycle so Compose can run in a bare WindowManager view. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    fun start() {
        saved.performRestore(Bundle())
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}

