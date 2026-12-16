package org.bakasu.bakasu.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.scale
import androidx.core.net.toUri
import coil.compose.AsyncImagePainter
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.data.AppSettingsRepository
import org.bakasu.bakasu.data.theme.ThemeRepository
import org.bakasu.bakasu.domain.model.PaletteStyle

@Stable
class ThemeConfig(
    defaultSeedColor: () -> Int,
) : SharedThemeConfig(defaultSeedColor) {
    var customBackgroundUri by mutableStateOf<Uri?>(null)
    var backgroundSeedColor by mutableIntStateOf(0)
    var backgroundDim by mutableFloatStateOf(0f)
    var backgroundImageLoaded by mutableStateOf(false)
    var isThemeChanging by mutableStateOf(false)
    private val _isEnableBlur = mutableStateOf(false)
    var isEnableBlur: Boolean
        get() = _isEnableBlur.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        set(value) {
            _isEnableBlur.value = value
        }
    private val _isEnableBlurExp = mutableStateOf(false)
    var isEnableBlurExp: Boolean
        get() = _isEnableBlurExp.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        set(value) {
            _isEnableBlurExp.value = value
        }
    var isUseBackgroundSeedColor by mutableStateOf(false)
    var bottomBarStyle by mutableStateOf(BottomBarStyle.MATERIAL3_EXPRESSIVE)
    var liquidGlassBottomBar by mutableStateOf(false)
        internal set
    internal var preferGlassTopAppBar by mutableStateOf(false)
    val canEnableGlassTopAppBar: Boolean
        get() = isEnableBlur && customBackgroundUri != null

    val isGlassTopAppBarEnabled: Boolean
        get() = canEnableGlassTopAppBar && preferGlassTopAppBar

    var topBarBlurRadius by mutableIntStateOf(DefaultTopBarBlurRadius)
        internal set

    fun resetBackgroundState() {
        backgroundImageLoaded = false
        isThemeChanging = true
    }

    fun reset() {
        customBackgroundUri = null
        backgroundSeedColor = 0
        forceDarkMode = null
        seedColor = defaultSeedColor()
        useDynamicColor = false
        monetCompatSeedColor = defaultSeedColor()
        dynamicColorSpec = ColorSpec.SpecVersion.SPEC_2021
        dynamicPaletteStyle = PaletteStyle.TonalSpot
        backgroundImageLoaded = false
        isThemeChanging = false
    }
}

private const val DefaultTopBarBlurRadius = 25
val TopBarBlurRadiusRange = 0..60

@Stable
class BackgroundRenderState {
    var imagePainter: AsyncImagePainter? by mutableStateOf(null)
    var imageBitmap: ImageBitmap? by mutableStateOf(null)
    var blurImageBitmap: ImageBitmap? by mutableStateOf(null)
    var blurViewportSize by mutableStateOf(IntSize(0, 0))
    var blurFrameTick by mutableIntStateOf(0)
    var scrollActive by mutableStateOf(false)
    private val scrollingPagers = mutableStateMapOf<Any, Unit>()
    val pagerScrollActive: Boolean
        get() = scrollingPagers.isNotEmpty()
    var seedColor by mutableIntStateOf(0)

    fun updatePagerScroll(owner: Any, active: Boolean) {
        if (active) {
            scrollingPagers[owner] = Unit
        } else {
            scrollingPagers.remove(owner)
        }
    }
}

val LocalBackgroundRenderState = compositionLocalOf<BackgroundRenderState> {
    error("BackgroundRenderState is not provided")
}

class BackgroundManager(
    private val settings: AppSettingsRepository,
    private val config: ThemeConfig,
    private val cardConfig: CardConfig,
    private val themeRepository: ThemeRepository,
) {
    private val tag = "BackgroundManager"

    private companion object {
        /** Name used before backgrounds were stored under a per-save name; still deleted on replace. */
        const val LEGACY_BACKGROUND_FILE_NAME = "custom_background.jpg"

        const val BACKGROUND_FILE_PREFIX = "custom_background_"
    }

    fun saveBackgroundDim(dim: Float) {
        config.backgroundDim = dim
        settings.background.update { it.copy(dim = dim) }
    }

    fun saveEnableBlur(enable: Boolean) {
        config.isEnableBlur = enable
        settings.background.update { it.copy(blur = enable) }
    }

    fun saveGlassTopAppBarEnabled(enabled: Boolean) {
        if (enabled && !config.canEnableGlassTopAppBar) return
        config.preferGlassTopAppBar = enabled
        settings.background.update { it.copy(glassTopBar = enabled) }
    }

    fun updateTopBarBlurRadius(radius: Int) {
        config.topBarBlurRadius = radius.coerceIn(TopBarBlurRadiusRange)
    }

    fun saveTopBarBlurRadius() {
        settings.background.update { it.copy(topBarBlurRadius = config.topBarBlurRadius) }
    }

    fun saveEnableBlurExp(enable: Boolean) {
        config.isEnableBlurExp = enable
        settings.background.update { it.copy(experimentalBlur = enable) }
    }

    fun saveBottomBarStyle(style: BottomBarStyle) {
        config.bottomBarStyle = style
        settings.background.update { it.copy(bottomBarStyle = style.ordinal) }
    }

    fun saveLiquidGlassBottomBar(enabled: Boolean) {
        config.liquidGlassBottomBar = enabled
        settings.background.update { it.copy(liquidGlassBottomBar = enabled) }
    }

    fun saveUseBackgroundSeedColor(enable: Boolean) {
        config.isUseBackgroundSeedColor = enable
        settings.background.update { it.copy(useSeedColor = enable) }
    }

    fun saveEnableHighContrastMode(enable: Boolean) {
        config.isHighContrastMode = enable
        themeRepository.saveHighContrastMode(enable)
    }

    suspend fun saveAndApplyCustomBackground(
        context: Context,
        uri: Uri,
    ): Boolean {
        val appContext = context.applicationContext
        return try {
            val previousUri = config.customBackgroundUri
            val finalUri = withContext(Dispatchers.IO) {
                copyImageToInternalStorage(appContext, uri)
            } ?: return false

            saveBackgroundUri(finalUri)
            config.customBackgroundUri = finalUri
            cardConfig.updateBackground(true)
            withContext(Dispatchers.IO) {
                clearBackgroundBlurCache(appContext)
                deleteBackgroundFile(appContext, previousUri)
            }
            config.backgroundImageLoaded = false

            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(tag, "保存背景失败: ${e.message}", e)
            false
        }
    }

    fun clearCustomBackground(context: Context) {
        val previousUri = config.customBackgroundUri
        saveBackgroundUri(null)
        config.customBackgroundUri = null
        cardConfig.updateBackground(false)
        clearBackgroundBlurCache(context)
        deleteBackgroundFile(context, previousUri)
        config.backgroundImageLoaded = false
    }

    fun loadCustomBackground() {
        val prefs = settings.background.value
        val uriString = prefs.uri

        val newUri = uriString?.toUri()
        config.backgroundSeedColor = if (newUri != null) (prefs.cachedSeedColor ?: 0) else 0

        if (config.customBackgroundUri?.toString() != newUri?.toString()) {
            Log.d(tag, "加载自定义背景: $uriString")
            config.customBackgroundUri = newUri
            config.backgroundImageLoaded = false
            cardConfig.updateBackground(newUri != null)
        }

        config.backgroundDim = prefs.dim.coerceIn(0f, 1f)
        config.isEnableBlur = prefs.blur
        config.liquidGlassBottomBar = prefs.liquidGlassBottomBar
        config.preferGlassTopAppBar = prefs.glassTopBar
        config.topBarBlurRadius = (prefs.topBarBlurRadius ?: DefaultTopBarBlurRadius).coerceIn(TopBarBlurRadiusRange)
        config.isEnableBlurExp = prefs.experimentalBlur
        config.isUseBackgroundSeedColor = prefs.useSeedColor
        config.isHighContrastMode = themeRepository.loadHighContrastMode()
    }

    private fun saveBackgroundUri(uri: Uri?) {
        config.backgroundSeedColor = 0
        settings.background.update { it.copy(uri = uri?.toString(), cachedSeedColor = null) }
    }

    fun clearBackgroundBlurCache(context: Context) {
        runCatching {
            backgroundBlurCacheFile(context).delete()
            legacyBackgroundBlurCacheDir(context).deleteRecursively()
        }.onFailure {
            Log.w(tag, "Failed to clear background blur cache: ${it.message}")
        }
    }

    // A fresh URI makes Coil reload the image instead of reusing the previous request.
    private fun copyImageToInternalStorage(context: Context, uri: Uri): Uri? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val fileName = "$BACKGROUND_FILE_PREFIX${System.currentTimeMillis()}.jpg"
            val file = File(context.filesDir, fileName)

            FileOutputStream(file).use { outputStream ->
                val buffer = ByteArray(8 * 1024)
                var read: Int
                while (inputStream.read(buffer).also { read = it } != -1) {
                    outputStream.write(buffer, 0, read)
                }
                outputStream.flush()
            }
            inputStream.close()

            Uri.fromFile(file)
        } catch (e: Exception) {
            Log.e(tag, "复制图片失败: ${e.message}", e)
            null
        }
    }

    // Delete only saved backgrounds; the blur cache shares this directory.
    private fun deleteBackgroundFile(context: Context, uri: Uri?) {
        val file = uri?.path?.let(::File) ?: return
        val isStoredBackground = file.parentFile == context.filesDir &&
            (file.name == LEGACY_BACKGROUND_FILE_NAME || file.name.startsWith(BACKGROUND_FILE_PREFIX))
        if (!isStoredBackground) return
        runCatching { file.delete() }
            .onFailure { Log.w(tag, "删除背景文件失败: ${it.message}") }
    }
}

suspend fun Bitmap.extractSeedColor(
    maxColors: Int = 128,
    fallbackColorArgb: Int = -12417548,
): Int = withContext(Dispatchers.IO) {
    val scaledBitmap = this@extractSeedColor.scale(128, 128)

    val width = scaledBitmap.width
    val height = scaledBitmap.height
    val pixels = IntArray(width * height)
    scaledBitmap.getPixels(pixels, 0, width, 0, 0, width, height)

    val colorToCountMap: Map<Int, Int> = QuantizerCelebi.quantize(pixels, maxColors)
    val sortedColors: List<Int> = Score.score(colorToCountMap, 10, fallbackColorArgb, true)

    if (scaledBitmap != this@extractSeedColor) {
        scaledBitmap.recycle()
    }

    sortedColors.firstOrNull() ?: fallbackColorArgb
}

fun backgroundBlurCacheFile(context: Context): File = File(context.filesDir, "blured_custom_background.jpg")
internal fun legacyBackgroundBlurCacheDir(context: Context): File = File(context.filesDir, "background_blur_cache")

@Composable
@ReadOnlyComposable
fun isInDarkTheme(themeMode: Boolean?): Boolean = when (themeMode) {
    // 强制深色
    true -> true

    // 强制浅色
    false -> false

    null -> isSystemInDarkTheme() // 跟随系统
}
