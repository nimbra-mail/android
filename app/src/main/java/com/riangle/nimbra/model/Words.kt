package com.riangle.nimbra.model

import android.content.res.Resources
import androidx.annotation.StringRes

/**
 * Words the model hands a screen to show: a string resource (with its arguments), or text
 * as it came (the engine's words, which are made to be shown). The screen resolves them, so
 * the model never needs a context and every string the app writes stays a resource.
 */
sealed interface Words {
    data class Resource(@param:StringRes val id: Int, val args: List<String> = emptyList()) : Words

    data class Verbatim(val text: String) : Words

    /** The text, for what is said outside a screen (an announcement). */
    fun resolve(resources: Resources): String = when (this) {
        is Resource -> resources.getString(id, *args.toTypedArray())
        is Verbatim -> text
    }
}
