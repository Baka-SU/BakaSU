package org.bakasu.bakasu.ui.wear.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MarqueeDefaults
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

enum class WearChipEmphasis { HIGH, MEDIUM, ERROR }

@Composable
fun TransformingLazyColumnItemScope.WearChip(
    transformationSpec: TransformationSpec,
    label: String,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    icon: ImageVector? = null,
    emphasis: WearChipEmphasis = WearChipEmphasis.MEDIUM,
    headlineBadges: List<String> = emptyList(),
    secondaryLabelStyle: TextStyle? = null,
    marqueeHeadline: Boolean = false,
    marqueeSecondaryLabel: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val labelLines = if (secondaryLabel != null) {
        1
    } else if (onClick != null) {
        3
    } else {
        2
    }
    val centered = icon == null && secondaryLabel == null
    if (onClick != null) {
        WearRefreshItem(transformationSpec, modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
            Button(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth(),
                transformation = SurfaceTransformation(transformationSpec),
                colors = when (emphasis) {
                    WearChipEmphasis.HIGH -> ButtonDefaults.buttonColors()

                    WearChipEmphasis.MEDIUM -> ButtonDefaults.filledTonalButtonColors()

                    WearChipEmphasis.ERROR -> ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        secondaryContentColor = MaterialTheme.colorScheme.onErrorContainer,
                        iconColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                },
                icon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize)) } },
                secondaryLabel = secondaryLabel?.let { text ->
                    { WearAutoMarqueeText(text, style = secondaryLabelStyle ?: LocalTextStyle.current, maxLines = 2) }
                },
            ) {
                WearChipHeadline(label, 1, centered, headlineBadges, marquee = true, marqueeHeadline = marqueeHeadline)
            }
        }
        return
    }

    val scheme = MaterialTheme.colorScheme
    val (container, content, secondaryContent) = when (emphasis) {
        WearChipEmphasis.HIGH -> Triple(scheme.primary, scheme.onPrimary, scheme.onPrimary)

        // A null container keeps the surface container, which follows the card transparency.
        WearChipEmphasis.MEDIUM -> Triple(null, scheme.onSurface, scheme.onSurfaceVariant)

        WearChipEmphasis.ERROR -> Triple(scheme.errorContainer, scheme.onErrorContainer, scheme.onErrorContainer)
    }
    WearInfoCard(
        transformationSpec,
        modifier = modifier.heightIn(min = ButtonDefaults.Height),
        containerColor = container,
        shape = ButtonDefaults.shape,
        contentPadding = ButtonDefaults.ContentPadding,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            }
            Column(Modifier.weight(1f)) {
                WearChipHeadline(label, labelLines, centered, headlineBadges, content, MaterialTheme.typography.labelMedium, marqueeHeadline = marqueeHeadline)
                if (secondaryLabel != null) {
                    val style = secondaryLabelStyle ?: MaterialTheme.typography.labelSmall
                    if (marqueeSecondaryLabel) {
                        WearAutoMarqueeText(secondaryLabel, color = secondaryContent, style = style, maxLines = 2)
                    } else {
                        Text(secondaryLabel, color = secondaryContent, style = style, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun WearChipHeadline(
    label: String,
    maxLines: Int,
    centered: Boolean,
    badges: List<String>,
    contentColor: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    marquee: Boolean = false,
    marqueeHeadline: Boolean = false,
) {
    if (marqueeHeadline) {
        val reduceMotion = LocalReduceMotion.current
        val badgeScroll = rememberScrollState()
        val scrollRange = badgeScroll.maxValue
        val velocity = with(LocalDensity.current) { MarqueeDefaults.Velocity.toPx() }
        // Ping-pong the badges only: pause 1 s at each end, then scroll back. The label stays put.
        LaunchedEffect(badges, scrollRange, velocity, reduceMotion) {
            if (reduceMotion || scrollRange <= 0 || scrollRange == Int.MAX_VALUE) return@LaunchedEffect
            val animation = tween<Float>(
                (scrollRange / velocity * 1000).roundToInt().coerceAtLeast(1),
                easing = LinearEasing,
            )
            badgeScroll.scrollTo(0)
            while (isActive) {
                delay(1000)
                badgeScroll.animateScrollTo(scrollRange, animation)
                delay(1000)
                badgeScroll.animateScrollTo(0, animation)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                color = contentColor,
                style = style,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            if (badges.isEmpty()) return@Row
            Box(
                Modifier
                    .weight(1f)
                    .clipToBounds()
                    .then(if (scrollRange > 0 && !reduceMotion) Modifier.marqueeEdgeFade() else Modifier),
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(badgeScroll, enabled = false),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    badges.forEach { badge ->
                        WearBadge(
                            badge,
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 1f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            horizontalPadding = 2.dp,
                        )
                    }
                }
            }
        }
        return
    }
    if (marquee && badges.isEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            WearAutoMarqueeText(label, Modifier.weight(1f, fill = false), color = contentColor, style = style)
        }
        return
    }
    if (badges.isEmpty()) {
        Text(
            label,
            color = contentColor,
            style = style,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = if (centered) Modifier.fillMaxWidth() else Modifier,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        )
        return
    }
    // Scroll overflowing badges independently so the title stays fixed.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = contentColor, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            badges.forEach { badge ->
                WearBadge(
                    badge,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 1f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    horizontalPadding = 2.dp,
                )
            }
        }
    }
}
