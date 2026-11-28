package app.pods.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser

/*
 * Flat two-tone glyph of in-ear buds and their case, in the style of the macOS Bluetooth device icons:
 * mid-grey body, light-grey ear tip, cut-out gaps that show the background. Original vector paths, drawn in code.
 *
 * Bud coordinates (left bud): x -22.1..-1.7, y 0..31.8; the right bud is its mirror around x = 0.
 * The same paths are used by the widget icons in res/drawable (ic_bud_left/right, ic_case).
 */
private const val PAIR_W = 44.2f
private const val PAIR_H = 31.8f
private const val CASE_W = 34f
private const val CASE_H = 26f
private const val GAP = 7f

private fun path(d: String, evenOdd: Boolean = false): Path =
    PathParser().parsePathString(d).toPath().apply { if (evenOdd) fillType = PathFillType.EvenOdd }

/** Head with the gap around the ear tip already cut out, plus the sensor dot as a hole. */
private val Head = path(
    "M-14.85 4.43C-13.88 1.62 -11.23 -0.15 -8.3 0C-4.4 0.2 -1.6 3.4 -1.7 7.4C-1.8 11 -3.4 14.6 -6.6 17" +
        "L-8.39 15.42A7.8 7.8 0 0 0 -14.85 4.43Z" +
        "M-5.49 3.79A1.2 1.5 20 1 0 -6.51 6.61A1.2 1.5 20 1 0 -5.49 3.79Z",
    evenOdd = true,
)
private const val HOLE = "M-16.68 11.51A1.2 1.8 20 1 0 -17.92 14.89A1.2 1.8 20 1 0 -16.68 11.51Z"
private val Tip = path("M-15.5 5.6A6.6 6.6 0 1 0 -15.5 18.8A6.6 6.6 0 1 0 -15.5 5.6Z$HOLE", evenOdd = true)
private val TipHole = path(HOLE)
private val Stem = path(
    "M-13.6 21.6Q-13.6 20.8 -12.8 20.6L-7.3 18.75Q-6.4 18.5 -6.4 19.4L-6.4 30Q-6.4 31.8 -8.2 31.8" +
        "L-11.8 31.8Q-13.6 31.8 -13.6 30Z",
)
private val CaseLid = path("M0.14 7.4A9 9 0 0 1 9 0H25A9 9 0 0 1 33.86 7.4Z")
private val CaseBase = path("M0 8.7H34V17A9 9 0 0 1 25 26H9A9 9 0 0 1 0 17Z")

private data class Palette(val body: Color, val tip: Color, val ring: Color, val light: Color)

@Composable
private fun palette(): Palette =
    if (isSystemInDarkTheme()) Palette(Color(0xFF8E8E93), Color(0xFFC7C7CC), Color(0xFF8E8E93), Color(0xFFC7C7CC))
    else Palette(Color(0xFF808080), Color(0xFFBFBFBF), Color(0xFF9A9A9A), Color(0xFFBFBFBF))

@Composable
fun PodsArt(
    modifier: Modifier = Modifier,
    showCase: Boolean = true,
    leftActive: Boolean = true,
    rightActive: Boolean = true,
) {
    val p = palette()
    val totalW = if (showCase) PAIR_W + GAP + CASE_W else PAIR_W
    Canvas(modifier.aspectRatio(totalW / PAIR_H)) {
        val s = size.width / totalW
        scale(s, s, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            translate(left = PAIR_W / 2) {
                drawBud(p, mirrored = false, alpha = if (leftActive) 1f else 0.35f)
                drawBud(p, mirrored = true, alpha = if (rightActive) 1f else 0.35f)
            }
            if (showCase) translate(PAIR_W + GAP, (PAIR_H - CASE_H) / 2) { drawCase(p, lightOn = false) }
        }
    }
}

/** The case on its own (the iPhone-style popup puts pods and case in separate columns). */
@Composable
fun CaseArt(modifier: Modifier = Modifier, lightOn: Boolean = false) {
    val p = palette()
    // Same height as the pods glyph so the two columns line up.
    Canvas(modifier.aspectRatio(CASE_W / PAIR_H)) {
        val s = size.width / CASE_W
        scale(s, s, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            translate(top = PAIR_H - CASE_H) { drawCase(p, lightOn) }
        }
    }
}

private fun DrawScope.drawBud(p: Palette, mirrored: Boolean, alpha: Float) {
    scale(if (mirrored) -1f else 1f, 1f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
        drawPath(Head, p.body, alpha = alpha)
        drawPath(Tip, p.tip, alpha = alpha)
        drawPath(TipHole, p.ring, alpha = alpha, style = Stroke(0.45f))
        drawPath(Stem, p.body, alpha = alpha)
    }
}

private fun DrawScope.drawCase(p: Palette, lightOn: Boolean) {
    drawPath(CaseLid, p.body)
    drawPath(CaseBase, p.body)
    drawCircle(if (lightOn) Color(0xFF30D158) else p.light, radius = 1.1f, center = androidx.compose.ui.geometry.Offset(17f, 15f))
}
