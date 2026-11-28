package app.pods.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

/*
 * Original vector illustration of in-ear buds with silicone tips and a charging case, shaded to read as
 * glossy white plastic on light or dark backgrounds. Drawn in code: crisp at any size, tiny, not Apple artwork.
 */
private val White = Color(0xFFFFFFFF)
private val Shade = Color(0xFFDCDCE0)
private val DeepShade = Color(0xFFB9B9BF)
private val TipLight = Color(0xFFEDEDEF)
private val TipDark = Color(0xFFC4C4CA)
private val Mesh = Color(0xFF1C1C1E)

@Composable
fun PodsArt(
    modifier: Modifier = Modifier,
    showCase: Boolean = true,
    leftActive: Boolean = true,
    rightActive: Boolean = true,
) {
    Canvas(modifier.aspectRatio(if (showCase) 1.75f else 1.35f)) {
        val budsW = if (showCase) size.width * 0.52f else size.width
        // One bud spans ~2.9u wide and ~3.7u tall.
        val u = minOf(size.height / 4.0f, budsW / 6.4f)
        val headY = size.height / 2 - 0.8f * u
        drawBud(Offset(budsW / 2 - 1.6f * u, headY), u, left = true, alpha = if (leftActive) 1f else 0.35f)
        drawBud(Offset(budsW / 2 + 1.6f * u, headY), u, left = false, alpha = if (rightActive) 1f else 0.35f)
        if (showCase) {
            val cw = size.width * 0.44f
            val ch = cw / 1.3f
            drawCase(Offset(size.width - cw - size.width * 0.01f, (size.height - ch) / 2), Size(cw, ch), lightOn = false)
        }
    }
}

/** The case on its own (the iPhone-style popup puts pods and case in separate columns). */
@Composable
fun CaseArt(modifier: Modifier = Modifier, lightOn: Boolean = false) {
    Canvas(modifier.aspectRatio(1.3f)) {
        drawCase(Offset(size.width * 0.03f, size.height * 0.02f), Size(size.width * 0.94f, size.height * 0.88f), lightOn)
    }
}

/**
 * [head] = centre of the bud's head; [u] = head radius. Drawn in the iOS popup's pose: upright, ear tips facing
 * each other. Shape follows the current in-ear generation: oval head, curved mesh band on top, large silicone
 * tip with a visible opening, slim stem with a mic slot at the bottom.
 */
private fun DrawScope.drawBud(head: Offset, u: Float, left: Boolean, alpha: Float) {
    val d = if (left) 1f else -1f
    rotate(degrees = -4f * d, pivot = Offset(head.x, head.y + 1.6f * u)) {
        // Contact shadow.
        drawOval(
            Brush.radialGradient(
                listOf(Color.Black.copy(alpha = 0.22f * alpha), Color.Transparent),
                center = Offset(head.x - 0.1f * u * d, head.y + 2.65f * u), radius = 0.6f * u,
            ),
            topLeft = Offset(head.x - 0.7f * u - 0.1f * u * d, head.y + 2.53f * u), size = Size(1.4f * u, 0.26f * u),
        )

        // Stem: slight taper, glossy.
        val cx = head.x - 0.12f * u * d
        val top = head.y + 0.2f * u
        val bottom = head.y + 2.55f * u
        val wTop = 0.62f * u
        val wBot = 0.52f * u
        val stem = Path().apply {
            moveTo(cx - wTop / 2, top)
            lineTo(cx + wTop / 2, top)
            lineTo(cx + wBot / 2, bottom - wBot / 2)
            quadraticTo(cx + wBot / 2, bottom, cx, bottom)
            quadraticTo(cx - wBot / 2, bottom, cx - wBot / 2, bottom - wBot / 2)
            close()
        }
        drawPath(
            stem,
            Brush.horizontalGradient(listOf(Shade, White, White, Shade, DeepShade), startX = cx - wTop / 2, endX = cx + wTop / 2),
            alpha = alpha,
        )
        drawPath(stem, Color.Black.copy(alpha = 0.06f * alpha), style = Stroke(0.02f * u))
        // Mic slot at the very bottom.
        drawRoundRect(
            Color(0xFF3A3A3C).copy(alpha = alpha),
            Offset(cx - 0.14f * u, bottom - 0.2f * u), Size(0.28f * u, 0.09f * u), CornerRadius(0.05f * u),
        )

        // Head: tilted oval, lit from the top outer side.
        val hc = Offset(head.x, head.y)
        rotate(degrees = -14f * d, pivot = hc) {
            val rect = Rect(hc.x - 1.06f * u, hc.y - 0.9f * u, hc.x + 1.06f * u, hc.y + 0.9f * u)
            drawOval(
                Brush.radialGradient(
                    listOf(White, White, Shade, DeepShade),
                    center = Offset(hc.x - 0.35f * u * d, hc.y - 0.3f * u), radius = 1.5f * u,
                ),
                topLeft = rect.topLeft, size = rect.size, alpha = alpha,
            )
            drawOval(Color.Black.copy(alpha = 0.07f * alpha), rect.topLeft, rect.size, style = Stroke(0.022f * u))
            // Curved mesh band hugging the top edge.
            val inset = 0.13f * u
            val meshRect = Rect(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
            drawArc(
                Mesh.copy(alpha = alpha),
                startAngle = if (left) 213f else 275f, sweepAngle = 52f, useCenter = false,
                topLeft = meshRect.topLeft, size = meshRect.size,
                style = Stroke(width = 0.24f * u, cap = StrokeCap.Round),
            )
        }

        // Silicone ear tip facing inward: flange, inner cone, opening.
        val tip = Offset(head.x + 0.8f * u * d, head.y + 0.22f * u)
        drawOval(
            Brush.radialGradient(
                listOf(TipLight, TipLight, TipDark),
                center = Offset(tip.x - 0.12f * u * d, tip.y - 0.2f * u), radius = 0.85f * u,
            ),
            topLeft = Offset(tip.x - 0.6f * u, tip.y - 0.68f * u), size = Size(1.2f * u, 1.36f * u), alpha = alpha,
        )
        drawOval(Color.Black.copy(alpha = 0.06f * alpha), Offset(tip.x - 0.6f * u, tip.y - 0.68f * u), Size(1.2f * u, 1.36f * u), style = Stroke(0.022f * u))
        val inner = Offset(tip.x + 0.1f * u * d, tip.y + 0.02f * u)
        drawOval(
            Brush.radialGradient(listOf(Color(0xFFBDBDC2), Color(0xFFDCDCE0)), center = inner, radius = 0.42f * u),
            topLeft = Offset(inner.x - 0.32f * u, inner.y - 0.4f * u), size = Size(0.64f * u, 0.8f * u), alpha = alpha,
        )
        val hole = Offset(inner.x + 0.05f * u * d, inner.y)
        drawOval(
            Brush.radialGradient(listOf(Color(0xFF55555A), Color(0xFF8E8E93)), center = hole, radius = 0.2f * u),
            topLeft = Offset(hole.x - 0.14f * u, hole.y - 0.19f * u), size = Size(0.28f * u, 0.38f * u), alpha = alpha,
        )
    }
}

private fun DrawScope.drawCase(topLeft: Offset, size: Size, lightOn: Boolean) {
    val r = CornerRadius(size.height * 0.34f)
    // Contact shadow.
    drawOval(
        Brush.radialGradient(
            listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
            center = Offset(topLeft.x + size.width / 2, topLeft.y + size.height), radius = size.width * 0.5f,
        ),
        topLeft = Offset(topLeft.x + size.width * 0.05f, topLeft.y + size.height * 0.92f),
        size = Size(size.width * 0.9f, size.height * 0.16f),
    )
    drawRoundRect(
        Brush.verticalGradient(listOf(White, White, Shade, DeepShade), startY = topLeft.y, endY = topLeft.y + size.height),
        topLeft = topLeft, size = size, cornerRadius = r,
    )
    // Side shading for a rounded, pebble-like body.
    drawRoundRect(
        Brush.horizontalGradient(
            listOf(Color.Black.copy(alpha = 0.08f), Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.10f)),
            startX = topLeft.x, endX = topLeft.x + size.width,
        ),
        topLeft = topLeft, size = size, cornerRadius = r,
    )
    drawRoundRect(Color.Black.copy(alpha = 0.08f), topLeft, size, r, style = Stroke(size.width * 0.008f))
    // Lid seam with a faint highlight under it.
    val seamY = topLeft.y + size.height * 0.27f
    drawLine(
        Color.Black.copy(alpha = 0.14f),
        Offset(topLeft.x + size.width * 0.015f, seamY), Offset(topLeft.x + size.width * 0.985f, seamY),
        strokeWidth = size.width * 0.007f,
    )
    drawLine(
        White.copy(alpha = 0.8f),
        Offset(topLeft.x + size.width * 0.02f, seamY + size.width * 0.008f), Offset(topLeft.x + size.width * 0.98f, seamY + size.width * 0.008f),
        strokeWidth = size.width * 0.005f,
    )
    // Status light.
    drawCircle(
        if (lightOn) Color(0xFF30D158) else Color(0xFF8E8E93).copy(alpha = 0.5f),
        radius = size.minDimension * 0.022f,
        center = Offset(topLeft.x + size.width / 2, topLeft.y + size.height * 0.52f),
    )
}
