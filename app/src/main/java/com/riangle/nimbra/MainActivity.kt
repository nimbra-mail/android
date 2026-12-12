package com.riangle.nimbra

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riangle.nimbra.model.Appearance
import kotlinx.coroutines.flow.map
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riangle.nimbra.app.NimbraApp
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.SampleEngine
import com.riangle.nimbra.model.finishSignIn
import kotlinx.coroutines.launch

/**
 * The app's one activity. Opens the engine (or, in a debug build launched with
 * `--ez signedIn true`, the sample mail for screenshots), shows [NimbraApp], opens sign-in
 * pages in a Custom Tab and takes their answers back (the redirect's intent filters).
 */
class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels { factory(demo = BuildConfig.DEBUG && intent.getBooleanExtra(DEMO, false)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model.start()
        lifecycleScope.launch {
            model.pages.collect { url -> openSignInPage(Uri.parse(url)) }
        }
        intent?.data?.let { model.finishSignIn(it.toString()) }
        setContent {
            val appearance by model.state.map { it.appearance }.collectAsStateWithLifecycle(Appearance.System)
            val dark = when (appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            // The system bars' icons follow the app's appearance, not only the system's.
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            NimbraTheme(dark = dark) { NimbraApp(model) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { model.finishSignIn(it.toString()) }
    }

    /** Only the providers' own https pages, in a Custom Tab (the browser's, not a web view). */
    private fun openSignInPage(page: Uri) {
        if (page.scheme != "https") return
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, page)
    }

    private fun factory(demo: Boolean): ViewModelProvider.Factory {
        val context = applicationContext
        return viewModelFactory {
            initializer {
                AppModel(open = {
                    if (demo) {
                        EngineHost(SampleEngine(), OAuthConfig.bundled)
                    } else {
                        kotlinx.coroutines.withContext(EngineHost.engineThreads) { EngineHost.live(context) }
                    }
                })
            }
        }
    }

    private companion object {
        /** `adb shell am start -n com.riangle.nimbra/.MainActivity --ez signedIn true` */
        const val DEMO = "signedIn"
    }
}
