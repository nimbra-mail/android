package com.riangle.nimbra.features.compose

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraColors
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import java.io.ByteArrayInputStream
import java.util.UUID
import org.json.JSONObject

/**
 * The message editor: the Mac's editor (`assets/compose_editor.html`, the page the iOS app
 * runs) in a locked-down web view, so what is written is the same HTML the Mac writes and the
 * engine expects (a `<div>` per line, `<b>`, `<i>`, `<u>`, lists and links), the signature shows
 * as the HTML it is, and a saved draft reopens as it was. (iOS: ComposeEditor.)
 *
 * The page is the app's own and runs its own script, and nothing else:
 * - No network: a Content-Security-Policy with only its own script (by a nonce), fonts and
 *   images inlined; every request the view makes is answered here, and only the page itself is
 *   (`shouldInterceptRequest`); network loads are blocked as well.
 * - No files, no content providers, no storage, no cookies, no pop-ups, no downloads, no
 *   navigation: a link in what is written is not followed.
 * - It talks to the app only through a `WebMessageListener` on its own origin.
 * - Quoted and forwarded mail reaches it only as the engine made it (`draftParts`,
 *   `splitDraftHtml`, `textToHtml`) or as text; pasted HTML is cut down to plain formatting
 *   before it goes in.
 */
@Composable
fun ComposeEditor(editor: ComposeEditorModel, modifier: Modifier = Modifier, label: String = stringResource(R.string.message), placeholder: String = label) {
    val words = listOf(
        placeholder,
        stringResource(R.string.add_signature),
        stringResource(R.string.show_the_quoted_message),
        stringResource(R.string.signature),
        stringResource(R.string.signature_edited),
    )
    // Colors and sizes follow the appearance and the phone's font size.
    val theme = theme(NimbraTheme.colors, LocalDensity.current.fontScale)
    key(editor.renderings) {
        AndroidView(
            factory = { context -> editor.makeWebView(context) },
            update = {
                editor.setWords(words)
                editor.applyTheme(theme)
            },
            onRelease = { editor.release(it) },
            modifier = modifier.semantics { contentDescription = label },
        )
    }
}

/** The page's colors and type, as CSS custom properties. */
private fun theme(colors: NimbraColors, fontScale: Float): Map<String, String> {
    fun css(color: androidx.compose.ui.graphics.Color): String {
        val argb = color.toArgb()
        return "rgba(${(argb shr 16) and 0xFF},${(argb shr 8) and 0xFF},${argb and 0xFF},${((argb ushr 24) / 255f)})"
    }
    val reading = NimbraTextStyle.Reading.style
    val subhead = NimbraTextStyle.Subhead.style
    fun px(value: Float) = "${value * fontScale}px"
    return mapOf(
        "--text" to css(colors.textPrimary),
        "--dim" to css(colors.textTertiary),
        "--faint" to css(colors.textFaint),
        "--accent" to css(colors.accent),
        "--line" to css(colors.borderStrong),
        "--size" to px(reading.fontSize.value),
        "--leading" to px(reading.lineHeight.value),
        "--tracking" to px(reading.letterSpacing.value * reading.fontSize.value),
        "--small" to px(subhead.fontSize.value),
        "--small-leading" to px(subhead.lineHeight.value),
        "--small-tracking" to px(subhead.letterSpacing.value * subhead.fontSize.value),
    )
}

/**
 * Drives the editor's page and keeps what it reports: the formatting at the caret, for the
 * formatting bar. The screen owns one while the composer is up.
 */
class ComposeEditorModel {
    var isBold by mutableStateOf(false)
        private set
    var isItalic by mutableStateOf(false)
        private set
    var isUnderlined by mutableStateOf(false)
        private set
    var isBulleted by mutableStateOf(false)
        private set
    /** The link at the caret, if any. */
    var link by mutableStateOf<String?>(null)
        private set
    var hasSelection by mutableStateOf(false)
        private set
    /** A new web view, after the page's process went away. */
    var renderings by mutableIntStateOf(0)
        private set

    /** What was written changed: its HTML and its text. */
    var changed: (String, String) -> Unit = { _, _ -> }
    /** The signature as the page shows it, as text. */
    var signatureText: (String) -> Unit = {}
    /** The signature as edited in the page for this message alone (its HTML). */
    var signatureEdited: (String) -> Unit = {}
    /** The signature's handle was tapped: where, in the editor's own frame (dp). */
    var signatureMenu: (Rect) -> Unit = {}
    var focused: () -> Unit = {}
    /** The page is ready (again, after its process went away): load what is written. */
    var ready: () -> Unit = {}

    private var webView: WebView? = null
    private var isReady = false
    private val waiting = mutableListOf<String>()
    private var theme: Map<String, String> = emptyMap()
    private var words: List<String> = emptyList()
    /** The signature as the page has it after an edit there, not put in again. */
    private var pageSignature: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun makeWebView(context: Context): WebView {
        webView?.let { return it }
        val page = page(context)
        val view = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.apply {
                // The page's own script, which the policy limits to itself.
                javaScriptEnabled = true
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                allowFileAccess = false
                allowContentAccess = false
                domStorageEnabled = false
                setGeolocationEnabled(false)
                mediaPlaybackRequiresUserGesture = true
                blockNetworkLoads = true
                cacheMode = WebSettings.LOAD_NO_CACHE
                safeBrowsingEnabled = true
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                // Sizes come in from the theme, already at the phone's font size.
                textZoom = 100
            }
            val web = this
            CookieManager.getInstance().apply {
                setAcceptCookie(false)
                setAcceptThirdPartyCookies(web, false)
            }
            setDownloadListener { _, _, _, _, _ -> }
            setBackgroundColor(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            overScrollMode = WebView.OVER_SCROLL_NEVER
            webViewClient = EditorClient(page) { gone() }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(view, BRIDGE, setOf(ORIGIN)) { _, message, origin, isMainFrame, _ ->
                // Only the page itself, on its own origin.
                if (isMainFrame && origin == Uri.parse(ORIGIN)) message.data?.let(::received)
            }
        }
        view.loadUrl(PAGE_URL)
        webView = view
        return view
    }

    fun release(view: WebView) {
        view.stopLoading()
        view.destroy()
        if (webView === view) {
            webView = null
            isReady = false
            waiting.clear()
        }
    }

    // Commands

    /** Puts what is written, and the quote folded under it, into the editor. */
    fun load(html: String, quoted: String?, focus: Boolean) =
        run("nimbra.load(${js(html)}, ${js(quoted.orEmpty())}, $focus)")

    /**
     * Shows the signature (already cleaned by the engine, or as edited in the page), or the
     * handle alone; [edited] marks the handle Edited. The page's own edit is not put in again,
     * so the cursor stays where it is.
     */
    fun showSignature(html: String?, edited: Boolean) {
        if (html != null && html == pageSignature) {
            run("nimbra.signatureEdited($edited)")
            return
        }
        pageSignature = null
        run("nimbra.signature(${js(html.orEmpty())}, $edited)")
    }

    /** Bold, italic, underline, a bulleted list: on the selection or what comes next. */
    fun exec(command: String) = run("nimbra.exec(${js(command)})")

    /** Links the selection to [value] (an address becomes `mailto:`), or unlinks with "". */
    fun applyLink(value: String) = run("nimbra.link(${js(value)})")

    /** Puts a template in, as cleaned by the page: in place of nothing, or at the cursor. */
    fun insertTemplate(html: String) {
        webView?.requestFocus()
        run("nimbra.insertTemplate(${js(html)})")
    }

    fun focus() {
        webView?.requestFocus()
        run("nimbra.focus()")
    }

    /** The focus and the keyboard, which a script alone does not bring. */
    fun type() {
        val view = webView ?: return
        view.requestFocus()
        // Once the page has the cursor somewhere to type: until then the keyboard has nothing to type in.
        run("nimbra.focus()") { showKeyboard(view) }
    }

    /** The empty part of the page was tapped: the cursor goes to the end of the message, with the keyboard. */
    private fun typeAtEnd() {
        val view = webView ?: return
        view.requestFocus()
        run("nimbra.focusAtEnd()") { showKeyboard(view) }
    }

    private fun showKeyboard(view: WebView) {
        view.post { view.context.getSystemService(InputMethodManager::class.java).showSoftInput(view, 0) }
    }

    fun blur() = run("nimbra.blur()")

    /** The app's colors and type at the current appearance and font size. */
    fun applyTheme(theme: Map<String, String>) {
        if (theme == this.theme) return
        this.theme = theme
        run(themeScript(theme))
    }

    /** The page's words, in the app's language. */
    fun setWords(words: List<String>) {
        if (words == this.words) return
        this.words = words
        run("nimbra.words(${words.joinToString(", ") { js(it) }})")
    }

    private fun run(script: String, then: () -> Unit = {}) {
        val view = webView
        if (!isReady || view == null) {
            waiting += script
            then()
            return
        }
        view.evaluateJavascript(script) { then() }
    }

    private fun themeScript(theme: Map<String, String>) =
        "nimbra.theme({${theme.entries.joinToString(", ") { "${js(it.key)}: ${js(it.value)}" }}})"

    // The page

    /** What the page said, on the main thread. */
    private fun received(data: String) {
        val message = runCatching { JSONObject(data) }.getOrNull() ?: return
        when (message.optString("t")) {
            "ready" -> {
                isReady = true
                val queued = waiting.toList()
                waiting.clear()
                if (words.isNotEmpty()) run("nimbra.words(${words.joinToString(", ") { js(it) }})")
                queued.forEach(::run)
                if (theme.isNotEmpty()) run(themeScript(theme))
                ready()
            }
            "change" -> changed(message.optString("html"), message.optString("text"))
            "state" -> {
                isBold = message.optBoolean("b")
                isItalic = message.optBoolean("i")
                isUnderlined = message.optBoolean("u")
                isBulleted = message.optBoolean("ul")
                link = if (message.isNull("link")) null else message.optString("link")
                hasSelection = message.optBoolean("selected")
            }
            "signature" -> signatureText(message.optString("text"))
            "sigedit" -> {
                val html = message.optString("html")
                pageSignature = html
                signatureEdited(html)
            }
            "sigmenu" -> {
                val x = message.optDouble("x", 0.0).toFloat()
                val y = message.optDouble("y", 0.0).toFloat()
                signatureMenu(Rect(x, y, x + message.optDouble("w", 0.0).toFloat(), y + message.optDouble("h", 0.0).toFloat()))
            }
            "tapped" -> typeAtEnd()
            "focus" -> focused()
        }
    }

    /** The page went away (memory): a new view starts it again, and `ready` loads what is written. */
    private fun gone() {
        isReady = false
        waiting.clear()
        // The new page has no signature yet: it is put in again in full.
        pageSignature = null
        webView = null
        renderings++
    }

    private companion object {
        /** The page's own origin: nothing is ever fetched from it, every request is answered here. */
        const val ORIGIN = "https://appassets.androidplatform.net"
        const val PAGE_URL = "$ORIGIN/compose/editor.html"
        const val BRIDGE = "nimbraBridge"

        /** A string as a JavaScript literal (JSON's escaping). */
        fun js(value: String): String = JSONObject.quote(value)

        /** The page, with a fresh nonce for its one script and the fonts inlined (it loads nothing). */
        fun page(context: Context): String {
            val template = context.assets.open("compose_editor.html").use { it.readBytes().toString(Charsets.UTF_8) }
            fun font(id: Int) = context.resources.openRawResource(id).use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
            val nonce = UUID.randomUUID().toString().replace("-", "")
            return template
                .replace("__NONCE__", nonce)
                .replace("__REGULAR__", font(R.font.geist_regular))
                // Geist has no Bold in the app: SemiBold stands in, as on the screens.
                .replace("__BOLD__", font(R.font.geist_semi_bold))
        }
    }

    /** Answers the page's one request with the page, refuses every other, and follows no navigation. */
    private class EditorClient(private val page: String, private val gone: () -> Unit) : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            if (request.isForMainFrame && request.method == "GET" && request.url.toString() == PAGE_URL) {
                return WebResourceResponse(
                    "text/html", "utf-8", 200, "OK",
                    mapOf("Cache-Control" to "no-store"),
                    ByteArrayInputStream(page.toByteArray(Charsets.UTF_8)),
                )
            }
            return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            gone()
            return true
        }
    }
}
