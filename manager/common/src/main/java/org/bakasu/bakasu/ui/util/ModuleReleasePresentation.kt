package org.bakasu.bakasu.ui.util

import androidx.core.text.HtmlCompat
import org.bakasu.bakasu.domain.model.CatalogModule
import org.bakasu.bakasu.domain.model.ExpectedFile
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.domain.model.ModuleRelease
import org.bakasu.bakasu.domain.model.ModuleReleaseAsset
import org.bakasu.bakasu.domain.model.ModuleReleaseDetails

enum class ModuleAssetDownloadType { MODULE, SCRIPT }

data class ModuleAssetPresentation(
    val asset: ModuleReleaseAsset,
    val name: String,
    val size: Long?,
    val downloadType: ModuleAssetDownloadType,
    val visible: Boolean,
    val downloadable: Boolean,
    val expected: ExpectedFile?,
    val verificationRequired: Boolean,
)

data class ModuleReleasePresentation(
    val name: String,
    val tagName: String,
    val versionCode: Int?,
    val publishedAt: String,
    val immutable: Boolean,
    val descriptionHTML: String,
    val assets: List<ModuleAssetPresentation>,
    val loadDetails: Boolean,
) {
    // Wear keeps its compact plain-text notes; rich document rendering remains separate.
    fun plainTextDescription(): String = HtmlCompat.fromHtml(descriptionHTML, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
}

/** Presentation eligibility only; request state and repository freshness stay with the ViewModel. */
fun CatalogModule.releasePresentation(
    release: ModuleRelease,
    device: ManagerDevice,
    details: ModuleReleaseDetails? = null,
): ModuleReleasePresentation = ModuleReleasePresentation(
    name = when (device) {
        ManagerDevice.WEAR -> release.name.ifBlank { release.tagName }
        ManagerDevice.MOBILE -> details?.title ?: release.name
    },
    tagName = release.tagName,
    versionCode = release.versionCode,
    publishedAt = when (device) {
        ManagerDevice.WEAR -> release.publishedAt
        ManagerDevice.MOBILE -> release.publishedAt.ifBlank { details?.publishedAt.orEmpty() }
    },
    immutable = release.immutable,
    descriptionHTML = release.descriptionHTML,
    assets = release.assets.map { assetPresentation(it, device) },
    // Wear reads embedded releases only, even when richer details could be fetched.
    loadDetails = device == ManagerDevice.MOBILE && registryMetadata == null,
)

fun CatalogModule.assetPresentation(asset: ModuleReleaseAsset, device: ManagerDevice): ModuleAssetPresentation = ModuleAssetPresentation(
    asset = asset,
    name = asset.name,
    size = asset.size,
    downloadType = if (isScript) ModuleAssetDownloadType.SCRIPT else ModuleAssetDownloadType.MODULE,
    // Script assets remain visible on Wear, but cannot be downloaded or run there.
    visible = true,
    downloadable = device != ManagerDevice.WEAR || !isScript,
    expected = asset.expected,
    verificationRequired = asset.verificationRequired,
)
