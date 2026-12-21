package org.bakasu.bakasu.domain.model

import android.content.res.Resources
import androidx.annotation.StringRes

// Keep failures independent of the current locale until a screen displays them.
data class ActionsMessage(@param:StringRes val id: Int, val args: List<Any> = emptyList()) {
    fun resolve(resources: Resources): String {
        if (args.isEmpty()) return resources.getString(id)
        val values = args.map { if (it is ActionsMessage) it.resolve(resources) else it }
        return resources.getString(id, *values.toTypedArray())
    }
}

internal open class ActionsFailure(val reason: ActionsMessage, cause: Throwable? = null) : IllegalStateException(null, cause) {
    constructor(@StringRes id: Int, vararg args: Any, cause: Throwable? = null) : this(ActionsMessage(id, args.toList()), cause)
}

internal fun requireActions(condition: Boolean, @StringRes message: Int) {
    if (!condition) throw ActionsFailure(message)
}

fun Throwable.actionsMessage(@StringRes fallback: Int): ActionsMessage = (this as? ActionsFailure)?.reason ?: ActionsMessage(fallback)
