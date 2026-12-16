package org.bakasu.bakasu.ui.wear.screen.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Copyright
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.util.withJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.wear.component.ActionButton
import org.bakasu.bakasu.ui.wear.component.EmptyState
import org.bakasu.bakasu.ui.wear.component.PageHeader
import org.bakasu.bakasu.ui.wear.component.ScreenList
import org.bakasu.bakasu.wear.R as AppR

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

@Composable
private fun rememberLibraries(): Libs? {
    val context = LocalContext.current
    val libraries by produceState<Libs?>(null, context) {
        value = withContext(Dispatchers.IO) { Libs.Builder().withJson(context, AppR.raw.aboutlibraries).build() }
    }
    return libraries
}

@Composable
fun LicensePage(onBack: () -> Unit, onOpenLibrary: (Int) -> Unit) {
    val libraries = rememberLibraries()
    ScreenList(isLoading = libraries == null, onBack = onBack) { spec ->
        item { PageHeader(spec, stringResource(R.string.open_source_license)) }
        if (libraries?.libraries?.isEmpty() == true) {
            item { EmptyState(spec, Icons.Rounded.Copyright, stringResource(AppR.string.wear_libraries_empty)) }
        }
        libraries?.libraries?.forEachIndexed { index, library ->
            item(key = "library-$index") {
                ActionButton(spec, Icons.Rounded.Copyright, library.name, { onOpenLibrary(index) })
            }
        }
    }
}

@Composable
fun LicenseDetailPage(index: Int, onBack: () -> Unit, onOpenLink: (String) -> Unit) {
    val libraries = rememberLibraries()
    val library = libraries?.libraries?.getOrNull(index)
    ScreenList(isLoading = libraries == null, onBack = onBack) { spec ->
        item { PageHeader(spec, library?.name ?: stringResource(R.string.open_source_license)) }
        if (libraries != null && (library == null || library.licenses.isEmpty())) {
            item { EmptyState(spec, Icons.Rounded.Copyright, stringResource(AppR.string.wear_licenses_empty)) }
        }
        library?.licenses?.forEach { license ->
            val content = license.licenseContent
            item {
                Card(
                    onClick = { license.url?.let(onOpenLink) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
                        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(license.name, style = MaterialTheme.typography.titleSmall)
                    if (!content.isNullOrBlank()) {
                        Text(
                            content,
                            modifier = Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (content.isNullOrBlank()) {
                item { EmptyState(spec, Icons.Rounded.Copyright, stringResource(R.string.no_license_text)) }
            }
        }
    }
}
