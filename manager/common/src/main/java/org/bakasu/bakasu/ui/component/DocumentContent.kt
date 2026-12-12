package org.bakasu.bakasu.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.bakasu.bakasu.domain.model.DocumentFormat
import org.bakasu.bakasu.domain.model.ModuleReadme
import org.bakasu.bakasu.ui.component.markdown.LocalDocumentPolicy
import org.bakasu.bakasu.ui.component.markdown.NativeDocumentContent
import org.bakasu.bakasu.ui.component.markdown.rememberNativeDocument

/** Native document body without its own vertical scroller; the containing page/dialog owns it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DocumentContent(
    document: ModuleReadme,
    backgroundColor: Color = Color.Transparent,
    loading: MutableState<Boolean> = remember { mutableStateOf(true) },
    callerProvideLoadingIndicator: Boolean = false,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalDocumentPolicy provides document.policy) {
        val parsed = rememberNativeDocument(document.content, document.format == DocumentFormat.MARKDOWN)
        SideEffect { loading.value = parsed == null }
        if (parsed != null) {
            NativeDocumentContent(parsed, document.baseUrl, modifier.fillMaxWidth().background(backgroundColor).padding(12.dp))
        }
        if (parsed == null && !callerProvideLoadingIndicator) LoadingIndicator()
    }
}
