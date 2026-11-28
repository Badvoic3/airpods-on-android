package app.pods.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pods.app
import app.pods.presence.BleScanner
import app.pods.service.PodsService
import app.pods.ui.home.HomeScreen
import app.pods.ui.onboarding.OnboardingScreen
import app.pods.ui.settings.DiagnosticsScreen
import app.pods.ui.settings.PopupStyleScreen
import app.pods.ui.settings.PressHoldScreen
import app.pods.ui.test.GuidedTestScreen
import app.pods.ui.theme.PodsTheme

enum class Screen { HOME, PRESS_HOLD, POPUP_STYLE, DIAGNOSTICS, GUIDED_TEST }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            PodsTheme {
                // Surface sets the default content colour; without it text falls back to black.
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Root() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        BleScanner.refresh(this)
        app.repository.expireNearby()
        PodsService.ensureRunningIfConnected(this)
    }
}

@Composable
private fun Root() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val settings by ctx.app.prefs.settings.collectAsStateWithLifecycle()
    if (!settings.onboarded || settings.deviceAddress == null) {
        OnboardingScreen()
        return
    }
    val stack = remember { mutableStateListOf(Screen.HOME) }
    val push: (Screen) -> Unit = { stack.add(it) }
    val pop: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.size > 1, onBack = pop)

    AnimatedContent(
        targetState = stack.last(),
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            (slideInHorizontally(tween(280)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(200))) togetherWith
                (slideOutHorizontally(tween(280)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(160)))
        },
        label = "nav",
    ) { screen ->
        when (screen) {
            Screen.HOME -> HomeScreen(onNavigate = push)
            Screen.PRESS_HOLD -> PressHoldScreen(onBack = pop)
            Screen.POPUP_STYLE -> PopupStyleScreen(onBack = pop)
            Screen.DIAGNOSTICS -> DiagnosticsScreen(onBack = pop, onGuidedTest = { push(Screen.GUIDED_TEST) })
            Screen.GUIDED_TEST -> GuidedTestScreen(onBack = pop)
        }
    }
}
