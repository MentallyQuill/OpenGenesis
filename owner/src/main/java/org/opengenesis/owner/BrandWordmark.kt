package org.opengenesis.owner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.PathParser

private data class WordmarkGlyph(val width: Float, val pathData: String)

private val WORDMARK_GLYPHS = mapOf(
    'O' to WordmarkGlyph(27f, "M 13.5,1.4 C 21.8,1.4 25.8,5.3 25.8,12 C 25.8,18.7 21.8,22.6 13.5,22.6 C 5.2,22.6 1.2,18.7 1.2,12 C 1.2,5.3 5.2,1.4 13.5,1.4 Z"),
    'P' to WordmarkGlyph(21f, "M 2.0,22.6 V 1.6 H 13.4 C 18.0,1.6 20.0,4.2 20.0,7.5 C 20.0,10.8 18.0,13.4 13.4,13.4 H 2.0"),
    'E' to WordmarkGlyph(20f, "M 18.8,1.6 H 2.0 V 22.4 H 19.0 M 2.0,11.8 H 15.6"),
    'N' to WordmarkGlyph(23f, "M 2.0,22.6 V 1.8 L 21.0,22.2 V 1.4"),
    'G' to WordmarkGlyph(27f, "M 24.4,5.6 C 22.1,2.6 18.4,1.4 13.5,1.4 C 5.3,1.4 1.2,5.3 1.2,12 C 1.2,18.7 5.3,22.6 13.6,22.6 C 19.6,22.6 23.6,20.3 25.2,16.8 V 12.6 H 14.8"),
    'S' to WordmarkGlyph(21f, "M 19.0,5.2 C 17.5,2.4 14.4,1.4 10.6,1.4 C 5.4,1.4 2.2,3.4 2.2,6.5 C 2.2,9.8 5.2,11.1 11.2,12.0 C 17.0,12.9 19.6,14.3 19.6,17.6 C 19.6,20.8 16.0,22.6 10.6,22.6 C 6.0,22.6 2.8,21.0 1.4,18.0"),
    'I' to WordmarkGlyph(5f,  "M 2.5,1.5 V 22.5")
)

private data class PlacedGlyph(val x: Float, val isOpen: Boolean, val path: Path)

private val WORDMARK_LETTERS = "OPENGENESIS"
private const val WORDMARK_TRACK = 12.2f
private const val WORDMARK_PAD_X = 10f
private const val WORDMARK_TOP_Y = 8f
private const val WORDMARK_VIEW_H = 40f

/**
 * Approved 01 · Dual-Weight Architectural combined OPENGENESIS vector wordmark (no space).
 * Hairline silver OPEN seamlessly joined to brushed-platinum GENESIS.
 */
@Composable
internal fun OpenGenesisWordmark(modifier: Modifier = Modifier) {
    val (totalW, placed) = remember {
        var cursor = WORDMARK_PAD_X
        val list = WORDMARK_LETTERS.mapIndexed { idx, ch ->
            val g = WORDMARK_GLYPHS.getValue(ch)
            val x = cursor
            cursor += g.width + if (idx < WORDMARK_LETTERS.lastIndex) WORDMARK_TRACK else 0f
            PlacedGlyph(
                x = x,
                isOpen = idx < 4,
                path = PathParser.createPathFromPathData(g.pathData).asComposePath()
            )
        }
        (cursor + WORDMARK_PAD_X) to list
    }

    Canvas(
        modifier = modifier
            .aspectRatio(totalW / WORDMARK_VIEW_H)
            .semantics { contentDescription = "OPENGENESIS" }
    ) {
        val sx = size.width / totalW
        val sy = size.height / WORDMARK_VIEW_H
        val openColor = Color(0xFFB8BFC8)
        val genesisBrush = Brush.verticalGradient(
            0.0f to Color(0xFFFFFFFF),
            0.55f to Color(0xFFE4E8EE),
            1.0f to Color(0xFFAEB6C1),
            startY = 0f,
            endY = 24f
        )

        withTransform({ scale(sx, sy, Offset.Zero) }) {
            for (g in placed) {
                withTransform({ translate(left = g.x, top = WORDMARK_TOP_Y) }) {
                    if (g.isOpen) {
                        drawPath(
                            path = g.path,
                            color = openColor,
                            style = Stroke(width = 1.15f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
                        )
                    } else {
                        drawPath(
                            path = g.path,
                            brush = genesisBrush,
                            style = Stroke(width = 2.05f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun EyeGlyph(visible: Boolean, color: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val sw = this.size.minDimension * 0.095f
        val w = this.size.width
        val h = this.size.height
        val outline = Path().apply {
            moveTo(w * 0.08f, h * 0.50f)
            cubicTo(w * 0.24f, h * 0.20f, w * 0.76f, h * 0.20f, w * 0.92f, h * 0.50f)
            cubicTo(w * 0.76f, h * 0.80f, w * 0.24f, h * 0.80f, w * 0.08f, h * 0.50f)
            close()
        }
        drawPath(outline, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(
            color = color,
            radius = w * 0.13f,
            center = Offset(w * 0.50f, h * 0.50f),
            style = Stroke(sw)
        )
        if (visible) {
            // Eye-off slash indicating tapping hides it again
            drawLine(
                color = color,
                start = Offset(w * 0.16f, h * 0.16f),
                end = Offset(w * 0.84f, h * 0.84f),
                strokeWidth = sw * 1.05f,
                cap = StrokeCap.Round
            )
        }
    }
}
