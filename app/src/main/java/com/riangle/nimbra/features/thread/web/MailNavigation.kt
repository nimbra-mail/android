package com.riangle.nimbra.features.thread.web

import com.riangle.nimbra.model.isNimbraLink
import java.net.IDN
import java.net.URL

/**
 * Where the mail view may go: nowhere. Only the document Nimbra hands it loads (the view
 * never asks about that one); a link the person tapped to the web or to mail is handed to the
 * app (which shows the address first), and one to an email in Nimbra opens it; everything else the mail starts by itself (a meta
 * refresh needs no script, a frame, a form) is cancelled. As the Mac's `webview.rs` and the
 * iOS app's MailNavigation.
 */
sealed interface MailNavigation {
    /** A tapped link, for the app to open. The view stays where it is. */
    data class Open(val url: String) : MailNavigation
    data object Cancel : MailNavigation

    companion object {
        /** [tapped]: the person tapped a link (the request has a gesture). */
        fun decide(url: String?, tapped: Boolean): MailNavigation =
            if (url != null && tapped && (leavesApp(url) || isNimbraLink(url))) Open(url) else Cancel

        /** Only web and mail links may leave the app. */
        fun leavesApp(url: String): Boolean = when (scheme(url)) {
            "http", "https" -> host(url).isNotEmpty()
            "mailto" -> true
            else -> false
        }

        /**
         * The host as it is shown before a link opens: a look-alike in other letters in its
         * `xn--` form, as the address under it, and never percent-encoded. As the Mac's link
         * pill shows it. Empty for a link with no host (a mail link).
         */
        fun shownHost(url: String): String {
            val host = host(url)
            if (host.isEmpty()) return ""
            return runCatching { IDN.toASCII(host, IDN.ALLOW_UNASSIGNED) }.getOrDefault(host).lowercase()
        }

        private fun scheme(url: String): String? =
            Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(url)?.groupValues?.get(1)?.lowercase()

        private fun host(url: String): String = when (scheme(url)) {
            "http", "https" -> runCatching { URL(url).host.orEmpty() }.getOrDefault("")
            else -> ""
        }
    }
}
