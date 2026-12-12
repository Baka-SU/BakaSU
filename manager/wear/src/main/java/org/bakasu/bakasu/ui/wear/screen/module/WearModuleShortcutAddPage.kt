package org.bakasu.bakasu.ui.wear.screen.module

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.shortcut.WearModuleShortcutRepository
import org.bakasu.bakasu.data.shortcut.WearModuleShortcutRepository.SaveResult
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.ModuleShortcutType
import org.bakasu.bakasu.ui.wear.WearRoute
import org.bakasu.bakasu.ui.wear.component.LocalWearToast
import org.bakasu.bakasu.ui.wear.component.WearActionButton
import org.bakasu.bakasu.ui.wear.component.WearAutoMarqueeText
import org.bakasu.bakasu.ui.wear.component.WearList
import org.bakasu.bakasu.ui.wear.component.WearScaledItem
import org.bakasu.bakasu.ui.wear.component.rememberWearConfirmDialog
import org.bakasu.bakasu.ui.wear.component.settings.SegmentedColumn
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsJumpPageWidget
import org.bakasu.bakasu.ui.wear.component.settings.WearSettingsTextFieldWidget
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.koinInject

@Composable
internal fun WearModuleShortcutAddPage(module: InstalledModule, route: WearRoute.ModuleShortcutAdd, onBack: () -> Unit) {
    val shortcuts = koinInject<WearModuleShortcutRepository>()
    val context = LocalContext.current
    val toast = LocalWearToast.current
    val existing = remember(route) { shortcuts.existing(module.id, route.type) }
    val defaultIcon = route.type.defaultIcon(module)
    var customIcon by rememberSaveable(route) { mutableStateOf<String?>(null) }
    var name by rememberSaveable(route) { mutableStateOf(existing?.shortLabel?.toString() ?: module.name) }
    var preview by remember(route) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(route) { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    val failed = stringResource(R.string.operation_failed)
    val unsupported = stringResource(R.string.module_shortcut_not_supported)
    val updated = stringResource(R.string.module_shortcut_updated)
    val copied = stringResource(R.string.module_shortcut_scheme_copied)
    val noPicker = stringResource(WearR.string.wear_no_system_file_picker)
    val nameLabel = stringResource(R.string.module_shortcut_name_label)
    val typeLabel = stringResource(if (route.type == ModuleShortcutType.Action) WearR.string.wear_execute_action else WearR.string.wear_webui)
    LaunchedEffect(customIcon, defaultIcon) {
        loading = true
        preview = shortcuts.loadIcon(customIcon ?: defaultIcon)
        if (customIcon != null && preview == null) {
            toast.show(failed)
            customIcon = null
            return@LaunchedEffect
        }
        loading = false
    }
    val pickIcon = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) customIcon = uri.toString()
    }
    val delete = rememberWearConfirmDialog(
        stringResource(R.string.module_shortcut_delete),
        stringResource(R.string.confirm_delete),
        subject = listOf(module.name, typeLabel).joinToString("\n"),
        destructive = true,
    ) {
        if (shortcuts.delete(module.id, route.type)) onBack() else toast.show(failed)
    }
    fun save() {
        saving = true
        when (shortcuts.save(module.id, route.type, name, preview)) {
            SaveResult.Updated -> toast.show(updated)

            SaveResult.PinRequested -> Unit

            SaveResult.PinUnsupported -> toast.show(unsupported)

            SaveResult.Failed -> {
                saving = false
                toast.show(failed)
                return
            }
        }
        onBack()
    }
    WearList(
        pageTitle = stringResource(R.string.module_shortcut_title),
        onBack = onBack,
        onConfirm = ::save,
        confirmEnabled = name.isNotBlank() && !loading && !saving,
        confirmLabel = stringResource(if (existing != null) R.string.module_update else android.R.string.ok),
    ) { spec ->
        item {
            WearScaledItem(spec) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val icon = Modifier.size(52.dp).clip(MaterialTheme.shapes.medium)
                    val bitmap = preview
                    if (bitmap != null) {
                        Image(bitmap.asImageBitmap(), null, icon)
                    } else {
                        Image(rememberDrawablePainter(ContextCompat.getDrawable(context, R.mipmap.ic_launcher)), null, icon)
                    }
                    WearAutoMarqueeText(module.name, maxLines = 2)
                    Text(typeLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SegmentedColumn(listOf(R.string.module_shortcut_icon_pick, R.string.module_shortcut_name_label), { it }) { field ->
            if (field == R.string.module_shortcut_name_label) {
                WearSettingsTextFieldWidget(
                    spec,
                    nameLabel,
                    name,
                    { name = it },
                    icon = Icons.Rounded.Edit,
                    errorHint = if (name.isBlank()) stringResource(R.string.module_shortcut_should_not_empty) else null,
                )
                return@SegmentedColumn
            }
            if (customIcon != null) {
                WearSettingsJumpPageWidget(spec, stringResource(R.string.restore), { customIcon = null }, icon = Icons.AutoMirrored.Rounded.Undo)
                return@SegmentedColumn
            }
            WearSettingsJumpPageWidget(
                spec,
                stringResource(field),
                {
                    try {
                        pickIcon.launch("image/*")
                    } catch (_: ActivityNotFoundException) {
                        toast.show(noPicker)
                    }
                },
                icon = Icons.Rounded.Image,
            )
        }
        if (existing != null) {
            item {
                WearActionButton(
                    spec,
                    Icons.Rounded.Delete,
                    stringResource(R.string.module_shortcut_delete),
                    delete::show,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        iconColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                )
            }
        }
        item {
            val label = stringResource(R.string.module_shortcut_copy_scheme)
            WearActionButton(
                spec,
                Icons.Rounded.ContentCopy,
                label,
                {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(label, shortcuts.uri(module.id, route.type).toString()))
                    toast.show(copied)
                },
                colors = ButtonDefaults.filledTonalButtonColors(),
            )
        }
    }
}
