package com.riangle.nimbra.features.thread.web

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.delay

/** Long enough for the inbox to have drawn, short enough to be over before most first taps. */
private const val AFTER_INBOX_MS = 800L

/**
 * Gets the web engine ready once the inbox is up ([signedIn]). Android loads it when the first
 * web view is made, which held the first email opened on the main thread. Most of it is now done
 * on another. Left to the first email where memory is scarce. Loads no page, asks no network.
 */
@Composable
fun WebEngineAhead(signedIn: Boolean) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(signedIn) {
        if (!signedIn || context.getSystemService(ActivityManager::class.java)?.isLowRamDevice != false) return@LaunchedEffect
        delay(AFTER_INBOX_MS)
        startWebEngine(context)
    }
}

private fun startWebEngine(context: Context) {
    val config = WebViewStartUpConfig.Builder(Dispatchers.IO.asExecutor()).build()
    try {
        WebViewCompat.startUpWebView(
            context,
            config,
            object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
                override fun onResult(result: WebViewStartUpResult) = Unit

                // The first email's web view tries again, and says what is wrong if it still is.
                override fun onError(error: WebViewStartupException) {
                    Log.w("WebEngineAhead", "not ready ahead", error)
                }
            },
        )
    } catch (error: RuntimeException) {
        // No web view on the device, or one being updated.
        Log.w("WebEngineAhead", "not started ahead", error)
    }
}
