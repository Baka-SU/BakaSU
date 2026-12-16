package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.TransformationSpec

@Composable
fun TransformingLazyColumnItemScope.ModuleInfoCard(
    spec: TransformationSpec,
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    RefreshItem(spec, Modifier.minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)) {
        Card(
            modifier = Modifier.fillMaxWidth().compactRow(compact),
            transformation = SurfaceTransformation(spec),
            contentPadding = if (compact) ButtonDefaults.ContentPadding else CardDefaults.ContentPadding,
            content = content,
        )
    }
}
