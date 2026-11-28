package app.pods.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import app.pods.ui.theme.PodsTheme

/**
 * Original, minimal line-and-fill illustration of in-ear buds and a charging case.
 * Drawn in code: crisp at any size, tiny, themable, and not Apple artwork.
 */
@Composable
fun PodsArt(
    modifier: Modifier = Modifier,
    showCase: Boolean = true,
    leftActive: Boolean = true,
    rightActive: Boolean = true,
) {
    val c = PodsTheme.colors
    Canvas(modifier.aspectRatio(if (showCase) 1.6f else 1.1f)) {
        val w = size.width
        val h = size.height
        val budsWidth = if (showCase) w * 0.55f else w
        drawBud(Offset(budsWidth * 0.30f, h * 0.42f), h * 0.34f, mirror = false, c.art, c.artShade, alpha = if (leftActive) 1f else 0.35f)
        drawBud(Offset(budsWidth * 0.70f, h * 0.42f), h * 0.34f, mirror = true, c.art, c.artShade, alpha = if (rightActive) 1f else 0.35f)
        if (showCase) drawCase(Offset(w * 0.60f, h * 0.22f), Size(w * 0.36f, h * 0.58f), c.art, c.artShade)
    }
}

private fun DrawScope.drawBud(center: Offset, scale: Float, mirror: Boolean, fill: Color, shade: Color, alpha: Float) {
    val dir = if (mirror) -1f else 1f
    rotate(degrees = 12f * dir, pivot = center) {
        // Stem
        val stemW = scale * 0.22f
        val stemH = scale * 0.95f
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(fill, shade), startX = center.x - stemW / 2, endX = center.x + stemW / 2),
            topLeft = Offset(center.x - stemW / 2, center.y),
            size = Size(stemW, stemH),
            cornerRadius = CornerRadius(stemW / 2),
            alpha = alpha,
        )
        // Head
        val r = scale * 0.36f
        val head = Offset(center.x - dir * r * 0.25f, center.y)
        drawCircle(brush = Brush.radialGradient(listOf(fill, shade), center = head, radius = r * 1.2f), radius = r, center = head, alpha = alpha)
        // Ear tip
        drawCircle(color = shade, radius = r * 0.55f, center = Offset(head.x - dir * r * 0.75f, head.y - r * 0.15f), alpha = alpha)
        // Mesh dot
        drawCircle(color = Color.Black.copy(alpha = 0.35f * alpha), radius = r * 0.13f, center = Offset(head.x + dir * r * 0.35f, head.y - r * 0.35f))
        drawCircle(color = Color.Black.copy(alpha = 0.08f * alpha), radius = r, center = head, style = Stroke(width = r * 0.04f))
    }
}

private fun DrawScope.drawCase(topLeft: Offset, size: Size, fill: Color, shade: Color) {
    val radius = CornerRadius(size.width * 0.30f)
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(fill, shade), startY = topLeft.y, endY = topLeft.y + size.height),
        topLeft = topLeft, size = size, cornerRadius = radius,
    )
    drawRoundRect(color = Color.Black.copy(alpha = 0.08f), topLeft = topLeft, size = size, cornerRadius = radius, style = Stroke(width = size.width * 0.012f))
    // Lid seam
    val seamY = topLeft.y + size.height * 0.30f
    drawLine(Color.Black.copy(alpha = 0.12f), Offset(topLeft.x + size.width * 0.02f, seamY), Offset(topLeft.x + size.width * 0.98f, seamY), strokeWidth = size.width * 0.012f)
    // Status light
    drawCircle(Color.Black.copy(alpha = 0.18f), radius = size.width * 0.025f, center = Offset(topLeft.x + size.width / 2, topLeft.y + size.height * 0.55f))
}
