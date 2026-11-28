package app.pods.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Design tokens. Everything visual in the app, popup and widgets pulls from here. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object Radius {
    val card = 28.dp
    val group = 24.dp
    val row = 6.dp
    val popupFloating = 36.dp
}

object Motion {
    fun <T> standard() = spring<T>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
    fun <T> snappy() = spring<T>(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
    const val FADE_MS = 200
}

@Immutable
data class PodsColors(
    val charging: Color,
    val low: Color,
    val ringTrack: Color,
    val art: Color,
    val artShade: Color,
)

val LocalPodsColors = staticCompositionLocalOf {
    PodsColors(Color(0xFF248A3D), Color(0xFFD70015), Color(0x1F000000), Color.White, Color(0xFFE3E3E8))
}

@Composable
fun PodsTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    val podsColors = if (dark) {
        PodsColors(
            charging = Color(0xFF30D158),
            low = Color(0xFFFF6961),
            ringTrack = Color(0x33FFFFFF),
            art = Color(0xFFF2F2F7),
            artShade = Color(0xFFC7C7CC),
        )
    } else {
        PodsColors(
            charging = Color(0xFF248A3D),
            low = Color(0xFFD70015),
            ringTrack = scheme.onSurface.copy(alpha = 0.10f),
            art = Color.White,
            artShade = Color(0xFFD9D9DE),
        )
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalPodsColors provides podsColors) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = Shapes(
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(Radius.group),
                extraLarge = RoundedCornerShape(Radius.card),
            ),
            content = content,
        )
    }
}

object PodsTheme {
    val colors: PodsColors @Composable get() = LocalPodsColors.current
}
