package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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

/** Corner radius of the square-screen edge ring, as a fraction of the short side. */
private const val SquareEdgeCornerFraction = 0.12f

/** Smallest gap kept at the top of the square ring, even without a time slot. */
private val SquareEdgeGapMin = 32.dp

/** Clearance kept on either side of the time slot inside the square ring's notch. */
private val SquareEdgeGapMargin = 8.dp

@Composable
internal fun WearEdgeProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier, indicatorColor: Color = MaterialTheme.colorScheme.primary) {
    val colors = ProgressIndicatorDefaults.colors(indicatorColor = indicatorColor)
    val strokeWidth = CircularProgressIndicatorDefaults.smallStrokeWidth
    val round = LocalConfiguration.current.isScreenRound
    // The round ring leaves a notch for the time; on a square screen the notch has to cover the
    // time pill as well, so it is measured from the same text the pill draws.
    val timePillPadding = with(LocalDensity.current) { wearFlatTimeTextStyle().lineHeight.toDp() }
    val topGap = maxOf(SquareEdgeGapMin, rememberWearTimeTextWidth() + timePillPadding + SquareEdgeGapMargin * 2)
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
                // A circle inscribed in a square screen leaves the corners empty and its ends far from
                // the bezel, so the square form runs along the rounded outline instead. The outline is
                // built from the top notch so the path itself starts and ends where the gap is.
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

/**
 * Rounded-rectangle outline inset by [inset], drawn clockwise from the right edge of a [gap] wide
 * notch at the top centre and ending at its left edge.
 */
private fun squareEdgeOutline(width: Float, height: Float, inset: Float, gap: Float): Path {
    val left = inset
    val top = inset
    val right = width - inset
    val bottom = height - inset
    val shortSide = minOf(right - left, bottom - top)
    val radius = (shortSide * SquareEdgeCornerFraction).coerceIn(0f, shortSide / 2f)
    val start = (width / 2f + gap / 2f).coerceAtMost(right - radius)
    val end = (width / 2f - gap / 2f).coerceAtLeast(left + radius)
    return Path().apply {
        moveTo(start, top)
        lineTo(right - radius, top)
        arcTo(Rect(right - 2f * radius, top, right, top + 2f * radius), 270f, 90f, false)
        lineTo(right, bottom - radius)
        arcTo(Rect(right - 2f * radius, bottom - 2f * radius, right, bottom), 0f, 90f, false)
        lineTo(left + radius, bottom)
        arcTo(Rect(left, bottom - 2f * radius, left + 2f * radius, bottom), 90f, 90f, false)
        lineTo(left, top + radius)
        arcTo(Rect(left, top, left + 2f * radius, top + 2f * radius), 180f, 90f, false)
        lineTo(end, top)
    }
}
