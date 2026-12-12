package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

/** A non-interactive card; a null [containerColor] inherits the theme's surface and card opacity. */
@Composable
fun TransformingLazyColumnItemScope.WearInfoCard(
    transformationSpec: TransformationSpec,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    shape: Shape = MaterialTheme.shapes.large,
    contentPadding: PaddingValues = PaddingValues(10.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    transformed: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val transformation = if (transformed) SurfaceTransformation(transformationSpec) else null
    val color = containerColor ?: MaterialTheme.colorScheme.surfaceContainer
    val background = remember(color) { ColorPainter(color) }
    val painter = remember(transformation, shape, background) {
        transformation?.createContainerPainter(background, shape, null) ?: background
    }
    Column(
        modifier = Modifier
            .graphicsLayer { transformation?.let { with(it) { applyContainerTransformation() } } }
            .then(if (transformed) modifier.transformedHeight(this, transformationSpec) else modifier)
            .fillMaxWidth()
            .then(if (!transformed) Modifier.clip(shape) else Modifier)
            .drawBehind {
                with(painter) { draw(size) }
            }
            .graphicsLayer {
                this.shape = shape
                clip = true
                transformation?.let { with(it) { applyContentTransformation() } }
            }
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}
