package org.bakasu.bakasu.ui.theme

import androidx.compose.material3.CardDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject

object CardStyleProvider {

    @Composable
    fun getCardColors(
        originalColor: Color,
        transparent: Boolean,
    ): androidx.compose.material3.CardColors {
        val cardConfig = koinInject<CardConfig>()
        return CardDefaults.cardColors(
            containerColor = if (transparent) Color.Transparent else originalColor.copy(alpha = cardConfig.cardAlpha),
            contentColor = contentColorFor(originalColor),
            disabledContainerColor = if (transparent) {
                Color.Transparent
            } else {
                originalColor.copy(
                    alpha = cardConfig.cardAlpha * 0.38f,
                )
            },
            disabledContentColor = contentColorFor(originalColor).copy(alpha = 0.38f),
        )
    }

    @Composable
    fun getCardElevation(): androidx.compose.material3.CardElevation {
        val cardConfig = koinInject<CardConfig>()
        return CardDefaults.cardElevation(
            defaultElevation = cardConfig.cardElevation,
            pressedElevation = if (cardConfig.isShadowEnabled) {
                (cardConfig.cardElevation.value + 0).dp
            } else {
                0.dp
            },
            focusedElevation = if (cardConfig.isShadowEnabled) {
                (cardConfig.cardElevation.value + 0).dp
            } else {
                0.dp
            },
            hoveredElevation = if (cardConfig.isShadowEnabled) {
                (cardConfig.cardElevation.value + 0).dp
            } else {
                0.dp
            },
            draggedElevation = if (cardConfig.isShadowEnabled) {
                (cardConfig.cardElevation.value + 0).dp
            } else {
                0.dp
            },
            disabledElevation = 0.dp,
        )
    }
}

@Composable
fun getCardColors(
    originalColor: Color,
    renderBackground: Boolean = true,
): androidx.compose.material3.CardColors {
    val themeConfig = koinInject<ThemeConfig>()
    return CardStyleProvider.getCardColors(
        originalColor,
        renderBackground && themeConfig.isEnableBlurExp,
    )
}

@Composable
fun getCardElevation() = CardStyleProvider.getCardElevation()
