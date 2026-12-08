// Adapted from tiann/KernelSU@a8beee035fe89e5a32c825fb33c75a578e68a980.
// Author: YuKongA. GNU GPL v3; see the repository LICENSE.

package org.bakasu.bakasu.ui.component.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URI
import java.util.IdentityHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.DocumentFormat
import org.bakasu.bakasu.domain.model.DocumentNavigation
import org.bakasu.bakasu.domain.model.ModuleReadme
import org.bakasu.bakasu.domain.model.navigation
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node

internal val LocalDocumentWidth = compositionLocalOf { Dp.Unspecified }

@Composable
fun NativeDocumentContent(
    content: String,
    baseUrl: String?,
    modifier: Modifier = Modifier,
    isMarkdown: Boolean = false,
    pendingContent: @Composable () -> Unit,
) {
    val document = rememberNativeDocument(content, isMarkdown, lazy = false)
    if (document == null) {
        Box(modifier) { pendingContent() }
        return
    }
    NativeDocumentContent(document, baseUrl, modifier)
}

@Composable
fun NativeDocumentContent(
    document: ModuleReadme,
    loading: MutableState<Boolean>,
    modifier: Modifier = Modifier,
    pendingContent: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalDocumentPolicy provides document.policy) {
        val parsed = rememberNativeDocument(document.content, document.format == DocumentFormat.MARKDOWN)
        SideEffect { loading.value = parsed == null }
        if (parsed == null) {
            pendingContent()
            return@CompositionLocalProvider
        }
        NativeDocumentContent(parsed, document.baseUrl, modifier)
    }
}

@Composable
internal fun NativeDocumentContent(document: NativeDocument, baseUrl: String?, modifier: Modifier = Modifier) {
    val renderer = rememberDocumentRenderer(document, baseUrl)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalDocumentWidth provides maxWidth) {
            SelectionContainer {
                DocumentBlocks(document.blocks, renderer, renderer.palette.body, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun rememberNativeDocument(content: String?, isMarkdown: Boolean = false, lazy: Boolean = false, policy: org.bakasu.bakasu.domain.model.DocumentPolicy = LocalDocumentPolicy.current): NativeDocument? {
    val escapeHtml = policy.escapeEmbeddedHtml
    var document by remember(content, isMarkdown, lazy, escapeHtml) { mutableStateOf<NativeDocument?>(null) }
    LaunchedEffect(content, isMarkdown, lazy, escapeHtml) {
        if (content != null) document = withContext(Dispatchers.Default) { NativeDocument.parse(content, isMarkdown, lazy, escapeHtml) }
    }
    return document
}

internal class DocumentRequest(val destination: DocumentDestination, val complete: () -> Unit)

internal class DocumentRenderer(
    val baseUrl: String?,
    val palette: DocumentPalette,
    val codeSyntax: DocumentCodeSyntax,
    val imageSelections: DocumentImageSelections,
    val follow: (String) -> Unit,
    private val requested: () -> DocumentRequest?,
) {
    @Composable
    fun requestFor(element: Element): DocumentRequest? = matching(element) { it.element === element }

    @Composable
    fun requestFor(elements: Set<Element>): DocumentRequest? = if (elements.isEmpty()) null else matching(elements) { it.element in elements }

    @Composable
    fun disclosureRequest(element: Element): DocumentRequest? = matching(element) { element in it.disclosures }

    @Composable
    fun itemStartRequest(index: Int): DocumentRequest? = matching(index) { it.anchorAtItemStart && it.blockIndex == index }

    @Composable
    fun tableRequest(table: Element): DocumentRequest? = matching(table) { destination ->
        val target = destination.element
        when (target.normalName()) {
            "thead", "tbody", "tfoot", "colgroup" -> target.parent() === table
            "tr", "col" -> target.parent() === table || target.parent()?.parent() === table
            else -> false
        }
    }

    @Composable
    private fun matching(key: Any, matches: (DocumentDestination) -> Boolean): DocumentRequest? = remember(this, key) { derivedStateOf(structuralEqualityPolicy()) { requested()?.takeIf { matches(it.destination) } } }.value
}

data class DocumentPalette(
    val body: TextStyle,
    val muted: Color,
    val link: Color,
    val border: Color,
    val inset: Color,
    val alternate: Color,
    val dark: Boolean,
    val textScale: Float = 1f,
)

@Composable
internal fun rememberDocumentRenderer(
    document: NativeDocument?,
    baseUrl: String?,
    reveal: suspend (DocumentDestination) -> Unit = {},
): DocumentRenderer {
    val uriHandler = LocalUriHandler.current
    val scale = LocalDocumentTextScale.current
    val basePalette = LocalDocumentPalette.current
    val palette = basePalette.copy(
        body = basePalette.body.copy(fontSize = basePalette.body.fontSize * scale, lineHeight = basePalette.body.lineHeight * scale),
        textScale = scale,
    )
    val scope = rememberCoroutineScope()
    val latestReveal by rememberUpdatedState(reveal)
    val codeSyntax = remember(document) { DocumentCodeSyntax() }
    val imageSelections = remember(document) { DocumentImageSelections() }
    return remember(document, baseUrl, palette, uriHandler) {
        var request by mutableStateOf<DocumentRequest?>(null)
        var navigation: Job? = null
        DocumentRenderer(
            baseUrl,
            palette,
            codeSyntax,
            imageSelections,
            follow = follow@{ target ->
                val uri = target.toDocumentUri(baseUrl) ?: return@follow
                val fragment = uri.fragment
                if (fragment != null && (target.startsWith('#') || ModuleReadme("", baseUrl.orEmpty()).navigation(uri.toString(), true, true) == DocumentNavigation.ANCHOR)) {
                    val anchors = document?.anchors ?: return@follow
                    val lower = fragment.lowercase()
                    // Only indexed id/name anchors navigate; missing headings do not invent slugs or open externally.
                    val destination = anchors[fragment] ?: anchors[lower]
                        ?: anchors["user-content-$fragment"] ?: anchors["user-content-$lower"] ?: return@follow
                    navigation?.cancel()
                    navigation = scope.launch {
                        latestReveal(destination)
                        request = DocumentRequest(destination) { request = null }
                    }
                } else {
                    val url = uri.toString()
                    if (ModuleReadme("", baseUrl.orEmpty()).navigation(url, true, true) == DocumentNavigation.EXTERNAL) {
                        try {
                            uriHandler.openUri(url)
                        } catch (_: IllegalArgumentException) {
                            // No app handles this link.
                        }
                    }
                }
            },
            requested = { request },
        )
    }
}

private fun String.toDocumentUri(baseUrl: String?): URI? = runCatching {
    val target = URI(trim().replace(" ", "%20"))
    if (baseUrl == null) target else URI(baseUrl).resolve(target)
}.getOrNull()

val LocalDocumentTextScale = compositionLocalOf { 1f }
val LocalDocumentPalette = compositionLocalOf<DocumentPalette> { error("Document palette is required") }
internal val LocalDocumentPolicy = compositionLocalOf<org.bakasu.bakasu.domain.model.DocumentPolicy> {
    org.bakasu.bakasu.domain.model.DocumentPolicy.PublicHttps()
}

@Composable
private fun DocumentBlocks(
    blocks: List<List<Node>>,
    renderer: DocumentRenderer,
    style: TextStyle,
    modifier: Modifier = Modifier,
    spacing: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
) {
    Column(modifier, verticalArrangement = spacing) {
        for (block in blocks) DocumentBlock(block, renderer, style)
    }
}

@Composable
private fun DocumentChildren(
    element: Element,
    renderer: DocumentRenderer,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(element) { documentBlocks(element.childNodes()) }
    DocumentBlocks(blocks, renderer, style, modifier)
}

@Composable
private fun DocumentBlock(
    nodes: List<Node>,
    renderer: DocumentRenderer,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val floated = floatImage(nodes)
    if (floated != null && nodes.size > 1) {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val image = rememberDocumentImage(floated, renderer.baseUrl, renderer.imageSelections, maxWidth * 0.55f, LocalDocumentWidth.current)
            val imageFirst = (floated.attr("align") == "left") == (LocalLayoutDirection.current == LayoutDirection.Ltr)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (imageFirst) image.Content(modifier = documentAnchor(floated, renderer))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (index in 1 until nodes.size) DocumentBlock(listOf(nodes[index]), renderer, style)
                }
                if (!imageFirst) image.Content(modifier = documentAnchor(floated, renderer))
            }
        }
        return
    }
    val element = nodes.singleOrNull() as? Element
    if (element == null || !element.isDocumentBlock()) {
        DocumentText(nodes, renderer, style, modifier)
        return
    }
    val formatted = element.documentStyle(style)
    val blockModifier = modifier.then(documentAnchor(element, renderer))
    when (element.normalName()) {
        "p", "summary" -> DocumentText(element.childNodes(), renderer, formatted, blockModifier)

        "h1", "h2", "h3", "h4", "h5", "h6" -> {
            val level = element.normalName()[1].digitToInt()
            val size = headingSizes[level - 1] * renderer.palette.textScale
            Column(blockModifier.semantics { heading() }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DocumentText(
                    element.childNodes(),
                    renderer,
                    formatted.copy(fontSize = size.sp, lineHeight = (size * 1.25f).sp, fontWeight = FontWeight.SemiBold),
                )
                if (level <= 2) DocumentRule(renderer)
            }
        }

        "hr" -> DocumentRule(renderer, blockModifier)

        "pre" -> {
            val scroll = rememberScrollState()
            val overflows by remember(scroll) { derivedStateOf { scroll.viewportSize > 0 && scroll.maxValue > 0 } }
            DocumentText(
                element.childNodes(),
                renderer,
                formatted.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp * renderer.palette.textScale, lineHeight = 20.sp * renderer.palette.textScale),
                blockModifier
                    .fillMaxWidth()
                    .background(renderer.palette.inset, RoundedCornerShape(10.dp))
                    .horizontalScroll(scroll, enabled = overflows)
                    .padding(16.dp),
                preserveWhitespace = true,
                codeHighlights = renderer.codeSyntax.rememberHighlights(element),
            )
        }

        "ol", "ul" -> DocumentList(element, renderer, formatted, blockModifier)

        "dt" -> DocumentChildren(element, renderer, formatted.copy(fontWeight = FontWeight.SemiBold), blockModifier)

        "dd" -> DocumentChildren(element, renderer, formatted, blockModifier.padding(start = 18.dp))

        "dl" -> DocumentBlocks(
            remember(element) { documentBlocks(element.childNodes()) },
            renderer,
            formatted,
            blockModifier,
            spacing = Arrangement.spacedBy(6.dp),
        )

        "blockquote" -> DocumentQuote(element, renderer, formatted.copy(color = renderer.palette.muted), null, blockModifier)

        "details" -> DocumentDetails(element, renderer, formatted, blockModifier)

        "table" -> TableDirection(formatted) {
            DocumentTable(
                element,
                renderer.palette.border,
                renderer.palette.alternate,
                renderer.palette.inset,
                blockModifier,
                request = renderer.tableRequest(element),
            ) { cell, alignment, header ->
                DocumentCell(cell, alignment, header, renderer, formatted)
            }
        }

        "figcaption" -> DocumentChildren(element, renderer, formatted.copy(color = renderer.palette.muted, fontStyle = FontStyle.Italic), blockModifier)

        "div" -> {
            val accent = if (element.hasClass("markdown-alert")) alertColor(element, renderer.palette) else null
            if (accent == null) {
                DocumentChildren(element, renderer, formatted, blockModifier)
            } else {
                DocumentQuote(element, renderer, formatted, accent, blockModifier)
            }
        }

        else -> DocumentChildren(element, renderer, formatted, blockModifier)
    }
}

private val headingSizes = intArrayOf(29, 24, 20, 18, 16, 15)

private fun alertColor(element: Element, colors: DocumentPalette): Color {
    val dark = colors.dark
    return when {
        element.hasClass("markdown-alert-note") -> if (dark) Color(0xff79c0ff) else Color(0xff0969da)
        element.hasClass("markdown-alert-tip") -> if (dark) Color(0xff56d364) else Color(0xff1a7f37)
        element.hasClass("markdown-alert-important") -> if (dark) Color(0xffd2a8ff) else Color(0xff8250df)
        element.hasClass("markdown-alert-warning") -> if (dark) Color(0xffe3b341) else Color(0xff9a6700)
        element.hasClass("markdown-alert-caution") -> if (dark) Color(0xffff7b72) else Color(0xffcf222e)
        else -> colors.link
    }
}

@Composable
private fun DocumentQuote(element: Element, renderer: DocumentRenderer, style: TextStyle, accent: Color?, modifier: Modifier = Modifier) {
    val blocks = remember(element) { documentBlocks(element.childNodes()) }
    Column(
        modifier.fillMaxWidth().drawLeadingBorder(accent ?: renderer.palette.border).padding(start = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (block in blocks) {
            val child = block.singleOrNull() as? Element
            val titleStyle = if (accent != null && child?.hasClass("markdown-alert-title") == true) {
                style.copy(color = accent, fontWeight = FontWeight.SemiBold)
            } else {
                style
            }
            DocumentBlock(block, renderer, titleStyle)
        }
    }
}

@Composable
private fun DocumentRule(renderer: DocumentRenderer, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(renderer.palette.border))
}

@Composable
private fun DocumentDetails(element: Element, renderer: DocumentRenderer, style: TextStyle, modifier: Modifier = Modifier) {
    val summary = remember(element) { element.children().firstOrNull { it.normalName() == "summary" } }
    val blocks = remember(element, summary) { documentBlocks(element.childNodes().filterNot { it === summary }) }
    var expanded by rememberSaveable(element.id(), summary?.text(), element.hasAttr("open")) { mutableStateOf(element.hasAttr("open")) }
    val request = renderer.disclosureRequest(element)
    LaunchedEffect(request) { if (request != null) expanded = true }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics {
                    if (expanded) {
                        collapse {
                            expanded = false
                            true
                        }
                    } else {
                        expand {
                            expanded = true
                            true
                        }
                    }
                }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(if (expanded) "\u25BE" else "\u25B8", style = style.copy(color = renderer.palette.muted))
            if (summary == null) {
                BasicText(stringResource(R.string.info), style = style)
            } else {
                DocumentText(summary.childNodes(), renderer, summary.documentStyle(style), Modifier.weight(1f).then(documentAnchor(summary, renderer)))
            }
        }
        if (expanded) DocumentBlocks(blocks, renderer, style, Modifier.padding(start = 16.dp))
    }
}

@Composable
internal fun LazyDocumentBlock(item: DocumentLazyItem.Block, index: Int, viewportWidth: Dp, renderer: DocumentRenderer, style: TextStyle, modifier: Modifier = Modifier) {
    val table = item.tablePlan
    if (table == null) {
        DocumentBlock(item.nodes, renderer, style, modifier)
    } else {
        val element = item.nodes.single() as Element
        val formatted = element.documentStyle(style)
        val tableModifier = if (index == 0) modifier.then(documentAnchor(element, renderer)) else modifier
        val density = LocalDensity.current
        val tableWidth = viewportWidth
        TableDirection(formatted) {
            table.Item(
                index,
                tableWidth,
                renderer.palette.border,
                renderer.palette.alternate,
                renderer.palette.inset,
                tableModifier,
                renderer.tableRequest(element),
            ) { cell, alignment, header ->
                DocumentCell(cell, alignment, header, renderer, formatted)
            }
        }
    }
}

@Composable
private fun TableDirection(style: TextStyle, content: @Composable () -> Unit) {
    val direction = when (style.textDirection) {
        TextDirection.Rtl -> LayoutDirection.Rtl
        TextDirection.Ltr -> LayoutDirection.Ltr
        else -> LocalLayoutDirection.current
    }
    CompositionLocalProvider(LocalLayoutDirection provides direction, content = content)
}

@Composable
private fun DocumentCell(cell: Element, alignment: TextAlign, header: Boolean, renderer: DocumentRenderer, style: TextStyle) {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextDirection.Rtl else TextDirection.Ltr
    val cellStyle = style.copy(textAlign = alignment, textDirection = direction, fontWeight = if (header) FontWeight.SemiBold else style.fontWeight)
    DocumentChildren(cell, renderer, cell.documentStyle(cellStyle), documentAnchor(cell, renderer))
}

@Composable
private fun DocumentList(element: Element, renderer: DocumentRenderer, style: TextStyle, modifier: Modifier = Modifier) {
    val entries = remember(element) { documentListEntries(element) }
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    val width = remember(entries, measure, density, style) {
        with(density) { (entries.maxOfOrNull { measure.measure(it.marker, style = style).size.width } ?: 0).toDp() }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (entry in entries) DocumentListRow(entry, width, renderer, style)
    }
}

@Composable
internal fun DocumentListRow(
    entry: DocumentListEntry,
    width: Dp,
    renderer: DocumentRenderer,
    style: TextStyle,
    modifier: Modifier = Modifier,
    markerStyle: TextStyle = style,
) {
    val (item, marker) = entry
    Row(
        modifier.fillMaxWidth().then(documentAnchor(item, renderer)),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (marker.isNotEmpty()) {
            BasicText(marker, Modifier.width(width), markerStyle.copy(textAlign = TextAlign.End, color = renderer.palette.muted), softWrap = false)
        }
        DocumentChildren(item, renderer, item.documentStyle(style), Modifier.weight(1f))
    }
}

internal fun Element.documentStyle(style: TextStyle): TextStyle {
    val align = when (attr("align")) {
        "left" -> TextAlign.Left
        "center" -> TextAlign.Center
        "right" -> TextAlign.Right
        "justify" -> TextAlign.Justify
        else -> if (normalName() == "center") TextAlign.Center else style.textAlign
    }
    val direction = when (attr("dir")) {
        "ltr" -> TextDirection.Ltr
        "rtl" -> TextDirection.Rtl
        "auto" -> TextDirection.Content
        else -> style.textDirection
    }
    val locales = attr("lang").takeIf(String::isNotEmpty)?.let(::LocaleList) ?: style.localeList
    return style.copy(textAlign = align, textDirection = direction, localeList = locales)
}

@Composable
internal fun documentAnchor(element: Element, renderer: DocumentRenderer): Modifier {
    if (!element.hasAttr("id")) return Modifier
    return documentAnchor(renderer.requestFor(element))
}

@Composable
internal fun documentAnchor(request: DocumentRequest?, bounds: Rect? = null, waitForBounds: Boolean = false): Modifier {
    if (request == null) return Modifier
    val requester = remember { BringIntoViewRequester() }
    var placed by remember(request) { mutableStateOf(false) }
    LaunchedEffect(request, placed, bounds) {
        if (placed && (!waitForBounds || bounds != null)) {
            requester.bringIntoView(bounds)
            request.complete()
        }
    }
    return Modifier.bringIntoViewRequester(requester).onGloballyPositioned { placed = true }
}
