package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import kotlin.math.roundToInt

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
fun TransformingLazyColumnItemScope.SliderCard(
    transformationSpec: TransformationSpec,
    icon: ImageVector,
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean = true,
) {
    InfoCard(
        transformationSpec,
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(
                label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(
                valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
        StepTrack(value, onValueChange, valueRange, steps, enabled, label, valueText)
    }
}

@Composable
private fun StepTrack(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean,
    description: String,
    valueText: String,
) {
    val segments = steps + 1
    val start = valueRange.start
    val span = valueRange.endInclusive - start
    fun stepOf(target: Float) = if (span <= 0f) 0 else (((target - start) / span) * segments).roundToInt().coerceIn(0, segments)
    fun valueAt(step: Int) = start + span * step / segments

    val trackHeight = 20.dp
    val inset = trackHeight / 2
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentStep by rememberUpdatedState(stepOf(value))
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    var dragStep by remember(enabled, segments, valueRange) { mutableStateOf<Int?>(null) }
    val shownStep = dragStep ?: currentStep

    fun PointerInputScope.selectAt(x: Float, dragging: Boolean) {
        val fromStart = if (rtl) size.width - x else x
        val travel = (size.width - trackHeight.toPx()).coerceAtLeast(1f)
        val fraction = ((fromStart - inset.toPx()) / travel).coerceIn(0f, 1f)
        val step = (fraction * segments).roundToInt()
        if (step == (dragStep ?: currentStep)) return
        if (dragging) dragStep = step
        currentOnValueChange(valueAt(step))
    }

    val input = if (!enabled) {
        Modifier
    } else {
        Modifier.pointerInput(segments, valueRange, rtl) {
            detectTapGestures { selectAt(it.x, dragging = false) }
        }.pointerInput(segments, valueRange, rtl) {
            detectHorizontalDragGestures(
                onDragEnd = { dragStep = null },
                onDragCancel = { dragStep = null },
            ) { change, _ -> selectAt(change.position.x, dragging = true) }
        }
    }
    val semantics = Modifier.semantics {
        contentDescription = description
        stateDescription = valueText
        progressBarRangeInfo = ProgressBarRangeInfo(valueAt(shownStep), valueRange, steps)
        if (!enabled) return@semantics disabled()
        setProgress { target ->
            val step = stepOf(target)
            if (step == currentStep) return@setProgress false
            currentOnValueChange(valueAt(step))
            true
        }
    }

    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .then(semantics)
            .then(input),
        contentAlignment = Alignment.CenterStart,
    ) {
        val travel = (maxWidth - trackHeight).coerceAtLeast(0.dp)
        val thumbX = inset + travel * shownStep / segments
        val thumbWidth = 4.dp
        val gap = 4.dp
        val clearance = gap + thumbWidth / 2
        val track = Modifier.height(trackHeight)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            Spacer(track.width(thumbX - clearance).background(colors.primary, RoundedCornerShape(inset, 4.dp, 4.dp, inset)))
            Spacer(Modifier.size(thumbWidth, 36.dp).background(colors.primary, CircleShape))
            Spacer(track.weight(1f).background(colors.surfaceContainerHigh, RoundedCornerShape(4.dp, inset, inset, 4.dp)))
        }

        val radius = 1.5.dp
        val intervals = if (travel / segments >= radius * 4) segments else 1
        for (index in 0..intervals) {
            val x = inset + travel * index / intervals
            if (x > thumbX - clearance - radius && x < thumbX + clearance + radius) continue
            val color = if (x < thumbX) colors.onPrimary else colors.onSurfaceVariant
            Spacer(Modifier.offset(x = x - radius).size(radius * 2).background(color, CircleShape))
        }
    }
}
