package org.bakasu.bakasu.ui.component

import android.os.Environment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.CheckCircle
import androidx.compose.material.icons.twotone.Error
import androidx.compose.material.icons.twotone.Refresh
import androidx.compose.material.icons.twotone.Save
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.component.settings.AppBackButton
import org.bakasu.bakasu.ui.theme.CardConfig
import org.bakasu.bakasu.ui.theme.blurSource
import org.bakasu.bakasu.ui.theme.monospaceFontFamily
import org.bakasu.bakasu.ui.util.LocalSnackbarHost
import org.bakasu.bakasu.ui.util.adaptiveScaffoldWindowInsets
import org.bakasu.bakasu.ui.util.showReplacingSnackbar
import org.bakasu.bakasu.ui.viewmodel.FlashState
import org.bakasu.bakasu.ui.viewmodel.FlashingStatus
import org.koin.compose.koinInject

private val flashCardHorizontalPadding = 16.dp
private val flashCardSpacing = 8.dp

@Composable
fun FlashOutputScreen(
    state: FlashState,
    logFilePrefix: String,
    onBack: () -> Unit,
    onReboot: () -> Unit,
    logContent: String = state.output,
    headerContent: (@Composable () -> Unit)? = null,
) {
    val snackbarHost = LocalSnackbarHost.current
    val cardConfig: CardConfig = koinInject()
    val savedTemplate = stringResource(R.string.log_saved)
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    var rebootButtonHeight by remember { mutableIntStateOf(0) }
    val buttonClearance = if (state.showReboot) {
        with(LocalDensity.current) { rebootButtonHeight.toDp() } + 16.dp
    } else {
        0.dp
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(
            initialHeightOffset = -154f,
            initialHeightOffsetLimit = -154f,
        ),
    )
    val canGoBack = state.status != FlashingStatus.FLASHING
    val cardBackgroundEnabled = cardConfig.flashCardBackgroundEnabled

    Scaffold(
        topBar = {
            FlashOutputTopBar(state.status, state.successTitleRes, { if (canGoBack) onBack() }, {
                scope.launch {
                    val date = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.getDefault()).format(Date())
                    val file = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "${logFilePrefix}_$date.log")
                    file.writeText(logContent)
                    snackbarHost.showReplacingSnackbar(savedTemplate.format(file.absolutePath))
                }
            }, scrollBehavior)
        },
        floatingActionButton = {
            if (state.showReboot) {
                ExtendedFloatingActionButton(
                    modifier = Modifier.onSizeChanged { rebootButtonHeight = it.height },
                    onClick = onReboot,
                    icon = { Icon(Icons.TwoTone.Refresh, contentDescription = stringResource(R.string.reboot)) },
                    text = { Text(stringResource(R.string.reboot)) },
                )
            }
        },
        snackbarHost = { SwipeableSnackbarHost(hostState = snackbarHost) },
        contentWindowInsets = adaptiveScaffoldWindowInsets(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) { padding ->
        KeyEventBlocker { it.key == Key.VolumeDown || it.key == Key.VolumeUp }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .blurSource(),
        ) {
            Spacer(Modifier.height(padding.calculateTopPadding() + 12.dp))
            headerContent?.invoke()
            Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(scrollState)) {
                LaunchedEffect(state.output, state.status, buttonClearance) {
                    scrollState.animateScrollTo(scrollState.maxValue)
                }
                Column(Modifier.fillMaxWidth()) {
                    CatalogCard(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = flashCardHorizontalPadding),
                        backgroundEnabled = cardBackgroundEnabled,
                    ) {
                        Text(
                            state.output,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = monospaceFontFamily(),
                        )
                    }
                    if (state.status != FlashingStatus.FLASHING) {
                        val failed = state.status == FlashingStatus.FAILED
                        OperationCompletionCard(
                            title = stringResource(if (failed) state.status.resId else state.successTitleRes ?: state.status.resId),
                            failed = failed,
                            backgroundEnabled = cardBackgroundEnabled,
                        )
                    }
                    Spacer(Modifier.height(padding.calculateBottomPadding() + buttonClearance + 12.dp))
                }
            }
        }
    }
}

@Composable
internal fun OperationCompletionCard(
    title: String,
    failed: Boolean,
    backgroundEnabled: Boolean = true,
    icon: ImageVector = if (failed) Icons.TwoTone.Error else Icons.TwoTone.CheckCircle,
) {
    val accent = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary

    CatalogCard(
        Modifier
            .fillMaxWidth()
            .padding(
                start = flashCardHorizontalPadding,
                end = flashCardHorizontalPadding,
                top = flashCardSpacing,
            ),
        backgroundEnabled = backgroundEnabled,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FlashOutputTopBar(
    status: FlashingStatus,
    successTitleRes: Int?,
    onBack: () -> Unit,
    onSave: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val color = when (status) {
        FlashingStatus.FLASHING -> MaterialTheme.colorScheme.primary
        FlashingStatus.SUCCESS -> MaterialTheme.colorScheme.tertiary
        FlashingStatus.FAILED -> MaterialTheme.colorScheme.error
    }
    val titleRes = if (status == FlashingStatus.SUCCESS) {
        successTitleRes ?: status.resId
    } else {
        status.resId
    }
    AppTopAppBar(
        title = {
            Text(
                stringResource(titleRes),
                color = color,
            )
        },
        navigationIcon = { AppBackButton(onClick = onBack) },
        actions = { TopBarIconPill(onClick = onSave) { Icon(Icons.TwoTone.Save, stringResource(R.string.save_log)) } },
        scrollBehavior = scrollBehavior,
    )
}
