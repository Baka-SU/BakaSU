package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CircularProgressIndicatorDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.drawCircularProgressIndicator

@Composable
fun EdgeProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier, indicatorColor: Color = MaterialTheme.colorScheme.primary) {
    val colors = ProgressIndicatorDefaults.colors(indicatorColor = indicatorColor)
    val strokeWidth = CircularProgressIndicatorDefaults.smallStrokeWidth
    val round = LocalConfiguration.current.isScreenRound
    val timePillPadding = with(LocalDensity.current) { flatTimeTextStyle().lineHeight.toDp() }
    val topGap = maxOf(32.dp, rememberTimeTextWidth() + timePillPadding + 8.dp * 2)
    Spacer(
        modifier.fillMaxSize().padding(CircularProgressIndicatorDefaults.FullScreenPadding).drawWithCache {
            if (round) {
                onDrawBehind {
                    drawCircularProgressIndicator(
                        progress = progress().coerceIn(0f, 1f),
                        colors = colors,
                        strokeWidth = strokeWidth,
                        startAngle = 300f,
                        endAngle = 240f,
                    )
                }
            } else {
                val strokePx = strokeWidth.toPx()
                val outline = squareEdgeOutline(size.width, size.height, strokePx / 2f, topGap.toPx())
                val measure = PathMeasure().apply { setPath(outline, false) }
                val total = measure.length
                val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    if (total <= 0f) return@onDrawBehind
                    drawPath(outline, colors.trackBrush, style = stroke)
                    val fraction = progress().coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        val segment = Path()
                        measure.getSegment(0f, total * fraction, segment, true)
                        drawPath(segment, colors.indicatorBrush, style = stroke)
                    }
                }
            }
        },
    )
}

private fun squareEdgeOutline(width: Float, height: Float, inset: Float, gap: Float): Path {
    val bounds = Rect(0f, 0f, width, height).deflate(inset)
    val radius = bounds.size.minDimension * 0.12f
    val centers = bounds.deflate(radius)
    val halfGap = minOf(gap, centers.width) / 2f

    return Path().apply {
        fun corner(center: Offset, angle: Float) {
            arcTo(Rect(center, radius), angle, 90f, false)
        }

        moveTo(width / 2f + halfGap, inset)
        corner(centers.topRight, 270f)
        corner(centers.bottomRight, 0f)
        corner(centers.bottomLeft, 90f)
        corner(centers.topLeft, 180f)
        lineTo(width / 2f - halfGap, inset)
    }
}
