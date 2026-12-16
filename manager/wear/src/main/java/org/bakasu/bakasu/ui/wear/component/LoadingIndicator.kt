package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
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
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CircularProgressIndicatorDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.drawCircularProgressIndicator
import org.bakasu.bakasu.wear.R

@Composable
fun LoadingIndicator(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, contained: Boolean = false) {
    val colors = ProgressIndicatorDefaults.colors(indicatorColor = color)
    if (!contained) {
        CircularProgressIndicator(modifier = modifier, colors = colors)
        return
    }
    CircularProgressIndicator(
        modifier = modifier
            .shadow(6.dp, CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f), CircleShape)
            .padding(6.dp),
        colors = colors,
    )
}

@Composable
fun EdgeProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier, indicatorColor: Color = MaterialTheme.colorScheme.primary) {
    val colors = ProgressIndicatorDefaults.colors(indicatorColor = indicatorColor)
    val strokeWidth = CircularProgressIndicatorDefaults.smallStrokeWidth
    val round = LocalConfiguration.current.isScreenRound
    val timePillPadding = with(LocalDensity.current) { flatTimeTextStyle().lineHeight.toDp() }
    val topGap = maxOf(32.dp, rememberTimeTextWidth() + timePillPadding + 8.dp * 2)
    val drawingModifier = modifier.fillMaxSize().padding(CircularProgressIndicatorDefaults.FullScreenPadding).drawWithCache {
        if (round) {
            return@drawWithCache onDrawBehind {
                drawCircularProgressIndicator(
                    progress = progress().coerceIn(0f, 1f),
                    colors = colors,
                    strokeWidth = strokeWidth,
                    startAngle = 300f,
                    endAngle = 240f,
                )
            }
        }
        val strokePx = strokeWidth.toPx()
        val bounds = Rect(0f, 0f, size.width, size.height).deflate(strokePx / 2f)
        val radius = bounds.size.minDimension * 0.12f
        val centers = bounds.deflate(radius)
        val halfGap = minOf(topGap.toPx(), centers.width) / 2f
        val outline = Path().apply {
            moveTo(size.width / 2f + halfGap, strokePx / 2f)
            arcTo(Rect(centers.topRight, radius), 270f, 90f, false)
            arcTo(Rect(centers.bottomRight, radius), 0f, 90f, false)
            arcTo(Rect(centers.bottomLeft, radius), 90f, 90f, false)
            arcTo(Rect(centers.topLeft, radius), 180f, 90f, false)
            lineTo(size.width / 2f - halfGap, strokePx / 2f)
        }
        val measure = PathMeasure().apply { setPath(outline, false) }
        val total = measure.length
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            if (total <= 0f) return@onDrawBehind
            drawPath(outline, colors.trackBrush, style = stroke)
            val segment = Path()
            measure.getSegment(0f, total * progress().coerceIn(0f, 1f), segment, true)
            drawPath(segment, colors.indicatorBrush, style = stroke)
        }
    }
    Spacer(drawingModifier)
}
