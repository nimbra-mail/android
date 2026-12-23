package com.riangle.nimbra.features.thread

import com.riangle.nimbra.features.thread.web.MailNavigation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS: LinkConfirmationTests. */
class LinkConfirmationTest {
    @Test fun shortLinksKeepTheirCompleteAddress() {
        val url = "https://example.com/payouts/po_1"
        val confirmation = LinkConfirmation(url, accessibility = false)
        assertEquals("example.com", confirmation.title)
        assertEquals(url, confirmation.preview)
        assertFalse(confirmation.isShortened)
        assertEquals(url, confirmation.url)
    }

    @Test fun longPathsAndQueriesHaveABoundedPreviewAndKeepTheOriginalAddress() {
        val path = "a".repeat(700)
        for (address in listOf("https://click.example.com/r/$path?source=newsletter#details", "https://click.example.com/?token=$path#details")) {
            val confirmation = LinkConfirmation(address, accessibility = false)
            assertEquals("click.\u200Bexample.\u200Bcom", confirmation.title)
            assertTrue(confirmation.preview.startsWith("https://…/"))
            assertTrue(confirmation.preview.endsWith("…"))
            assertTrue(confirmation.preview.length <= 32)
            assertTrue(confirmation.isShortened)
            assertEquals(address, confirmation.url)
        }
    }

    @Test fun aVeryLongHostShowsItsEndOnWholeLabelsAndCanBeInspected() {
        val host = "${"a".repeat(63)}.${"b".repeat(63)}.example.com"
        val url = "https://$host"
        for (accessibility in listOf(false, true)) {
            val confirmation = LinkConfirmation(url, accessibility)
            assertEquals("…example.com", confirmation.title.replace("\u200B", ""))
            assertTrue(confirmation.isShortened)
            assertEquals(host, MailNavigation.shownHost(confirmation.url))
        }
    }

    @Test fun aLookalikeHostKeepsItsRegistrableDomainVisibleAtAccessibilitySizes() {
        val url = "https://www.paypal.com.secure-login-paypal.com/signin"
        val confirmation = LinkConfirmation(url, accessibility = true)
        val title = confirmation.title.replace("\u200B", "")
        assertEquals("…com.secure-login-paypal.com", title)
        assertTrue(title.length <= 28)
        assertTrue(confirmation.isShortened)
    }

    @Test fun aHostThatFitsIsShownUnchanged() {
        val host = "www.paypal.com.secure-login.com"
        assertEquals(host, LinkConfirmation.shortened(host, 48))
        assertEquals("mail.example.com", LinkConfirmation("https://mail.example.com/", accessibility = true).title)
    }

    @Test fun wholeLabelsAreDroppedFromTheFront() {
        val host = "links.mail.notifications.accounts.example-bank.co"
        assertEquals("…accounts.example-bank.co", LinkConfirmation.shortened(host, 28))
        assertEquals("…mail.notifications.accounts.example-bank.co", LinkConfirmation.shortened(host, 48))
    }

    @Test fun theLastTwoLabelsAreShownWholeEvenPastTheLimit() {
        val long = "b".repeat(40)
        assertEquals("…$long.com", LinkConfirmation.shortened("www.$long.com", 28))
        assertEquals("$long.com", LinkConfirmation.shortened("$long.com", 28))
        assertEquals(long, LinkConfirmation.shortened(long, 28))
    }

    @Test fun theHostRemainsTheActualDestinationEvenWithUserInfoAndAnIdn() {
        val deceptive = "https://example.com@evil.test/"
        val confirmation = LinkConfirmation(deceptive, accessibility = false)
        assertEquals("evil.test", confirmation.title)
        assertEquals(deceptive, confirmation.preview)
        val lookalike = "https://xn--pple-43d.com/${"x".repeat(100)}"
        val idn = LinkConfirmation(lookalike, accessibility = false)
        assertEquals("xn--pple-43d.\u200Bcom", idn.title)
        assertEquals(lookalike, idn.url)
        // Written in other letters, the host shows in its xn-- form.
        assertEquals("xn--pple-43d.com", LinkConfirmation("https://\u0430pple.com/", accessibility = false).title)
    }

    @Test fun accessibilitySizesBoundEvenModeratelyLongPreviews() {
        val url = "http://example.com/short-but-not-tiny"
        val standard = LinkConfirmation(url, accessibility = false)
        val large = LinkConfirmation(url, accessibility = true)
        assertFalse(standard.isShortened)
        assertTrue(large.isShortened)
        assertTrue(large.preview.length < standard.preview.length)
        assertTrue(large.preview.startsWith("http://…"))
    }

    @Test fun accessibilityTextOnShortDisplaysOpensTheFullAddressDirectly() {
        val url = "https://example.com/" + "x".repeat(300)
        val short = "https://example.com/"
        assertTrue(LinkConfirmation(url, accessibility = true, availableHeightDp = 678f).opensFullLinkDirectly)
        assertFalse(LinkConfirmation(url, accessibility = true, availableHeightDp = 844f).opensFullLinkDirectly)
        assertFalse(LinkConfirmation(url, accessibility = false, availableHeightDp = 678f).opensFullLinkDirectly)
        assertFalse(LinkConfirmation(short, accessibility = true, availableHeightDp = 678f).opensFullLinkDirectly)
    }
}
