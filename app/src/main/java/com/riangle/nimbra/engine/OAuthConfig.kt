package com.riangle.nimbra.engine

import com.riangle.nimbra.BuildConfig
import com.riangle.nimbra.background.PushConfig
import com.riangle.nimbra.core.EngineConfig

/** Google or Microsoft: the providers that sign in on their own pages. */
enum class OAuthProvider {
    Google,
    Microsoft;

    companion object {
        /**
         * Whether a new Gmail account signs in on Google's page. Off while Google reviews
         * Nimbra: until then Google lets at most 100 people ever grant it access, and that cap
         * is nearly used up, so new Gmail accounts are added with an app password instead, as
         * on the Mac (`GOOGLE_SIGN_IN_FOR_NEW` in desktop's `add_account.rs`). Accounts that
         * signed in with Google before keep doing so, and can still choose it under the Gmail
         * form. Turn it on once Google has verified Nimbra.
         */
        const val GOOGLE_SIGN_IN_FOR_NEW = false
    }
}

/**
 * The OAuth client ids this build was made with (local.properties, through BuildConfig),
 * checked for shape, and each provider's redirect. Public values: an Android client has no
 * secret. Empty leaves that sign-in saying it isn't set up in this build.
 */
data class OAuthConfig(
    val googleClientId: String?,
    val microsoftClientId: String?,
    val googleRedirectScheme: String,
) {
    val engineConfig: EngineConfig
        get() = EngineConfig(
            googleClientId = googleClientId,
            googleClientSecret = null,
            microsoftClientId = microsoftClientId,
            // Sign-ins also ask for what push needs, only in a build that can push.
            push = PushConfig.available,
            // An account's inbox can be divided on this device (AppModelCategories); each keeps
            // its own style, so nothing changes until one is chosen.
            inboxCategories = true,
        )

    /** Where the provider's page sends the browser back, or null when it isn't set up. */
    fun redirect(provider: OAuthProvider): OAuthRedirect? = when (provider) {
        OAuthProvider.Google -> googleClientId?.let {
            OAuthRedirect(googleRedirectScheme, "$googleRedirectScheme:/oauth2redirect")
        }
        // The redirect the iOS app registers with Microsoft, so one app registration serves both.
        OAuthProvider.Microsoft -> microsoftClientId?.let {
            OAuthRedirect(MICROSOFT_SCHEME, "$MICROSOFT_SCHEME://auth")
        }
    }

    companion object {
        const val MICROSOFT_SCHEME = "msauth.com.riangle.nimbra"
        private const val GOOGLE_SUFFIX = ".apps.googleusercontent.com"
        private val microsoftId = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        val bundled: OAuthConfig = make(
            google = BuildConfig.GOOGLE_CLIENT_ID,
            microsoft = BuildConfig.MICROSOFT_CLIENT_ID,
            googleScheme = BuildConfig.GOOGLE_REDIRECT_SCHEME,
        )

        /**
         * Keeps only ids of the right shape, so a typo turns sign-in off instead of stopping the
         * engine: Google's is `<number>-<id>.apps.googleusercontent.com`, its part before the
         * suffix only letters, digits and '-' (it becomes the redirect's scheme), Microsoft's a GUID.
         */
        fun make(google: String, microsoft: String, googleScheme: String) = OAuthConfig(
            googleClientId = google.trim().takeIf { id ->
                val prefix = id.removeSuffix(GOOGLE_SUFFIX)
                id.endsWith(GOOGLE_SUFFIX) && prefix.isNotEmpty() && prefix.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' }
            },
            microsoftClientId = microsoft.trim().takeIf { microsoftId.matches(it) },
            googleRedirectScheme = googleScheme,
        )
    }
}

/** A sign-in's redirect: the scheme the app catches, and the address the provider is told. */
data class OAuthRedirect(val scheme: String, val uri: String)
