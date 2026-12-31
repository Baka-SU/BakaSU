package org.bakasu.bakasu.ui.wear

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.data.packageinfo.AppIconDataSource
import org.bakasu.bakasu.data.packageinfo.InstalledPackageRepository
import org.bakasu.bakasu.data.webui.WebUiRepository
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.ui.component.rememberCustomDialog
import org.bakasu.bakasu.ui.viewmodel.SuperUserViewModel
import org.bakasu.bakasu.ui.wear.component.Background
import org.bakasu.bakasu.ui.wear.component.DialogIcon
import org.bakasu.bakasu.ui.wear.component.DialogVerticalArrangement
import org.bakasu.bakasu.ui.wear.component.LoadingIndicator
import org.bakasu.bakasu.ui.wear.component.PageWebView
import org.bakasu.bakasu.ui.wear.component.SwipeToDismissBox
import org.bakasu.bakasu.ui.wear.component.ViewportWebView
import org.bakasu.bakasu.ui.wear.component.WatchOpenFailureDialog
import org.bakasu.bakasu.ui.wear.component.dialogContentPadding
import org.bakasu.bakasu.ui.wear.component.rememberDialogExit
import org.bakasu.bakasu.ui.wear.component.rememberDocumentLauncher
import org.bakasu.bakasu.ui.wear.component.rememberListTransformationSpec
import org.bakasu.bakasu.ui.wear.component.settings.SettingsTextFieldWidget
import org.bakasu.bakasu.ui.webui.HandleConfigurationChanges
import org.bakasu.bakasu.ui.webui.HandleWebViewLifecycle
import org.bakasu.bakasu.ui.webui.MonetColorsProvider
import org.bakasu.bakasu.ui.webui.WebUIEvent
import org.bakasu.bakasu.ui.webui.WebUIState
import org.bakasu.bakasu.ui.webui.pm.KsuPm
import org.bakasu.bakasu.ui.webui.prepareWebView
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private const val EXTRA_ID = "id"

class WebUIActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ManagerTheme { WebUIContent(this) { finish() } }
        }
    }

    companion object {
        fun intent(context: Context, moduleId: String): Intent = Intent(context, WebUIActivity::class.java)
            .setData("kernelsu://webui/$moduleId".toUri())
            .putExtra(EXTRA_ID, moduleId)
    }
}

@Composable
private fun WebUIContent(activity: ComponentActivity, onFinish: () -> Unit) {
    val moduleId = remember { activity.intent.getStringExtra(EXTRA_ID) }
    val device = koinInject<ManagerDevice>()
    val webUIState = remember(activity, device) {
        WebUIState(isWearWebView = device == ManagerDevice.WEAR && activity.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))
    }
    val superUserViewModel = koinViewModel<SuperUserViewModel>()
    val settingsRepository = koinInject<AppSettingsRepository>()
    val packageRepository = koinInject<InstalledPackageRepository>()
    val ksuPm = koinInject<KsuPm>()
    val appIconDataSource = koinInject<AppIconDataSource>()
    val webUiRepository = koinInject<WebUiRepository>()
    val scheme = LocalDynamicScheme.current
    val provider = koinInject<MonetColorsProvider>()
    val colorsCss = remember(scheme) { provider.getColorsCss(scheme) }
    val themeColors = MaterialTheme.colorScheme
    val themeColorsCss = remember(themeColors) {
        mapOf(
            "primary" to themeColors.primary,
            "primaryDim" to themeColors.primaryDim,
            "onPrimary" to themeColors.onPrimary,
            "primaryContainer" to themeColors.primaryContainer,
            "onPrimaryContainer" to themeColors.onPrimaryContainer,
            "secondary" to themeColors.secondary,
            "secondaryDim" to themeColors.secondaryDim,
            "onSecondary" to themeColors.onSecondary,
            "secondaryContainer" to themeColors.secondaryContainer,
            "onSecondaryContainer" to themeColors.onSecondaryContainer,
            "tertiary" to themeColors.tertiary,
            "tertiaryDim" to themeColors.tertiaryDim,
            "onTertiary" to themeColors.onTertiary,
            "tertiaryContainer" to themeColors.tertiaryContainer,
            "onTertiaryContainer" to themeColors.onTertiaryContainer,
            "surfaceContainerLow" to themeColors.surfaceContainerLow,
            "surfaceContainer" to themeColors.surfaceContainer,
            "surfaceContainerHigh" to themeColors.surfaceContainerHigh,
            "onSurface" to themeColors.onSurface,
            "onSurfaceVariant" to themeColors.onSurfaceVariant,
            "outline" to themeColors.outline,
            "outlineVariant" to themeColors.outlineVariant,
            "background" to Color.Black,
            "onBackground" to themeColors.onBackground,
            "error" to themeColors.error,
            "errorDim" to themeColors.errorDim,
            "errorContainer" to themeColors.errorContainer,
            "onError" to themeColors.onError,
            "onErrorContainer" to themeColors.onErrorContainer,
        ).entries.joinToString(separator = "\n", prefix = ":root {\n", postfix = "\n}") { (role, color) ->
            val rgba = listOf(color.red, color.green, color.blue, color.alpha).joinToString("") {
                (it * 255).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
            }
            "--wear-manager-$role: #$rgba;"
        }
    }
    val currentColorsCss = rememberUpdatedState(colorsCss + "\n" + themeColorsCss)

    LaunchedEffect(moduleId) {
        if (moduleId == null) {
            onFinish()
            return@LaunchedEffect
        }
        prepareWebView(
            activity,
            moduleId,
            webUIState,
            superUserViewModel,
            settingsRepository,
            packageRepository,
            ksuPm,
            appIconDataSource,
            webUiRepository,
            { currentColorsCss.value },
            webViewFactory = ::ViewportWebView,
        )
    }
    DisposableEffect(Unit) {
        onDispose { webUIState.dispose(activity) }
    }
    when (val event = webUIState.uiEvent) {
        is WebUIEvent.Close -> LaunchedEffect(event) { onFinish() }
        else -> Unit
    }
    WebUIScreen(webUIState, onFinish)
}

@Composable
private fun WebUIScreen(state: WebUIState, onFinish: () -> Unit) {
    var webBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    val back: () -> Unit = { webBack?.invoke() ?: onFinish() }
    val event = state.uiEvent
    val prompting = event is WebUIEvent.ShowPrompt
    BackHandler(!prompting) { back() }
    AppScaffold(timeText = {}, containerColor = Color.Transparent) {
        SwipeToDismissBox(onDismissed = back, userSwipeEnabled = !prompting) { background ->
            if (!background) {
                Box(Modifier.fillMaxSize()) {
                    when (event) {
                        is WebUIEvent.Error -> WatchOpenFailureDialog(stringResource(R.string.wear_link_open_failed), onFinish)

                        WebUIEvent.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }

                        else -> {
                            ModuleWebView(state, onFinish, { webBack = it }, enabled = !prompting && state.pageLoaded)
                            if (!state.pageLoaded) {
                                Background {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleWebView(state: WebUIState, onFinish: () -> Unit, onBackChanged: ((() -> Unit)?) -> Unit, enabled: Boolean) {
    val webView = state.webView ?: return
    DisposableEffect(webView) {
        val listener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            if (view.width > 0 && view.height > 0 && !state.isUrlLoaded) {
                webView.loadUrl("https://mui.kernelsu.org/index.html")
                state.isUrlLoaded = true
            }
        }
        webView.addOnLayoutChangeListener(listener)
        onDispose { webView.removeOnLayoutChangeListener(listener) }
    }
    PageWebView(
        webView,
        onExit = onFinish,
        onBackChanged = onBackChanged,
        enabled = enabled,
        pageLoaded = state.pageLoaded,
        pageLoadVersion = state.pageLoadVersion,
    )
    HandleWebUIEvent(state)
    HandleWebViewLifecycle(state)
    HandleConfigurationChanges(state)
}

@Composable
private fun HandleWebUIEvent(state: WebUIState) {
    val fileLauncher = rememberDocumentLauncher(state::handleFileChooserResult)
    val event = state.uiEvent
    if (event is WebUIEvent.ShowFileChooser) {
        LaunchedEffect(event) {
            runCatching { fileLauncher(event.intent) }.onFailure { state.onFileChooserResult(null) }
        }
        return
    }
    val message = when (event) {
        is WebUIEvent.ShowAlert -> event.message
        is WebUIEvent.ShowConfirm -> event.message
        is WebUIEvent.ShowPrompt -> event.message
        else -> return
    }
    val prompt = event as? WebUIEvent.ShowPrompt
    var input by rememberSaveable(event) { mutableStateOf(prompt?.defaultValue.orEmpty()) }
    val title = stringResource(R.string.module_webui_alert, state.moduleName)
    val dialog = rememberCustomDialog { dismiss ->
        fun respond(confirmed: Boolean) {
            when {
                prompt != null -> state.onPromptResult(if (confirmed) input else null)
                event is WebUIEvent.ShowAlert -> state.onAlertResult()
                else -> state.onConfirmResult(confirmed)
            }
            dismiss()
        }
        val spec = rememberListTransformationSpec()
        val exit = key(event) { rememberDialogExit(onDismissRequest = { respond(false) }, onConfirm = { respond(true) }) }
        AlertDialog(
            transformationSpec = spec,
            verticalArrangement = DialogVerticalArrangement,
            contentPadding = dialogContentPadding(),
            visible = true,
            onDismissRequest = exit.cancel,
            modifier = exit.modifier,
            icon = { DialogIcon(Icons.Rounded.Info) },
            title = { Text(title) },
            text = if (prompt == null) ({ Text(message) }) else null,
            content = {
                if (prompt != null) {
                    item {
                        SettingsTextFieldWidget(spec, message, input, { input = it })
                    }
                }
            },
            confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = exit.confirm) },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = exit.cancel) },
        )
    }
    LaunchedEffect(event) { dialog.show() }
}
