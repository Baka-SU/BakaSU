package org.bakasu.bakasu.ui.screen.themeSettings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Android
import androidx.compose.material.icons.twotone.Animation
import androidx.compose.material.icons.twotone.Badge
import androidx.compose.material.icons.twotone.BlurOn
import androidx.compose.material.icons.twotone.Brush
import androidx.compose.material.icons.twotone.Check
import androidx.compose.material.icons.twotone.ColorLens
import androidx.compose.material.icons.twotone.Contrast
import androidx.compose.material.icons.twotone.DarkMode
import androidx.compose.material.icons.twotone.DesignServices
import androidx.compose.material.icons.twotone.Dock
import androidx.compose.material.icons.twotone.Draw
import androidx.compose.material.icons.twotone.FormatColorFill
import androidx.compose.material.icons.twotone.FormatSize
import androidx.compose.material.icons.twotone.Info
import androidx.compose.material.icons.twotone.LightMode
import androidx.compose.material.icons.twotone.Opacity
import androidx.compose.material.icons.twotone.Palette
import androidx.compose.material.icons.twotone.Pin
import androidx.compose.material.icons.twotone.Speed
import androidx.compose.material.icons.twotone.Style
import androidx.compose.material.icons.twotone.SwapHoriz
import androidx.compose.material.icons.twotone.Swipe
import androidx.compose.material.icons.twotone.Translate
import androidx.compose.material.icons.twotone.ViewCarousel
import androidx.compose.material.icons.twotone.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.materialkolor.dynamiccolor.ColorSpec
import com.yalantis.ucrop.UCrop
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.AnimationSpeed
import org.bakasu.bakasu.domain.model.availablePaletteStyles
import org.bakasu.bakasu.domain.model.supportedColorSpecs
import org.bakasu.bakasu.ui.component.AppTopAppBar
import org.bakasu.bakasu.ui.component.ConfirmResult
import org.bakasu.bakasu.ui.component.KeyPointSlider
import org.bakasu.bakasu.ui.component.rememberCollapsedTopAppBarState
import org.bakasu.bakasu.ui.component.rememberConfirmDialog
import org.bakasu.bakasu.ui.component.settings.AppBackButton
import org.bakasu.bakasu.ui.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.component.settings.SegmentedColumnScope
import org.bakasu.bakasu.ui.component.settings.SettingsBaseWidget
import org.bakasu.bakasu.ui.component.settings.SettingsChooseDialog
import org.bakasu.bakasu.ui.component.settings.SettingsChooseWidget
import org.bakasu.bakasu.ui.component.settings.SettingsJumpPageWidget
import org.bakasu.bakasu.ui.component.settings.SettingsSwitchWidget
import org.bakasu.bakasu.ui.navigation.LocalNavigator
import org.bakasu.bakasu.ui.screen.themeSettings.component.LanguageSelectionDialog
import org.bakasu.bakasu.ui.screen.themeSettings.component.ThemeSettingsDialogs
import org.bakasu.bakasu.ui.screen.themeSettings.crop.BackgroundCropActivity
import org.bakasu.bakasu.ui.theme.BackgroundManager
import org.bakasu.bakasu.ui.theme.BottomBarStyle
import org.bakasu.bakasu.ui.theme.CardConfig
import org.bakasu.bakasu.ui.theme.ThemeConfig
import org.bakasu.bakasu.ui.theme.TopBarBlurRadiusRange
import org.bakasu.bakasu.ui.theme.blurSource
import org.bakasu.bakasu.ui.util.adaptiveScaffoldWindowInsets
import org.bakasu.bakasu.ui.util.colorSpecLabel
import org.bakasu.bakasu.ui.util.paletteLabel
import org.bakasu.bakasu.ui.viewmodel.HomeUiAction
import org.bakasu.bakasu.ui.viewmodel.HomeUiState
import org.bakasu.bakasu.ui.viewmodel.HomeViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleUiAction
import org.bakasu.bakasu.ui.viewmodel.ModuleUiState
import org.bakasu.bakasu.ui.viewmodel.ModuleViewModel
import org.bakasu.bakasu.ui.viewmodel.PredictiveBackAnimation
import org.bakasu.bakasu.ui.viewmodel.PredictiveBackExitDirection
import org.bakasu.bakasu.ui.viewmodel.SettingsUiAction
import org.bakasu.bakasu.ui.viewmodel.SettingsUiState
import org.bakasu.bakasu.ui.viewmodel.SettingsViewModel
import org.bakasu.bakasu.ui.viewmodel.dpiFriendlyNameRes
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ThemeSettingsScreen(
    settingsViewModel: SettingsViewModel,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberCollapsedTopAppBarState())
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    val homeViewModel = koinViewModel<HomeViewModel>()
    val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()

    val moduleViewModel = koinViewModel<ModuleViewModel>()
    val moduleUiState by moduleViewModel.uiState.collectAsStateWithLifecycle()

    var pendingBackgroundImageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingExternalCropOutputUri by remember { mutableStateOf<Uri?>(null) }
    var showCropMethodDialog by remember { mutableStateOf(false) }

    val externalCropUnavailable = stringResource(R.string.background_external_crop_unavailable)
    val backgroundCropFailed = stringResource(R.string.background_crop_failed)

    val uCropLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.let { data ->
                UCrop.getOutput(data)?.let {
                    settingsViewModel.dispatch(
                        SettingsUiAction.SetCustomBackground(it.toString()),
                    )
                }
            }
        } else if (result.resultCode == UCrop.RESULT_ERROR) {
            Toast.makeText(
                context,
                backgroundCropFailed,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val externalCropLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val outputUri = pendingExternalCropOutputUri ?: result.data?.data
            outputUri?.let {
                settingsViewModel.dispatch(
                    SettingsUiAction.SetCustomBackground(it.toString()),
                )
            }
        }
        pendingExternalCropOutputUri = null
    }

    val launchInAppCrop = { sourceUri: Uri ->
        val outputUri = createBackgroundCropOutputUri(context, "background_crop_ucrop")
        val (screenWidth, screenHeight) = context.backgroundCropSize()
        val intent = Intent(context, BackgroundCropActivity::class.java).apply {
            putExtra(UCrop.EXTRA_INPUT_URI, sourceUri)
            putExtra(UCrop.EXTRA_OUTPUT_URI, outputUri)
            putExtra(UCrop.EXTRA_ASPECT_RATIO_X, screenWidth.toFloat())
            putExtra(UCrop.EXTRA_ASPECT_RATIO_Y, screenHeight.toFloat())
            putExtra(UCrop.EXTRA_MAX_SIZE_X, screenWidth)
            putExtra(UCrop.EXTRA_MAX_SIZE_Y, screenHeight)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }

        uCropLauncher.launch(intent)
    }

    val launchExternalCrop = { sourceUri: Uri ->
        val uri = createBackgroundCropOutputUri(context, "background_crop_external")
        context.contentResolver.openInputStream(sourceUri)?.use { inputStream ->
            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                inputStream.copyTo(outputStream)
            }
        }

        val (screenWidth, screenHeight) = context.backgroundCropSize()
        val intent = Intent("com.android.camera.action.CROP").apply {
            setDataAndType(uri, "image/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            putExtra("crop", "true")
            putExtra("aspectX", screenWidth)
            putExtra("aspectY", screenHeight)
            putExtra("outputX", screenWidth)
            putExtra("outputY", screenHeight)
            putExtra("return-data", false)
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
        }

        try {
            pendingExternalCropOutputUri = uri
            externalCropLauncher.launch(intent)
        } catch (t: Throwable) {
            Log.e("ThemeSettings", "External Crop failed, fallback to in-app crop", t)
            pendingExternalCropOutputUri = null
            Toast.makeText(
                context,
                externalCropUnavailable,
                Toast.LENGTH_SHORT,
            ).show()
            launchInAppCrop(sourceUri)
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        uri?.let {
            pendingBackgroundImageUri = it
            showCropMethodDialog = true
        }
    }

    SettingsChooseDialog(
        show = showCropMethodDialog,
        title = stringResource(R.string.background_crop_method_title),
        items = listOf(
            stringResource(R.string.background_crop_method_in_app),
            stringResource(R.string.background_crop_method_external),
        ),
        selectedIndex = 0,
        onDismiss = {
            showCropMethodDialog = false
            pendingBackgroundImageUri = null
        },
        onSelectedIndexChange = { index ->
            pendingBackgroundImageUri?.let { sourceUri ->
                when (index) {
                    0 -> launchInAppCrop(sourceUri)
                    1 -> launchExternalCrop(sourceUri)
                }
            }
        },
    )

    ThemeSettingsDialogs(
        state = settingsState,
        viewModel = settingsViewModel,
    )

    val navigator = LocalNavigator.current

    Scaffold(
        contentWindowInsets = adaptiveScaffoldWindowInsets(),
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AppTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.theme_settings),
                    )
                },
                navigationIcon = {
                    AppBackButton(
                        onClick = {
                            navigator.pop()
                        },
                    )
                },
                scrollBehavior = scrollBehavior,
            )
        },
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .blurSource(),
        ) {
            item {
                Spacer(modifier = Modifier.height(paddingValues.calculateTopPadding()))
            }

            item {
                AppearanceSettings(
                    state = settingsState,
                    viewModel = settingsViewModel,
                    coroutineScope = coroutineScope,
                )
            }

            item {
                CustomBackgroundSection(
                    state = settingsState,
                    viewModel = settingsViewModel,
                    pickImageLauncher = pickImageLauncher,
                    coroutineScope = coroutineScope,
                )
            }

            item {
                // Predictive Back Settings
                SegmentedColumn(
                    title = stringResource(R.string.predictive_back_settings),
                ) {
                    item {
                        PredictiveBackAnimationWidget(settingsState) { animation ->
                            settingsViewModel.dispatch(
                                SettingsUiAction.SetPredictiveBackAnimation(animation),
                            )
                        }
                    }
                    item(
                        visible = settingsState.predictiveBackAnimation == PredictiveBackAnimation.Scale,
                    ) {
                        PredictiveBackAnimationDirectionWidget(settingsState) { direction ->
                            settingsViewModel.dispatch(
                                SettingsUiAction.SetPredictiveBackExitDirection(direction),
                            )
                        }
                    }
                }
            }

            item {
                SegmentedColumn(
                    title = stringResource(R.string.settings_pager_gesture_mode),
                ) {
                    item {
                        SettingsSwitchWidget(
                            icon = Icons.TwoTone.Swipe,
                            title = stringResource(R.string.settings_enable_swipe_dismiss),
                            description = stringResource(R.string.settings_enable_swipe_dismiss_summary),
                            checked = settingsState.enableSwipeDismiss,
                            onCheckedChange = { enabled ->
                                settingsViewModel.dispatch(
                                    SettingsUiAction.SetSwipeDismiss(enabled),
                                )
                            },
                        )
                    }
                    item {
                        SettingsChooseWidget(
                            icon = Icons.TwoTone.ViewCarousel,
                            title = stringResource(R.string.settings_pager_gesture_mode),
                            items = listOf(
                                stringResource(R.string.settings_pager_gesture_native),
                                stringResource(R.string.settings_pager_gesture_cross_axis),
                                stringResource(R.string.settings_pager_gesture_ios_like),
                            ),
                            selectedIndex = settingsState.pagerInterceptionMode.coerceIn(0, 2),
                            onSelectedIndexChange = { index ->
                                settingsViewModel.dispatch(
                                    SettingsUiAction.SetPagerInterceptionMode(index),
                                )
                            },
                        )
                    }
                }
            }

            item {
                CustomizationSettings(
                    homeUiState = homeUiState,
                    homeViewModel = homeViewModel,
                    moduleUiState = moduleUiState,
                    moduleViewModel = moduleViewModel,
                    settingsUiState = settingsState,
                    settingsViewModel = settingsViewModel,
                )
            }

            item {
                Spacer(modifier = Modifier.height(paddingValues.calculateBottomPadding()))
            }
        }
    }
}

private fun Context.backgroundCropSize(): Pair<Int, Int> {
    val displayMetrics = resources.displayMetrics
    return displayMetrics.widthPixels to displayMetrics.heightPixels
}

private fun createBackgroundCropOutputUri(context: Context, prefix: String): Uri {
    val outputFile = File(context.cacheDir, "${prefix}_${System.currentTimeMillis()}.jpg").apply {
        parentFile?.mkdirs()
        delete()
        createNewFile()
        deleteOnExit()
    }

    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        outputFile,
    )
}

@Composable
fun PredictiveBackAnimationWidget(
    uiState: SettingsUiState,
    onSelect: (PredictiveBackAnimation) -> Unit,
) {
    SettingsChooseWidget(
        icon = Icons.TwoTone.Animation,
        title = stringResource(R.string.predictive_back_animation),
        items = PredictiveBackAnimation.entries.map { stringResource(it.resId) },
        selectedIndex = uiState.predictiveBackAnimation.ordinal,
        onSelectedIndexChange = { index ->
            PredictiveBackAnimation.entries.getOrNull(index)?.let(onSelect)
        },
    )
}

@Composable
fun PredictiveBackAnimationDirectionWidget(
    uiState: SettingsUiState,
    onSelect: (PredictiveBackExitDirection) -> Unit,
) {
    SettingsChooseWidget(
        icon = Icons.TwoTone.SwapHoriz,
        title = stringResource(R.string.predictive_back_exit_direction),
        items = PredictiveBackExitDirection.entries.map { stringResource(it.resId) },
        selectedIndex = uiState.predictiveBackExitDirection.ordinal,
        onSelectedIndexChange = { index ->
            PredictiveBackExitDirection.entries.getOrNull(index)?.let(onSelect)
        },
    )
}

@Composable
private fun AppearanceSettings(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    coroutineScope: CoroutineScope,
) {
    val themeConfig: ThemeConfig = koinInject()
    val cardConfig: CardConfig = koinInject()
    val backgroundManager: BackgroundManager = koinInject()
    val paletteStyles = state.dynamicColorSpec.availablePaletteStyles()
    val floatingBar = themeConfig.bottomBarStyle == BottomBarStyle.FLOATING
    val windowSize = LocalWindowInfo.current.containerSize
    val isPortrait = windowSize.height > windowSize.width
    var previewSpeed by remember(state.animationSpeed) { mutableFloatStateOf(state.animationSpeed) }
    val previewDpi = remember(state.tempDpi) { mutableIntStateOf(state.tempDpi) }
    val dpiName by remember(previewDpi) { derivedStateOf { dpiFriendlyNameRes(previewDpi.intValue) } }
    val sliderColor = if (themeConfig.isEnableBlurExp) {
        Color.Transparent
    } else {
        MaterialTheme.colorScheme.surfaceBright.copy(alpha = cardConfig.cardAlpha)
    }
    SegmentedColumn(title = stringResource(R.string.appearance_settings)) {
        item {
            LanguageSetting(state = state, viewModel = viewModel)
        }

        item {
            SettingsChooseWidget(
                icon = Icons.TwoTone.DarkMode,
                title = stringResource(R.string.theme_mode),
                items = state.themeOptions.map { stringResource(it) },
                selectedIndex = state.themeMode,
                onSelectedIndexChange = { index ->
                    viewModel.dispatch(SettingsUiAction.SetThemeMode(index))
                },
            )
        }

        expandableItem(
            expanded = !state.useDynamicColor,
            topContent = {
                SettingsSwitchWidget(
                    icon = Icons.TwoTone.ColorLens,
                    title = stringResource(R.string.dynamic_color_title),
                    description = stringResource(R.string.dynamic_color_summary),
                    checked = state.useDynamicColor,
                    onCheckedChange = { enabled ->
                        viewModel.dispatch(SettingsUiAction.SetDynamicColor(enabled))
                    },
                )
            },
        ) {
            item(
                visible = !state.useDynamicColor,
                topPadding = 1.dp,
            ) {
                ThemeColorSelection(viewModel = viewModel)
            }
        }

        item {
            SettingsChooseWidget(
                icon = Icons.TwoTone.Style,
                title = stringResource(R.string.dynamic_palette_style),
                items = paletteStyles.map { paletteLabel(it) },
                selectedIndex = paletteStyles.indexOf(state.dynamicPaletteStyle).coerceAtLeast(0),
                onSelectedIndexChange = { index ->
                    viewModel.dispatch(SettingsUiAction.SetDynamicPaletteStyle(paletteStyles[index]))
                },
            )
        }

        item {
            SettingsChooseWidget(
                icon = Icons.TwoTone.DesignServices,
                title = stringResource(R.string.dynamic_color_spec),
                items = supportedColorSpecs.map { colorSpecLabel(it) },
                selectedIndex = supportedColorSpecs.indexOf(state.dynamicColorSpec),
                onSelectedIndexChange = { index ->
                    viewModel.dispatch(
                        SettingsUiAction.SetDynamicColorSpec(
                            supportedColorSpecs.getOrElse(index) {
                                ColorSpec.SpecVersion.SPEC_2021
                            },
                        ),
                    )
                },
            )
        }

        item(forceFlatBottom = true) {
            SettingsBaseWidget(
                icon = Icons.TwoTone.Speed,
                title = stringResource(R.string.animation_speed),
            ) {
                SliderValue {
                    val speed = previewSpeed
                    val preset = AnimationSpeed.entries.firstOrNull { it.multiplier == speed }
                    if (preset == null) stringResource(R.string.animation_speed_custom, speed) else stringResource(preset.shortLabel)
                }
            }
        }

        sliderItem(sliderColor) {
            val title = stringResource(R.string.animation_speed)
            val resources = LocalResources.current
            KeyPointSlider(
                value = { previewSpeed },
                onValueChange = { previewSpeed = (it * 100).roundToInt() / 100f },
                modifier = Modifier.semantics {
                    contentDescription = title
                    val speed = previewSpeed
                    val preset = AnimationSpeed.entries.firstOrNull { it.multiplier == speed }
                    stateDescription = if (preset == null) {
                        resources.getString(R.string.animation_speed_custom, speed)
                    } else {
                        resources.getString(preset.label)
                    }
                },
                valueRange = AnimationSpeed.range,
                keyPoints = remember { AnimationSpeed.entries.filterIndexed { i, _ -> i != 0 && i != AnimationSpeed.entries.size - 1 }.map { it.multiplier } },
                magnetThreshold = 0.01f,
                onValueChangeFinished = {
                    if (previewSpeed != state.animationSpeed) {
                        viewModel.dispatch(SettingsUiAction.SetAnimationSpeed(previewSpeed))
                    }
                },
            )
        }

        item(
            forceFlatBottom = true,
        ) {
            SettingsBaseWidget(
                icon = Icons.TwoTone.FormatSize,
                title = stringResource(R.string.app_dpi_title),
                description = stringResource(R.string.app_dpi_summary),
                onClick = {},
            ) {
                SliderValue { stringResource(dpiName) }
            }
        }

        sliderItem(sliderColor) {
            DpiSliderControls(
                state = state,
                previewDpi = previewDpi,
                viewModel = viewModel,
                coroutineScope = coroutineScope,
            )
        }

        item(visible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            SettingsSwitchWidget(
                icon = Icons.TwoTone.BlurOn,
                title = stringResource(id = R.string.settings_config_enable_blur),
                description = stringResource(id = R.string.settings_config_enable_blur_summary),
                checked = themeConfig.isEnableBlur,
                onCheckedChange = { isChecked ->
                    backgroundManager.saveEnableBlur(isChecked)
                    if (!isChecked) {
                        backgroundManager.saveEnableBlurExp(false)
                    }
                },
            )
        }

        expandableItem(
            animatedVisibility = isPortrait,
            expanded = floatingBar && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
            topContent = {
                SettingsSwitchWidget(
                    icon = Icons.TwoTone.Dock,
                    title = stringResource(R.string.enable_floating_bottom_bar),
                    description = stringResource(R.string.enable_floating_bottom_bar_summary),
                    checked = floatingBar,
                    onCheckedChange = { enabled ->
                        val style = if (enabled) BottomBarStyle.FLOATING else BottomBarStyle.MATERIAL3_EXPRESSIVE
                        backgroundManager.saveBottomBarStyle(style)
                    },
                )
            },
        ) {
            item(topPadding = 1.dp) {
                SettingsSwitchWidget(
                    icon = Icons.TwoTone.Opacity,
                    title = stringResource(R.string.liquid_glass_bottom_bar),
                    description = stringResource(R.string.liquid_glass_bottom_bar_summary),
                    enabled = themeConfig.isEnableBlur,
                    checked = themeConfig.liquidGlassBottomBar,
                    onCheckedChange = backgroundManager::saveLiquidGlassBottomBar,
                )
            }
        }

        item {
            SettingsSwitchWidget(
                icon = Icons.TwoTone.Wallpaper,
                title = stringResource(id = R.string.settings_flash_card_background),
                description = stringResource(id = R.string.settings_flash_card_background_summary),
                enabled = !state.isCustomBackgroundEnabled,
                checked = state.isCustomBackgroundEnabled || state.isFlashCardBackgroundEnabled,
                onCheckedChange = { isChecked ->
                    viewModel.dispatch(SettingsUiAction.SetFlashCardBackground(isChecked))
                },
            )
        }
    }
}

@Composable
private fun CustomBackgroundSection(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    pickImageLauncher: ManagedActivityResultLauncher<String, Uri?>,
    coroutineScope: CoroutineScope,
) {
    val themeConfig: ThemeConfig = koinInject()
    val backgroundManager: BackgroundManager = koinInject()
    SegmentedColumn(title = stringResource(R.string.settings_custom_background)) {
        expandableItem(
            expanded = state.isCustomBackgroundEnabled,
            topContent = {
                CustomBackgroundSettings(
                    state = state,
                    viewModel = viewModel,
                    pickImageLauncher = pickImageLauncher,
                )
            },
            bottomContent = {
                backgroundAdjustmentControls(
                    state,
                    viewModel,
                    coroutineScope,
                    themeConfig,
                    backgroundManager,
                )
            },
        )

        item(visible = state.isCustomBackgroundEnabled) {
            SettingsSwitchWidget(
                icon = Icons.TwoTone.BlurOn,
                title = stringResource(R.string.settings_enable_glass_top_app_bar),
                description = stringResource(R.string.settings_enable_glass_top_app_bar_summary),
                descriptionColumnContent = {
                    Text(
                        text = stringResource(R.string.settings_enable_glass_top_app_bar_warning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.alpha(if (themeConfig.canEnableGlassTopAppBar) 1f else 0.38f),
                    )
                },
                enabled = themeConfig.canEnableGlassTopAppBar,
                checked = themeConfig.isGlassTopAppBarEnabled,
                onCheckedChange = backgroundManager::saveGlassTopAppBarEnabled,
            )
        }

        item(visible = themeConfig.isGlassTopAppBarEnabled) {
            val radius = themeConfig.topBarBlurRadius
            val radiusSliderValue by animateFloatAsState(
                targetValue = radius.toFloat(),
                label = "Progressive Blur Radius Slider Animation",
            )
            SettingsBaseWidget(
                icon = Icons.TwoTone.BlurOn,
                title = stringResource(R.string.settings_top_bar_blur_radius),
                descriptionColumnContent = {
                    KeyPointSlider(
                        value = { radiusSliderValue },
                        onValueChange = { backgroundManager.updateTopBarBlurRadius(it.roundToInt()) },
                        onValueChangeFinished = backgroundManager::saveTopBarBlurRadius,
                        valueRange = TopBarBlurRadiusRange.first.toFloat()..TopBarBlurRadiusRange.last.toFloat(),
                        keyPoints = listOf(15f, 30f, 45f),
                    )
                },
            ) {
                Box(contentAlignment = Alignment.CenterEnd) {
                    Text( // Reserve max label width so the slider does not jump as digits change
                        text = stringResource(
                            R.string.settings_top_bar_blur_radius_value,
                            TopBarBlurRadiusRange.last,
                        ),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        modifier = Modifier.alpha(0f),
                    )
                    Text(
                        text = stringResource(R.string.settings_top_bar_blur_radius_value, radius),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomizationSettings(
    homeUiState: HomeUiState,
    moduleUiState: ModuleUiState,
    settingsUiState: SettingsUiState,
    settingsViewModel: SettingsViewModel,
    homeViewModel: HomeViewModel,
    moduleViewModel: ModuleViewModel,
) {
    SegmentedColumn(title = stringResource(R.string.custom_settings)) {
        item {
            SettingsSwitchWidget(
                icon = Icons.TwoTone.Android,
                title = stringResource(R.string.icon_switch_title),
                description = stringResource(R.string.icon_switch_summary),
                checked = settingsUiState.useAltIcon,
                onCheckedChange = { enabled ->
                    settingsViewModel.dispatch(SettingsUiAction.SetAlternateIcon(enabled))
                },
            )
        }

        item {
            SettingsSwitchWidget(
                icon = Icons.TwoTone.Info,
                title = stringResource(R.string.show_more_module_info),
                description = stringResource(R.string.show_more_module_info_summary),
                checked = moduleUiState.showMoreModuleInfo,
                onCheckedChange = { enabled ->
                    moduleViewModel.dispatch(ModuleUiAction.SetShowMoreInfo(enabled))
                },
            )
        }

        item {
            SettingsSwitchWidget(
                icon = Icons.TwoTone.FormatSize,
                title = stringResource(R.string.settings_custom_monospace_font),
                description = stringResource(R.string.settings_custom_monospace_font_summary),
                checked = settingsUiState.useBuiltinMonoFont,
                onCheckedChange = { settingsViewModel.handleBuiltinMonospaceFontChange(it) },
            )
        }

        item {
            SettingsSwitchWidget(
                icon = Icons.TwoTone.Brush,
                title = stringResource(R.string.simple_mode),
                description = stringResource(R.string.simple_mode_summary),
                checked = homeUiState.isSimpleMode,
                onCheckedChange = { enabled ->
                    homeViewModel.dispatch(HomeUiAction.SetSimpleMode(enabled))
                },
            )
        }

        item {
            SettingsSwitchWidget(
                icon = Icons.TwoTone.Pin,
                title = stringResource(R.string.navigation_bar_badge),
                description = stringResource(R.string.navigation_bar_badge_summary),
                checked = homeUiState.showNavigationBarBadge,
                onCheckedChange = { enabled ->
                    homeViewModel.dispatch(HomeUiAction.SetNavigationBarBadge(enabled))
                },
            )
        }

        item {
            SettingsSwitchWidget(
                icon = Icons.TwoTone.Badge,
                title = stringResource(R.string.home_card_icons),
                description = stringResource(R.string.home_card_icons_summary),
                checked = homeUiState.showHomeCardIcons,
                onCheckedChange = { enabled ->
                    homeViewModel.dispatch(HomeUiAction.SetHomeCardIcons(enabled))
                },
            )
        }
    }
}

@Composable
private fun ThemeColorSelection(viewModel: SettingsViewModel) {
    val themeConfig: ThemeConfig = koinInject()
    SettingsBaseWidget(
        icon = Icons.TwoTone.Palette,
        title = stringResource(R.string.theme_color),
        description = themeConfig.seedColor.toSeedColorHex(),
        onClick = {
            viewModel.dispatch(SettingsUiAction.SetThemeColorDialogVisible(true))
        },
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color(themeConfig.seedColor)),
        )
    }
}

private fun Int.toSeedColorHex(): String = "#%06X".format(this and 0x00FFFFFF)

private fun SegmentedColumnScope.sliderItem(
    color: Color,
    content: @Composable () -> Unit,
) {
    item(topPadding = 1.dp, forceFlatTop = true) { shape ->
        Surface(modifier = Modifier.clip(shape), color = color) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun SliderValue(
    modifier: Modifier = Modifier,
    secondary: Boolean = false,
    label: @Composable () -> String,
) {
    Text(
        text = label(),
        style = if (secondary) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
        color = if (secondary) Color.Unspecified else MaterialTheme.colorScheme.primary,
        modifier = modifier.graphicsLayer(),
    )
}

@Composable
private fun DpiSliderControls(
    state: SettingsUiState,
    previewDpi: MutableIntState,
    viewModel: SettingsViewModel,
    coroutineScope: CoroutineScope,
) {
    val confirmDialog = rememberConfirmDialog()
    val dpiConfirmTitle = stringResource(R.string.dpi_confirm_title)
    val dpiConfirmMessage =
        stringResource(R.string.dpi_confirm_message, state.currentDpi, state.tempDpi)
    val confirmText = stringResource(R.string.confirm)
    val cancelText = stringResource(R.string.cancel)

    KeyPointSlider(
        value = { previewDpi.intValue.toFloat() },
        onValueChange = { previewDpi.intValue = it.roundToInt() },
        valueRange = 160f..600f,
        keyPoints = remember(state.dpiPresets) { state.dpiPresets.values.map { it.toFloat() } },
        onValueChangeFinished = {
            if (previewDpi.intValue != state.tempDpi) {
                viewModel.dispatch(SettingsUiAction.SetTempDpi(previewDpi.intValue))
            }
        },
    )

    val selectedPreset by remember(previewDpi, state.dpiPresets) {
        derivedStateOf { previewDpi.intValue.takeIf { it in state.dpiPresets.values } }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        state.dpiPresets.forEach { (nameResource, dpi) ->
            val isSelected = selectedPreset == dpi
            val buttonColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceBright
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(buttonColor)
                    .clickable {
                        viewModel.dispatch(SettingsUiAction.SetTempDpi(dpi))
                    }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(nameResource),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    SliderValue(modifier = Modifier.padding(top = 8.dp), secondary = true) {
        val dpi = previewDpi.intValue
        stringResource(R.string.dpi_preview, stringResource(dpiFriendlyNameRes(dpi)), dpi)
    }

    Button(
        onClick = {
            coroutineScope.launch {
                val confirmResult = confirmDialog.awaitConfirm(
                    title = dpiConfirmTitle,
                    content = dpiConfirmMessage,
                    confirm = confirmText,
                    dismiss = cancelText,
                )

                if (confirmResult != ConfirmResult.Confirmed) return@launch

                viewModel.dispatch(SettingsUiAction.ApplyDpi)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        enabled = state.tempDpi != state.currentDpi,
    ) {
        Icon(
            Icons.TwoTone.Check,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(R.string.dpi_apply_settings))
    }
}

@Composable
private fun CustomBackgroundSettings(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    pickImageLauncher: ManagedActivityResultLauncher<String, Uri?>,
) {
    // TODO Portrait/Landscape wallpaper split

    SettingsSwitchWidget(
        icon = Icons.TwoTone.Wallpaper,
        title = stringResource(id = R.string.settings_custom_background),
        description = stringResource(id = R.string.settings_custom_background_summary),
        checked = state.isCustomBackgroundEnabled,
        onCheckedChange = { isChecked ->
            if (isChecked) {
                pickImageLauncher.launch("image/*")
            } else {
                viewModel.dispatch(SettingsUiAction.RemoveCustomBackground)
            }
        },
    )
}

private fun SegmentedColumnScope.backgroundAdjustmentControls(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    coroutineScope: CoroutineScope,
    themeConfig: ThemeConfig,
    backgroundManager: BackgroundManager,
) {
    item(
        topPadding = 1.dp,
    ) {
        AlphaSlider(
            state = state,
            viewModel = viewModel,
            coroutineScope = coroutineScope,
        )
    }

    item(
        topPadding = 1.dp,
    ) {
        DimSlider(
            state = state,
            viewModel = viewModel,
            coroutineScope = coroutineScope,
        )
    }

    item(visible = themeConfig.isEnableBlur, topPadding = 1.dp) {
        SettingsSwitchWidget(
            icon = Icons.TwoTone.Draw,
            title = stringResource(id = R.string.settings_exp_draw_background_to_blur),
            description = stringResource(id = R.string.settings_exp_draw_background_to_blur_description),
            isError = true,
            checked = themeConfig.isEnableBlurExp,
            onCheckedChange = { isChecked ->
                backgroundManager.saveEnableBlurExp(isChecked)
            },
        )
    }

    item(
        visible = state.useDynamicColor,
        topPadding = 1.dp,
    ) {
        SettingsSwitchWidget(
            icon = Icons.TwoTone.FormatColorFill,
            title = stringResource(id = R.string.settings_config_use_custom_background_seed_color),
            description = stringResource(id = R.string.settings_config_use_custom_background_seed_color_summary),
            checked = themeConfig.isUseBackgroundSeedColor,
            onCheckedChange = { isChecked ->
                backgroundManager.saveUseBackgroundSeedColor(isChecked)
            },
        )
    }

    item(
        visible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        topPadding = 1.dp,
    ) {
        SettingsSwitchWidget(
            icon = Icons.TwoTone.Contrast,
            title = stringResource(id = R.string.settings_custom_enable_high_contrast),
            description = stringResource(id = R.string.settings_custom_enable_high_contrast_summary),
            checked = themeConfig.isHighContrastMode,
            onCheckedChange = { isChecked ->
                backgroundManager.saveEnableHighContrastMode(isChecked)
            },
        )
    }
}

@Composable
private fun AlphaSlider(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    coroutineScope: CoroutineScope,
) {
    SettingsBaseWidget(
        icon = Icons.TwoTone.Opacity,
        title = stringResource(R.string.settings_card_alpha),
        descriptionColumnContent = {
            val alphaSliderValue by animateFloatAsState(
                targetValue = state.cardAlpha,
                label = "Alpha Slider Animation",
            )

            KeyPointSlider(
                value = { alphaSliderValue },
                onValueChange = { newValue ->
                    viewModel.dispatch(SettingsUiAction.SetCardAlpha(newValue))
                },
                onValueChangeFinished = {
                    coroutineScope.launch(Dispatchers.IO) {
                        viewModel.dispatch(SettingsUiAction.SaveCardConfig)
                    }
                },
                valueRange = 0f..1f,
                keyPoints = listOf(0.25f, 0.5f, 0.75f),
            )
        },
    ) {
        Box(contentAlignment = Alignment.CenterEnd) {
            Text( // Some stupid way to solve measure problem
                text = "100%",
                style = MaterialTheme.typography.labelMediumEmphasized,
                modifier = Modifier.alpha(0f),
            )
            Text(
                text = "${(state.cardAlpha * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMediumEmphasized,
            )
        }
    }
}

@Composable
private fun DimSlider(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    coroutineScope: CoroutineScope,
) {
    SettingsBaseWidget(
        icon = Icons.TwoTone.LightMode,
        title = stringResource(R.string.settings_background_dim),
        descriptionColumnContent = {
            val dimSliderValue by animateFloatAsState(
                targetValue = state.backgroundDim,
                label = "Dim Slider Animation",
            )

            KeyPointSlider(
                value = { dimSliderValue },
                onValueChange = { newValue ->
                    viewModel.dispatch(SettingsUiAction.SetBackgroundDim(newValue))
                },
                onValueChangeFinished = {
                    coroutineScope.launch(Dispatchers.IO) {
                        viewModel.dispatch(SettingsUiAction.SaveCardConfig)
                    }
                },
                valueRange = 0f..1f,
                keyPoints = listOf(0.25f, 0.5f, 0.75f),
            )
        },
    ) {
        Box(contentAlignment = Alignment.CenterEnd) {
            Text( // Some stupid way to solve measure problem
                text = "100%",
                style = MaterialTheme.typography.labelMediumEmphasized,
                modifier = Modifier.alpha(0f),
            )

            Text(
                text = "${(state.backgroundDim * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMediumEmphasized,
            )
        }
    }
}

@Composable
private fun LanguageSetting(state: SettingsUiState, viewModel: SettingsViewModel) {
    val language = stringResource(id = R.string.settings_language)
    val languageSystemDefault = stringResource(R.string.language_system_default)

    // Compute display name based on current app locale
    val currentLanguageDisplay = remember(state.currentAppLocale) {
        val locale = state.currentAppLocale
        if (locale != null) {
            locale.getDisplayName(locale)
        } else {
            languageSystemDefault
        }
    }

    SettingsJumpPageWidget(
        icon = Icons.TwoTone.Translate,
        title = language,
        description = currentLanguageDisplay,
        onClick = {
            viewModel.dispatch(SettingsUiAction.SetLanguageDialogVisible(true))
        },
    )

    // Language Selection Dialog
    if (state.showLanguageDialog) {
        LanguageSelectionDialog(
            currentLocale = state.currentAppLocale?.let { locale ->
                if (locale.country.isEmpty()) locale.language else "${locale.language}_${locale.country}"
            } ?: "system",
            onLanguageSelected = { localeTag ->
                // Update local state immediately
                viewModel.dispatch(SettingsUiAction.SetLanguage(localeTag))
                // Apply locale change immediately for Android < 13
                viewModel.dispatch(SettingsUiAction.RestartActivity)
            },
            onDismiss = {
                viewModel.dispatch(SettingsUiAction.SetLanguageDialogVisible(false))
            },
        )
    }
}
