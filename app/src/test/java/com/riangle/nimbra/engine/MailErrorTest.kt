package com.riangle.nimbra.engine

import com.riangle.nimbra.R
import com.riangle.nimbra.core.AppPasswordProvider
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.model.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The engine's errors in the app's states and words, as iOS's `MailErrorTests`. */
class MailErrorTest {
    @Test fun mapsTheEnginesErrors() {
        val cases = listOf(
            NimbraException.SignedOut("a1") to MailError.SignedOut("a1"),
            NimbraException.SignedOut(null) to MailError.SignedOut(null),
            NimbraException.NeedsAppPassword(null, AppPasswordProvider.YAHOO) to MailError.NeedsAppPassword(null, AppPasswordProvider.YAHOO),
            NimbraException.Offline() to MailError.Offline,
            NimbraException.NotFound() to MailError.NotFound,
            NimbraException.HistoryExpired() to MailError.HistoryExpired,
            NimbraException.NeedsFullAccess() to MailError.NeedsFullAccess,
            NimbraException.Busy() to MailError.Busy,
            NimbraException.Keychain("detail") to MailError.SecretStore,
            NimbraException.Invalid("Not an address.") to MailError.Invalid("Not an address."),
            NimbraException.Failed("The server closed the connection.") to MailError.Failed("The server closed the connection."),
            NimbraException.NeedsConsent("g1") to MailError.NeedsConsent("g1"),
            NimbraException.Unsupported() to MailError.Unsupported,
            NimbraException.UnknownDevice() to MailError.UnknownDevice,
            NimbraException.DeviceRejected() to MailError.DeviceRejected,
        )
        for ((engine, app) in cases) assertEquals(app, MailError.from(engine))
    }

    @Test fun keepsItsOwnAndWordsTheRest() {
        assertEquals(MailError.NotConfigured(OAuthProvider.Microsoft), MailError.from(MailError.NotConfigured(OAuthProvider.Microsoft)))
        assertEquals(MailError.Worded(R.string.error_failed), MailError.from(IllegalStateException("secret detail")))
    }

    @Test fun neverShowsTheSecretStoresDetail() {
        assertEquals(Words.Resource(R.string.error_secret_store), MailError.from(NimbraException.Keychain("secret detail")).words)
    }

    @Test fun titlesAsTheIosApp() {
        assertEquals(R.string.error_title_signed_out, MailError.SignedOut(null).title)
        assertEquals(R.string.error_title_signed_out, MailError.NeedsAppPassword(null, AppPasswordProvider.GOOGLE).title)
        assertEquals(R.string.error_title_not_configured, MailError.NotConfigured(OAuthProvider.Google).title)
        assertEquals(R.string.error_title_offline, MailError.Offline.title)
        assertEquals(R.string.error_title_failed, MailError.Busy.title)
    }

    @Test fun anAppPasswordHasItsProvidersHelp() {
        assertEquals("https://nimbra.me/help/app-passwords#gmail", MailError.NeedsAppPassword(null, AppPasswordProvider.GOOGLE).appPasswordHelp)
        assertEquals("https://nimbra.me/help/app-passwords#icloud", MailError.NeedsAppPassword("a1", AppPasswordProvider.APPLE).appPasswordHelp)
        assertNull(MailError.SignedOut(null).appPasswordHelp)
    }

    @Test fun theEnginesWordsAreShownAsTheyCame() {
        assertEquals(Words.Verbatim("Not an address."), MailError.Invalid("Not an address.").words)
        assertEquals(Words.Resource(R.string.sign_in_google_not_set_up), MailError.NotConfigured(OAuthProvider.Google).words)
    }
}
