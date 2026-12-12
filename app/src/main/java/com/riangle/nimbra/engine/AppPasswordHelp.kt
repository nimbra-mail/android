package com.riangle.nimbra.engine

import com.riangle.nimbra.core.AppPasswordProvider

/** The help page's section on making an app password with this provider. */
val AppPasswordProvider.helpUrl: String
    get() {
        val section = when (this) {
            AppPasswordProvider.GOOGLE -> "gmail"
            AppPasswordProvider.YAHOO -> "yahoo"
            AppPasswordProvider.AOL -> "aol"
            AppPasswordProvider.APPLE -> "icloud"
        }
        return "https://nimbra.me/help/app-passwords#$section"
    }
