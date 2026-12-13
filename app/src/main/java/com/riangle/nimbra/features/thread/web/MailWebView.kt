package com.riangle.nimbra.features.thread.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.ViewGroup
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.riangle.nimbra.R
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A message's original HTML in a locked-down web view ([MailDocument], [MailNavigation],
 * [RemoteImageScheme]), as tall as the mail so it scrolls with the thread. Tapped links go to
 * [open] (the thread shows the address before leaving the app). (iOS: MailHTMLView,
 * MailWebConfiguration, MailContentRules.)
 *
 * Locked down as the Mac's and iOS's mail views are:
 * - No JavaScript at all, the mail's or Nimbra's: the policy blocks scripts and the view runs
 *   none. What iOS's own scripts do is done without one (see [MailDocument]).
 * - No network: every request the view makes is answered here, and only `nimbra-image:` ones
 *   with an image ([RemoteImageScheme]); network loads are blocked as well.
 * - No files, no content providers, no storage, no cookies, no pop-ups, no downloads, no
 *   navigation; Safe Browsing on.
 *
 * [dark] gives the mail a dark scheme (mail that has its own dark look shows it); [darken] also
 * gives light mail a dark page (Preferences' "Darken emails"). [ready] runs once the mail has
 * drawn, so the thread can show it without a jump.
 */
@Composable
fun MailWebView(
    html: String,
    images: Boolean,
    dark: Boolean,
    darken: Boolean,
    textScale: Float,
    fetch: suspend (String) -> ByteArray?,
    open: (String) -> Unit,
    ready: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.message)
    val currentFetch by rememberUpdatedState(fetch)
    val currentOpen by rememberUpdatedState(open)
    val currentReady by rememberUpdatedState(ready)
    // A web content process that went away takes the view with it: a new one shows the mail again.
    var renderings by remember { mutableIntStateOf(0) }
    val shown = Shown(html, images, darken, textScale)
    key(dark, renderings) {
        val client = remember {
            MailClient(
                fetch = { currentFetch(it) },
                open = { currentOpen(it) },
                ready = { currentReady() },
                gone = { renderings++ },
            )
        }
        AndroidView(
            factory = { context -> mailView(context, dark, client) },
            update = { view -> client.show(shown, view) },
            onRelease = { view ->
                view.stopLoading()
                view.destroy()
            },
            modifier = modifier.semantics { contentDescription = label },
        )
    }
}

/** What the view shows: a change loads the document again. */
private data class Shown(val html: String, val images: Boolean, val darken: Boolean, val textScale: Float)

/** The web view, with every setting the mail view needs. */
@SuppressLint("SetJavaScriptEnabled")
private fun mailView(context: Context, dark: Boolean, client: MailClient): WebView {
    // The mail's colour scheme follows the app's appearance, not the activity's theme.
    val themed = ContextThemeWrapper(
        context,
        if (dark) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar,
    )
    return FittedWebView(themed).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        settings.apply {
            javaScriptEnabled = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            setGeolocationEnabled(false)
            mediaPlaybackRequiresUserGesture = true
            blockNetworkLoads = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            loadsImagesAutomatically = true
            safeBrowsingEnabled = true
            // Mail laid out wider than the phone (a 600px newsletter) is scaled to fit the width
            // when it opens (the overview), as iOS's mail_fit.js does; narrower mail is left as
            // it is. A pinch zooms it, without the zoom buttons ([FittedWebView]).
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }
        val view = this
        CookieManager.getInstance().apply {
            setAcceptCookie(false)
            setAcceptThirdPartyCookies(view, false)
        }
        setDownloadListener { _, _, _, _, _ -> }
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = WebView.OVER_SCROLL_NEVER
        isLongClickable = true
        webViewClient = client
    }
}

/**
 * The mail view, as tall as the mail at its fitted zoom: the view does not scroll, the thread
 * does. Zoomed in with a pinch, it keeps that height and pans inside it (following the zoomed
 * height would push the thread down with every pinch); back at its fitted size, it is still
 * again. (iOS: MailHTMLView's height watch and zoom.)
 */
private class FittedWebView(context: Context) : WebView(context) {
    /** The zoom the mail opened at (fitted to the width): the least it has been since it loaded; 0 until known. */
    private var fitted = 0f
    /** The zoom now. */
    private var zoom = 0f

    /** A new document: its fitted zoom is found again. */
    fun loading() {
        fitted = 0f
    }

    /** The view's zoom went from [old] to [new]. */
    fun zoomed(old: Float, new: Float) {
        fitted = if (fitted == 0f) minOf(old, new) else minOf(fitted, new)
        zoom = new
        requestLayout()
    }

    private val isZoomedIn: Boolean get() = fitted > 0f && zoom > fitted + ZOOM_TOLERANCE

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (isZoomedIn && MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.EXACTLY) {
            setMeasuredDimension(measuredWidth, ceil(contentHeight * fitted).toInt())
        }
    }

    private companion object {
        /** How far past its fitted zoom the mail counts as zoomed in. */
        const val ZOOM_TOLERANCE = 0.01f
    }
}

/** Answers the view's requests and navigations, and loads what it shows. [ready] runs once it has loaded. */
private class MailClient(
    private val fetch: suspend (String) -> ByteArray?,
    private val open: (String) -> Unit,
    private val ready: () -> Unit,
    private val gone: () -> Unit,
) : WebViewClient() {
    private var shown: Shown? = null
    /** Whether `nimbra-image:` requests are answered now; read on the view's own threads. */
    @Volatile private var imagesAllowed = false
    /** Documents Nimbra handed the view that have not started loading: only those load. */
    private val pendingDocuments = AtomicInteger(0)

    fun show(next: Shown, view: WebView) {
        if (next == shown) return
        shown = next
        imagesAllowed = next.images
        view.settings.textZoom = (next.textScale * 100).toInt()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(view.settings, next.darken)
        }
        // See-through while darkening, so the thread's page shows before the mail's first
        // paint; white otherwise, the page mail is written for.
        view.setBackgroundColor(if (next.darken) Color.TRANSPARENT else Color.WHITE)
        pendingDocuments.incrementAndGet()
        (view as? FittedWebView)?.loading()
        view.loadDataWithBaseURL(null, MailDocument.html(next.html, next.images), "text/html", "utf-8", null)
    }

    override fun onPageFinished(view: WebView, url: String?) = ready()

    override fun onScaleChanged(view: WebView, oldScale: Float, newScale: Float) {
        (view as? FittedWebView)?.zoomed(oldScale, newScale)
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        // The document Nimbra handed the view (a data: URL, nothing from the network), once per load.
        if (request.isForMainFrame && url.startsWith(DOCUMENT_PREFIX) && pendingDocuments.getAndUpdate { maxOf(0, it - 1) } > 0) {
            return null
        }
        val answer = runBlocking {
            withTimeoutOrNull(IMAGE_WAIT_MS) { RemoteImageScheme.answer(url, imagesAllowed, fetch) }
        } ?: RemoteImageScheme.Answer.Refused
        return when (answer) {
            is RemoteImageScheme.Answer.Image -> WebResourceResponse(answer.mime, null, ByteArrayInputStream(answer.data))
            RemoteImageScheme.Answer.Refused -> refused()
        }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val decision = MailNavigation.decide(request.url.toString(), tapped = request.hasGesture() && request.isForMainFrame)
        if (decision is MailNavigation.Open) open(decision.url)
        return true
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        // Shown again from the start, in a new view.
        gone()
        return true
    }

    private fun refused() = WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    private companion object {
        /** How the view names a document handed to it with `loadDataWithBaseURL` and no base. */
        const val DOCUMENT_PREFIX = "data:text/html"
        /** The longest one image is waited for. */
        const val IMAGE_WAIT_MS = 30_000L
    }
}
