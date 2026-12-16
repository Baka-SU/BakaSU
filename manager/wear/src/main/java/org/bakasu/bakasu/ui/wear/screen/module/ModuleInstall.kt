package org.bakasu.bakasu.ui.wear.screen.module

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.model.ExpectedFile
import org.bakasu.bakasu.domain.model.InstalledModule
import org.bakasu.bakasu.domain.model.ModuleReleaseAsset
import org.bakasu.bakasu.domain.model.ModuleUpdateMetadata
import org.bakasu.bakasu.domain.model.ModuleUpdateVerification
import org.bakasu.bakasu.domain.usecase.IsModuleUriAccessibleUseCase
import org.bakasu.bakasu.domain.usecase.TakeModuleUriPermissionUseCase
import org.bakasu.bakasu.ui.component.ZipFileDetector
import org.bakasu.bakasu.ui.component.ZipFileInfo
import org.bakasu.bakasu.ui.wear.Navigator
import org.bakasu.bakasu.ui.wear.Route
import org.bakasu.bakasu.ui.wear.component.DialogIcon
import org.bakasu.bakasu.ui.wear.component.DialogVerticalArrangement
import org.bakasu.bakasu.ui.wear.component.dialogContentPadding
import org.bakasu.bakasu.ui.wear.component.emphasizedBodyStyle
import org.bakasu.bakasu.ui.wear.component.rememberDocumentLauncher
import org.bakasu.bakasu.wear.R as AppR
import org.koin.compose.koinInject

@Stable
class ModuleInstaller(
    private val navigator: Navigator,
    private val confirming: MutableState<String?>,
    private val pick: () -> Unit,
) {
    private var pendingUpdate: Pair<InstalledModule, ModuleUpdateVerification>? = null
    val pendingConfirmation: String? get() = confirming.value

    fun pickFile() = pick()

    fun confirm(uri: String) {
        confirming.value = uri
    }

    fun dismissConfirmation() {
        confirming.value = null
    }

    fun install(uri: String) = navigator.open(Route.ModuleInstall(uri))

    fun download(module: CatalogModule, asset: ModuleReleaseAsset) {
        if (module.isScript) return
        navigator.open(
            Route.OnlineModuleDownload(
                module.moduleName,
                asset.name,
                asset.downloadUrl,
                asset.expected?.size ?: 0L,
                asset.expected?.sha256.orEmpty(),
                verificationRequired = asset.verificationRequired,
                moduleId = module.moduleId,
                iconUrl = module.iconUrl?.takeIf { it.isNotBlank() } ?: module.registryMetadata?.iconUrl,
                iconOrigin = module.repositoryUrl.takeIf { module.registryMetadata != null },
            ),
        )
    }

    fun update(module: InstalledModule, update: ModuleUpdateMetadata, verification: ModuleUpdateVerification, source: CatalogModule? = null) {
        pendingUpdate = module to verification
        val registry = verification as? ModuleUpdateVerification.Registry
        navigator.open(
            Route.OnlineModuleDownload(
                module.name,
                "${module.name}-${update.version}.zip",
                registry?.zipUrl ?: update.zipUrl,
                size = registry?.expected?.size ?: 0L,
                sha256 = registry?.expected?.sha256.orEmpty(),
                update = true,
                verificationRequired = registry != null,
                moduleId = module.id,
                iconUrl = source?.iconUrl?.takeIf { it.isNotBlank() } ?: source?.registryMetadata?.iconUrl,
                iconOrigin = source?.repositoryUrl?.takeIf { source.registryMetadata != null },
            ),
        )
    }

    fun downloaded(
        route: Route.OnlineModuleDownload,
        uri: String,
        canInstallUpdate: (InstalledModule, ModuleUpdateVerification) -> Boolean,
        onRejected: () -> Unit,
    ) {
        if (navigator.top != route) return
        navigator.back()
        if (!route.update) return confirm(uri)
        val update = pendingUpdate
        pendingUpdate = null
        if (update == null || update.first.id != route.moduleId || !canInstallUpdate(update.first, update.second)) {
            return onRejected()
        }
        if (navigator.top is Route.ModuleUpdate) navigator.back()
        install(uri)
    }
}

fun Route.OnlineModuleDownload.asset() = ModuleReleaseAsset(
    fileName,
    url,
    size,
    0,
    expected = sha256.ifBlank { null }?.let { ExpectedFile(size, it) },
    verificationRequired = verificationRequired,
)

@Composable
fun rememberModuleInstaller(navigator: Navigator, onPickFailed: () -> Unit): ModuleInstaller {
    val confirming = rememberSaveable { mutableStateOf<String?>(null) }
    val takePermission = koinInject<TakeModuleUriPermissionUseCase>()
    val launcher = rememberDocumentLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            takePermission(uri.toString())
            confirming.value = uri.toString()
        }
    }
    val pickFailed by rememberUpdatedState(onPickFailed)
    return remember(navigator, confirming, launcher) {
        ModuleInstaller(
            navigator,
            confirming,
            { runCatching { launcher(arrayOf("application/zip", "application/octet-stream")) }.onFailure { pickFailed() } },
        )
    }
}

@Composable
fun ModuleInstallConfirmDialog(installer: ModuleInstaller, onInaccessible: () -> Unit) {
    val uri = installer.pendingConfirmation ?: return
    val context = LocalContext.current
    val zipDetector = koinInject<ZipFileDetector>()
    val accessible = koinInject<IsModuleUriAccessibleUseCase>()
    var info by remember(uri) { mutableStateOf<ZipFileInfo?>(null) }
    LaunchedEffect(uri) {
        info = withContext(Dispatchers.IO) {
            if (!accessible(uri)) return@withContext null
            zipDetector.parseModuleInfo(context, uri.toUri())
        }
        if (info == null) {
            installer.dismissConfirmation()
            onInaccessible()
        }
    }
    val module = info
    val fileName = uri.toUri().lastPathSegment?.substringAfterLast('/').orEmpty()
    val version = listOfNotNull(
        module?.version?.ifBlank { null },
        module?.versionCode?.ifBlank { null }?.let { "($it)" },
    ).joinToString(" ")
    AlertDialog(
        verticalArrangement = DialogVerticalArrangement,
        contentPadding = dialogContentPadding(),
        visible = module != null,
        onDismissRequest = installer::dismissConfirmation,
        icon = { DialogIcon(Icons.Rounded.Extension) },
        title = { Text(stringResource(R.string.confirm_installation)) },
        text = {
            Text(
                module?.name?.ifBlank { null } ?: fileName.ifBlank { stringResource(R.string.unknown_module) },
                style = emphasizedBodyStyle(),
            )
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    // Closing first keeps a second tap from starting a second installation.
                    if (installer.pendingConfirmation != uri) return@ConfirmButton
                    installer.dismissConfirmation()
                    installer.install(uri)
                },
            )
        },
        dismissButton = { AlertDialogDefaults.DismissButton(onClick = installer::dismissConfirmation) },
    ) {
        if (version.isNotBlank()) item { DialogField(stringResource(R.string.module_version), version) }
        module?.author?.ifBlank { null }?.let { author -> item { DialogField(stringResource(R.string.module_author), author) } }
        if (fileName.isNotBlank()) item { DialogField(stringResource(AppR.string.wear_file_name), fileName) }
        module?.description?.ifBlank { null }?.let { description ->
            item {
                DialogField(
                    stringResource(AppR.string.wear_module_description),
                    description,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun DialogField(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(value, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}
