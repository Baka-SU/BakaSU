package org.bakasu.bakasu.ui.wear.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.viewmodel.ModuleDownloadUiState
import org.bakasu.bakasu.ui.viewmodel.formatFileSize
import org.bakasu.bakasu.wear.R as AppR

@Composable
fun ModuleDownloadScreen(name: String, state: ModuleDownloadUiState, fraction: () -> Float, iconUrl: String? = null, iconOrigin: String? = null) {
    val failed = state.failed
    val reduceMotion = LocalReduceMotion.current
    val failedProgress = remember { Animatable(0f) }
    LaunchedEffect(failed, reduceMotion) {
        if (failed) {
            failedProgress.snapTo(fraction())
            failedProgress.animateTo(1f, if (reduceMotion) snap() else tween(200))
        } else {
            failedProgress.snapTo(0f)
        }
    }
    val failureTitle = stringResource(R.string.download_failed_title)
    val titleStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val statusStyle = MaterialTheme.typography.bodyMedium
    val statusHeight = with(LocalDensity.current) { statusStyle.lineHeight.toDp() + titleStyle.lineHeight.toDp() + 2.dp }
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(contentPadding = PaddingValues(0.dp), timeText = { TimeText(forceTime = true) }, overscrollEffect = null) {
            Column(
                modifier = Modifier.fillMaxSize().wrapContentHeight().fillMaxHeight(0.78f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                    CatalogModuleIcon(iconUrl, iconOrigin, minOf(maxWidth * 0.32f, maxHeight))
                }
                Text(
                    name,
                    modifier = Modifier.fillMaxWidth(0.72f),
                    style = titleStyle,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(
                    modifier = Modifier.fillMaxWidth(0.72f).heightIn(min = statusHeight),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    if (failed) {
                        Text(
                            stringResource(state.failureMessage, state.asset?.name ?: name),
                            style = statusStyle,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        val progressText = state.fraction?.let { stringResource(AppR.string.wear_download_percent, (it * 100).toInt()) }
                            ?: formatFileSize(state.downloadedBytes)
                        Text(stringResource(AppR.string.wear_downloading), style = statusStyle, maxLines = 1)
                        Text(progressText, style = titleStyle, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    }
                }
            }
        }
        EdgeProgressIndicator(
            progress = { if (failed) failedProgress.value else fraction() },
            modifier = Modifier.semantics {
                if (failed) {
                    contentDescription = failureTitle
                } else {
                    progressBarRangeInfo = state.fraction?.let { ProgressBarRangeInfo(it, 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate
                }
            },
            indicatorColor = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }
}
