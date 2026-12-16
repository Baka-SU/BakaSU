package org.bakasu.bakasu.ui.component.markdown

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.IdentityHashMap
import org.bakasu.bakasu.domain.model.DocumentFormat
import org.bakasu.bakasu.domain.model.DocumentPolicy
import org.bakasu.bakasu.domain.model.ModuleReadme
import org.jsoup.nodes.Element

class DocumentContentState internal constructor(
    private val document: NativeDocument,
    private val renderer: DocumentRenderer,
    private val offsets: IntArray,
    private val policy: DocumentPolicy,
) {
    val itemCount: Int get() = offsets.last()
    private val markerWidths = IdentityHashMap<Element, Pair<TextStyle, Dp>>()

    fun cardShape(index: Int, radius: Dp): RoundedCornerShape {
        val top = if (index == 0) radius else 0.dp
        val bottom = if (index == itemCount - 1) radius else 0.dp
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }

    @Composable
    fun Item(index: Int, modifier: Modifier = Modifier, horizontalPadding: Dp = 16.dp) {
        val search = offsets.binarySearch(index)
        val entryIndex = if (search >= 0) search else -search - 2
        val item = document.lazyItems[entryIndex]
        val localIndex = index - offsets[entryIndex]
        val style = item.containers.fold(renderer.palette.body) { style, element -> element.documentStyle(style) }
        val bottom = when {
            index == offsets.last() - 1 -> 16.dp
            item is DocumentLazyItem.ListRow && item.rowIndex < item.entries.lastIndex -> 4.dp
            index + 1 == offsets[entryIndex + 1] -> 12.dp
            else -> 0.dp
        }
        val padding = modifier.fillMaxWidth().padding(horizontal = horizontalPadding)
            .padding(top = if (index == 0) 16.dp else 0.dp, bottom = bottom)
        val itemModifier = if (localIndex == 0) padding.documentAnchor(renderer.itemStartRequest(entryIndex)) else padding
        val measure = rememberTextMeasurer()
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDocumentPolicy provides policy) {
            BoxWithConstraints(itemModifier) {
                CompositionLocalProvider(LocalDocumentWidth provides maxWidth) {
                    when (item) {
                        is DocumentLazyItem.Block -> LazyDocumentBlock(item, localIndex, maxWidth, renderer, style, Modifier)

                        is DocumentLazyItem.ListRow -> {
                            val listStyle = item.list.documentStyle(style)
                            val markerStyle = listStyle.copy(fontFeatureSettings = "'kern' 0")
                            val width = markerWidths[item.list]?.takeIf { it.first == listStyle }?.second ?: with(density) {
                                val glyphWidths = mutableMapOf<Char, Int>()
                                item.markerColumns.sumOf { column ->
                                    column.maxOf { char ->
                                        glyphWidths.getOrPut(char) { measure.measure(char.toString(), style = markerStyle).size.width }
                                    }
                                }.toDp()
                            }.also { markerWidths[item.list] = listStyle to it }
                            DocumentListRow(item.entries[item.rowIndex], width, renderer, listStyle, Modifier, markerStyle)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun rememberDocumentContentState(document: ModuleReadme?, reveal: suspend (Int) -> Unit = {}): DocumentContentState? {
    val policy = document?.policy ?: DocumentPolicy.PublicHttps()
    val parsed = rememberNativeDocument(document?.content, document?.format == DocumentFormat.MARKDOWN, lazy = true, policy = policy)
    val offsets = remember(parsed) {
        val items = parsed?.lazyItems.orEmpty()
        IntArray(items.size + 1).also { offsets ->
            items.forEachIndexed { index, item ->
                offsets[index + 1] = offsets[index] + ((item as? DocumentLazyItem.Block)?.tablePlan?.itemCount ?: 1)
            }
        }
    }
    val renderer = rememberDocumentRenderer(parsed, document?.baseUrl) { destination ->
        val entry = parsed?.lazyItems?.get(destination.blockIndex) as? DocumentLazyItem.Block
        reveal(offsets[destination.blockIndex] + (entry?.tablePlan?.itemIndexFor(destination.element) ?: 0))
    }
    val density = LocalDensity.current
    return remember(parsed, renderer, offsets, policy, density) {
        parsed?.let { DocumentContentState(it, renderer, offsets, policy) }
    }
}
