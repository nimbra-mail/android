package com.riangle.nimbra.features.thread.web

/**
 * The email's own HTML, made safe to hand the mail view, as the Mac's `webview.rs` and the
 * iOS app's MailDocument do.
 *
 * Mail is hostile input. The document puts a Content-Security-Policy in front of it that blocks
 * everything remote (no scripts, frames, fonts, media, form posts or `<base>` tricks); remote
 * images are allowed only through Nimbra's own scheme ([RemoteImageScheme]), which fetches them
 * with the engine once the person allows them. `<link>` tags are made inert, as the policy
 * cannot stop a preconnect (which tells the sender the mail was opened). JavaScript is off in
 * the mail view as well ([MailWebView]), and so is navigation ([MailNavigation]).
 *
 * On iOS, Nimbra's own scripts point the images at its scheme, fit wide mail and darken it.
 * Here no script runs at all: the images are pointed at the scheme in the HTML ([withImages]),
 * the view fits wide mail to the width itself (its overview mode) and darkens it with the
 * system's algorithmic darkening.
 */
object MailDocument {
    /**
     * What a message looks like when it brings no styling of its own: a readable sans-serif at
     * the reading size. `:where()` gives the rules zero specificity, so anything the email sets
     * wins, and they touch only inherited text properties. The rules that win are the space at
     * the sides: it lines the mail up with the header above it while its own background still
     * fills the width.
     */
    const val DEFAULTS = ":where(html){font:17px/1.55 sans-serif;overflow-wrap:break-word}" +
        "html{padding:0 20px!important}" +
        "body{margin:0!important}" +
        ":where(pre,code,tt){font-family:monospace;font-size:0.92em}" +
        // Code wraps, as Spark and Mail do: a diff's long lines would otherwise make the page
        // several screens wide, and fitting it would shrink the whole mail until unreadable.
        "pre{white-space:pre-wrap!important;overflow-wrap:anywhere!important}" +
        // Google Docs puts `white-space:pre` on each list item, around a paragraph on lines of
        // its own: those line breaks would be drawn, leaving the bullet above its text.
        "li:has(>p){white-space:normal!important}" +
        ":where(img){max-width:100%;height:auto}" +
        // In a table, an image capped at 100% counts as no width when the cell is sized, so a
        // small one (GitHub's 20 px avatar beside its text) is squeezed to a sliver. There it
        // is capped at the screen's width instead.
        ":where(td,th) :where(img){max-width:calc(100vw - 40px)}"

    /**
     * The full document for [body]: the policy first, so it lands in `<head>` and applies
     * before anything in the message is parsed. With [images], the message's https images are
     * asked of Nimbra's scheme.
     */
    fun html(body: String, images: Boolean): String {
        val img = if (images) "data: ${RemoteImageScheme.NAME}:" else "data:"
        val mail = withoutLinks(body).let { if (images) withImages(it) else it }
        return "<!doctype html><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; " +
            "img-src $img; style-src 'unsafe-inline'; form-action 'none'; base-uri 'none'\">" +
            "<meta http-equiv=\"x-dns-prefetch-control\" content=\"off\">" +
            "<meta name=\"viewport\" content=\"width=device-width\">" +
            "<style>$DEFAULTS</style>" +
            mail
    }

    /**
     * The mail with each `<link` start tag renamed to `<meta`, which is also empty, also
     * allowed in the head, and ignores `rel` and `href`. A tag's name can only be written out
     * literally (entities and NULs cannot spell one), in any letter case.
     */
    fun withoutLinks(html: String): String {
        val out = StringBuilder(html.length)
        var done = 0
        var at = 0
        while (at < html.length) {
            if (html[at] == '<' && at + 5 <= html.length &&
                html.regionMatches(at + 1, "link", 0, 4, ignoreCase = true) &&
                (at + 5 == html.length || html[at + 5] in TAG_END)
            ) {
                out.append(html, done, at).append("<meta")
                at += 5
                done = at
            } else {
                at++
            }
        }
        return out.append(html, done, html.length).toString()
    }

    private val TAG_END = charArrayOf(' ', '\t', '\n', '\r', '\u000C', '/', '>')

    /**
     * The mail with its https images asked of Nimbra's scheme, as the iOS app's
     * `mail_images.js` points them: an `<img>`'s or `<input type=image>`'s `src` and an
     * element's `background` become `nimbra-image:https://…`, and `srcset` goes (the `src`
     * alone is enough for a mail). Plain http images stay blocked by the policy. Only inside
     * tags; the text between them is left as it is.
     */
    fun withImages(html: String): String = TAG.replace(html) { tag ->
        val swapped = REMOTE_ATTRIBUTE.replace(tag.value) { "${it.groupValues[1]}${RemoteImageScheme.NAME}:${it.groupValues[2]}" }
        SRCSET.replace(swapped, "")
    }

    private val TAG = Regex("<[a-zA-Z][^>]*>")
    private val REMOTE_ATTRIBUTE = Regex("""(\s(?:src|background)\s*=\s*["']?\s*)(https://)""", RegexOption.IGNORE_CASE)
    private val SRCSET = Regex("""\ssrcset\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""", RegexOption.IGNORE_CASE)

    /**
     * Whether the mail asks for images from the web (an `<img>`, a `background` or a CSS
     * `url()` over http or https): what "Load images" would change.
     */
    fun hasRemoteImages(html: String): Boolean = REMOTE_IMAGES.containsMatchIn(html)

    private val REMOTE_IMAGES = Regex("""(src|background|srcset)\s*=\s*["']?\s*https?:|url\(\s*["']?\s*https?:""", RegexOption.IGNORE_CASE)
}
