package com.riangle.nimbra.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OAuthConfigTest {
    private val scheme = "com.googleusercontent.apps.123-abc"

    @Test fun redirectsWhenSetUp() {
        val config = OAuthConfig.make("123-abc.apps.googleusercontent.com", "0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0", scheme)
        assertEquals("$scheme:/oauth2redirect", config.redirect(OAuthProvider.Google)?.uri)
        assertEquals("msauth.com.riangle.nimbra://auth", config.redirect(OAuthProvider.Microsoft)?.uri)
    }

    @Test fun refusesIdsOfTheWrongShape() {
        val config = OAuthConfig.make("not-a-client", "nope", scheme)
        assertNull(config.redirect(OAuthProvider.Google))
        assertNull(config.redirect(OAuthProvider.Microsoft))
        assertNull(config.engineConfig.googleClientId)
    }

    @Test fun refusesAGoogleIdWithMoreThanLettersDigitsAndDashes() {
        for (id in listOf("123/abc.apps.googleusercontent.com", "123 abc.apps.googleusercontent.com", "a.b.apps.googleusercontent.com", ".apps.googleusercontent.com")) {
            assertNull(id, OAuthConfig.make(id, "", scheme).googleClientId)
        }
        assertEquals("123-abcXYZ.apps.googleusercontent.com", OAuthConfig.make(" 123-abcXYZ.apps.googleusercontent.com ", "", scheme).googleClientId)
    }

    @Test fun emptyIsNotSetUp() {
        assertNull(OAuthConfig.make("", "", scheme).redirect(OAuthProvider.Google))
    }
}
