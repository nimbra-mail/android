package com.riangle.nimbra.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthProvider
import com.riangle.nimbra.features.inbox.InboxScreen
import com.riangle.nimbra.features.thread.ThreadScreen
import com.riangle.nimbra.features.welcome.WelcomeScreen
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.Notice
import com.riangle.nimbra.model.Phase
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.loadMoreInbox
import com.riangle.nimbra.model.open
import com.riangle.nimbra.model.refreshInbox
import com.riangle.nimbra.model.selectSplit
import com.riangle.nimbra.model.signIn
import com.riangle.nimbra.model.useOtherAddress
import kotlinx.serialization.Serializable

@Serializable private data object InboxRoute
@Serializable private data class ThreadRoute(val accountId: String, val threadId: String)

/** The root: Welcome until there is an account, then the Inbox and its threads. */
@Composable
fun NimbraApp(model: AppModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(context.getString(notice.text()))
        model.dismissNotice()
    }

    Box(Modifier.fillMaxSize().background(NimbraTheme.colors.bgList)) {
        when (state.phase) {
            Phase.Starting, Phase.Failed -> if (state.phase == Phase.Starting) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = NimbraTheme.colors.accent)
            }
            Phase.Welcome -> WelcomeScreen(
                isSigningIn = state.isSigningIn,
                onSignIn = { model.signIn(it) },
                onOtherAddress = { model.useOtherAddress() },
            )
            Phase.SignedIn -> {
                val nav = rememberNavController()
                NavHost(nav, startDestination = InboxRoute) {
                    composable<InboxRoute> {
                        InboxScreen(
                            state = state,
                            onSplit = { model.selectSplit(it) },
                            onRefresh = { model.refreshInbox() },
                            onLoadMore = { model.loadMoreInbox() },
                            onOpen = { row -> nav.navigate(ThreadRoute(state.accountId.orEmpty(), row.id)) },
                        )
                    }
                    composable<ThreadRoute> { entry ->
                        val route = entry.toRoute<ThreadRoute>()
                        val key = ThreadKey(route.accountId, route.threadId)
                        LaunchedEffect(key) { model.open(key) }
                        ThreadScreen(
                            row = state.row(key),
                            thread = state.threads[key],
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

private fun Notice.text(): Int = when (this) {
    is Notice.NotConfigured -> when (provider) {
        OAuthProvider.Google -> R.string.sign_in_google_not_set_up
        OAuthProvider.Microsoft -> R.string.sign_in_microsoft_not_set_up
    }
    Notice.OtherAddressComing -> R.string.other_address_coming
    is Notice.Failed -> when (error) {
        MailError.Offline -> R.string.error_offline
        is MailError.SignedOut -> R.string.error_signed_out
        MailError.NotFound -> R.string.error_not_found
        MailError.Busy -> R.string.error_busy
        MailError.SecretStore -> R.string.error_secret_store
        MailError.NotConfigured -> R.string.error_not_configured
        is MailError.Failed -> R.string.error_failed
    }
}
