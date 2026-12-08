package org.bakasu.bakasu.data.shortcut

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.scale
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.settings.SettingsPlatformRepository
import org.bakasu.bakasu.data.shell.ShortcutRepository
import org.bakasu.bakasu.domain.model.ModuleShortcutType

class WearModuleShortcutRepository(
    private val context: Context,
    private val files: ShortcutRepository,
    private val settings: SettingsPlatformRepository,
) {
    fun uri(moduleId: String, type: ModuleShortcutType) = type.uri(moduleId, settings.intentToken)

    fun existing(moduleId: String, type: ModuleShortcutType): ShortcutInfoCompat? {
        val id = type.shortcutId(moduleId)
        return ShortcutManagerCompat.getShortcuts(
            context,
            ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or ShortcutManagerCompat.FLAG_MATCH_PINNED,
        ).firstOrNull { it.id == id && it.isEnabled }
    }

    suspend fun loadIcon(iconUri: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (iconUri == null) return@withContext null
        // Both root module files and externally selected content can fail to open or decode.
        runCatching {
            val uri = iconUri.toUri()
            val stream = if (uri.scheme == "su") files.openRootFile(uri.path.orEmpty()) else context.contentResolver.openInputStream(uri)
            val bitmap = stream?.use { BitmapFactory.decodeStream(it) } ?: return@runCatching null
            val side = minOf(bitmap.width, bitmap.height)
            val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
            if (side > 512) square.scale(512, 512) else square
        }.getOrNull()
    }

    enum class SaveResult { Updated, PinRequested, PinUnsupported, Failed }

    fun save(moduleId: String, type: ModuleShortcutType, name: String, bitmap: Bitmap?): SaveResult {
        val id = type.shortcutId(moduleId)
        val main = ComponentName(context.packageName, "org.bakasu.bakasu.ui.MainActivity")
        val component = if (context.packageManager.getComponentEnabledSetting(main) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
            ComponentName(context.packageName, "org.bakasu.bakasu.ui.MainActivityAlias")
        } else {
            main
        }
        val intent = Intent(Intent.ACTION_VIEW, uri(moduleId, type)).apply {
            this.component = component
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(name)
            .setIcon(bitmap?.let(IconCompat::createWithBitmap) ?: IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
        return runCatching {
            val pinned = existing(moduleId, type)?.isPinned == true
            val published = ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
            when {
                pinned && published -> SaveResult.Updated
                pinned -> SaveResult.Failed
                !ShortcutManagerCompat.isRequestPinShortcutSupported(context) -> SaveResult.PinUnsupported
                ShortcutManagerCompat.requestPinShortcut(context, shortcut, null) -> SaveResult.PinRequested
                else -> SaveResult.Failed
            }
        }.getOrDefault(SaveResult.Failed)
    }

    fun delete(moduleId: String, type: ModuleShortcutType) = deleteIds(listOf(type.shortcutId(moduleId)))

    fun deleteAll(moduleId: String) = deleteIds(ModuleShortcutType.entries.map { it.shortcutId(moduleId) })

    private fun deleteIds(ids: List<String>) = runCatching {
        ShortcutManagerCompat.removeDynamicShortcuts(context, ids)
        ShortcutManagerCompat.disableShortcuts(context, ids, "")
    }.isSuccess
}
