package com.riangle.nimbra.features.thread

import com.riangle.nimbra.features.thread.web.MailNavigation

/**
 * The address the reader shows before opening a web link (iOS: `LinkConfirmation`). The link
 * itself ([url]) is kept apart, so the shortened preview can never change what is opened or
 * copied. [accessibility]: the text is at one of the largest sizes; [availableHeightDp] is the
 * reader's height.
 */
class LinkConfirmation(val url: String, accessibility: Boolean, availableHeightDp: Float = Float.POSITIVE_INFINITY) {
    /** The host, its end kept when it is too long, with places to wrap at its dots. */
    val title: String

    /** The address, or its scheme and the start of what follows the host when it is too long. */
    val preview: String

    /** Too long to show whole: Full Link shows it. */
    val isShortened: Boolean

    /**
     * The dialog would not fit its buttons (the largest text on a short screen): Full Link's
     * sheet opens instead, which keeps them in view.
     */
    val opensFullLinkDirectly: Boolean

    init {
        val host = MailNavigation.shownHost(url)
        val hostLimit = if (accessibility) 28 else 48
        val addressLimit = if (accessibility) 32 else 64
        val shownHost = shortened(host, hostLimit)
        isShortened = host.length > hostLimit || url.length > addressLimit
        opensFullLinkDirectly = isShortened && accessibility && availableHeightDp < 760f
        // Places for the dialog to wrap the host without hyphens.
        title = if (isShortened) shownHost.replace(".", ".\u200B") else shownHost
        preview = if (isShortened) {
            // The host is in the title: the start of the path, query or fragment shows, and
            // the authority is marked as left out.
            val tail = tail(url)
            val limit = if (accessibility) 10 else 16
            scheme(url) + "://…" + tail.take(limit) + (if (tail.length > limit) "…" else "")
        } else {
            url
        }
    }

    companion object {
        /**
         * A host that is too long keeps its end, where the registrable domain is, and drops
         * whole labels from the front, so the cut always falls on a dot. The last two labels
         * are always shown whole, even past the limit, and are never cut.
         */
        fun shortened(host: String, limit: Int): String {
            if (host.length <= limit) return host
            // A fully qualified host ("example.com.") keeps its trailing dot.
            val root = if (host.endsWith(".")) "." else ""
            val labels = host.dropLast(root.length).split('.')
            if (labels.size <= 2) return host
            var shown = labels.takeLast(2).joinToString(".") + root
            for (label in labels.dropLast(2).asReversed()) {
                val candidate = "$label.$shown"
                // One character for the leading ellipsis.
                if (candidate.length + 1 > limit) break
                shown = candidate
            }
            return "…$shown"
        }

        private fun scheme(url: String): String = url.substringBefore(':')

        /** What follows the authority: the path, query and fragment, as written. */
        private fun tail(url: String): String {
            val start = url.indexOf("://").takeIf { it >= 0 }?.plus(3) ?: return ""
            val end = url.indexOfAny(charArrayOf('/', '?', '#'), start)
            return if (end < 0) "" else url.substring(end)
        }
    }
}
