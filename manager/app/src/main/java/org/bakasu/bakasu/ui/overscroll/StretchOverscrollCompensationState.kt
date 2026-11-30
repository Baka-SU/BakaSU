package org.bakasu.bakasu.ui.overscroll

import android.view.View
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.LayoutCoordinates
import java.util.WeakHashMap

internal class StretchOverscrollCompensationScope(
    private val parent: StretchOverscrollCompensationScope? = null,
) {
    // Dialogs and popups inherit composition locals from a page but render in their own Compose view.
    private val states = WeakHashMap<View, StretchOverscrollCompensationState>()

    fun stateFor(view: View): StretchOverscrollCompensationState = states.getOrPut(view) {
        StretchOverscrollCompensationState(parent?.stateFor(view))
    }
}

/**
 * Stretch information published by the vendored platform overscroll effect.
 *
 * Compose can retain child graphics layers and record them separately from the parent overscroll
 * RenderNode. The values therefore remain published for the lifetime of the active stretch instead
 * of only while the parent records drawContent().
 */
@Stable
internal class StretchOverscrollCompensationState(
    private val parent: StretchOverscrollCompensationState?,
) {
    private val horizontalAxes = linkedMapOf<Any, StretchOverscrollAxis>()
    private val verticalAxes = linkedMapOf<Any, StretchOverscrollAxis>()
    private val versionState = mutableIntStateOf(0)

    // publishCompensation() runs on every draw pass even with no stretch, so the version must
    // advance only when the published axes actually change, otherwise the draw subscribers
    // would invalidate themselves and loop forever at rest.
    private var lastHorizontal: StretchOverscrollAxis? = null
    private var lastVertical: StretchOverscrollAxis? = null

    val version: Int
        get() = versionState.intValue + (parent?.version ?: 0)

    val horizontal: StretchOverscrollAxis?
        get() = horizontalAxes.values.lastOrNull() ?: parent?.horizontal

    val vertical: StretchOverscrollAxis?
        get() = verticalAxes.values.lastOrNull() ?: parent?.vertical

    internal fun update(
        owner: Any,
        horizontal: StretchOverscrollAxis?,
        vertical: StretchOverscrollAxis?,
    ) {
        horizontalAxes.update(owner, horizontal)
        verticalAxes.update(owner, vertical)
        bumpIfChanged()
    }

    internal fun clear(owner: Any) {
        horizontalAxes.remove(owner)
        verticalAxes.remove(owner)
        bumpIfChanged()
    }

    private fun bumpIfChanged() {
        val h = horizontalAxes.values.lastOrNull()
        val v = verticalAxes.values.lastOrNull()
        if (h != lastHorizontal || v != lastVertical) {
            lastHorizontal = h
            lastVertical = v
            versionState.intValue++
        }
    }
}

private fun LinkedHashMap<Any, StretchOverscrollAxis>.update(
    owner: Any,
    axis: StretchOverscrollAxis?,
) {
    if (this[owner] == axis) return
    remove(owner)
    if (axis != null) put(owner, axis)
}

internal data class StretchOverscrollAxis(
    val amount: Float,
    val coordinates: LayoutCoordinates,
)
