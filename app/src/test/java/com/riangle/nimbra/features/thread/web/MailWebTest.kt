package com.riangle.nimbra.features.thread.web

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The mail view's hardening: the document, where it may go, and remote images (iOS: ReadingTests). */
class MailWebTest {
    // The mail document

    @Test fun thePolicyBlocksEverythingRemoteUntilImagesAreAllowed() {
        val blocked = MailDocument.html("<p>Hi</p>", images = false)
        assertTrue(blocked.contains("default-src 'none'"))
        assertTrue(blocked.contains("img-src data:;"))
        assertTrue(blocked.contains("form-action 'none'") && blocked.contains("base-uri 'none'"))
        assertFalse(blocked.contains("script-src"))
        assertTrue(blocked.contains("x-dns-prefetch-control\" content=\"off"))
        // The policy comes before the message, which is not wrapped.
        assertTrue(blocked.indexOf("Content-Security-Policy") < blocked.indexOf("<p>Hi</p>"))
        assertFalse(blocked.contains("<body>"))

        // Allowed, images come only through Nimbra's scheme: never straight from the web.
        val allowed = MailDocument.html("<p>Hi</p>", images = true)
        assertTrue(allowed.contains("img-src data: nimbra-image:;"))
        assertFalse(allowed.contains("https:"))
    }

    @Test fun longCodeLinesWrapInsteadOfWideningTheMail() {
        assertTrue(MailDocument.DEFAULTS.contains("pre{white-space:pre-wrap!important"))
        // A small image in a table keeps its size: capped at the screen, not its cell.
        assertTrue(MailDocument.DEFAULTS.contains(":where(td,th) :where(img){max-width:calc(100vw - 40px)}"))
    }

    @Test fun aListItemsTextStaysBesideItsBullet() {
        // Google Docs puts `white-space:pre` on each item, around a paragraph on lines of its own.
        val item = "<ul><li style=\"white-space:pre\">\n<p style=\"margin:0\">Sample item</p>\n</li></ul>"
        assertTrue(MailDocument.html(item, images = false).contains("li:has(>p){white-space:normal!important}"))
    }

    @Test fun linkTagsAreMadeInert() {
        val mail = "<LINK rel=\"preconnect\" href=\"https://t.example\"><link/><Link\thref=x><linked>ok</linked><p>link</p>"
        val inert = MailDocument.withoutLinks(mail)
        assertFalse(inert.lowercase().contains("<link "))
        assertFalse(inert.lowercase().contains("<link/"))
        assertFalse(inert.lowercase().contains("<link\t"))
        assertTrue(inert.contains("<linked>ok</linked>"))
        assertTrue(inert.contains("<p>link</p>"))
        assertTrue(inert.startsWith("<meta rel=\"preconnect\""))
        assertEquals("Kovač <meta>", MailDocument.withoutLinks("Kovač <link>"))
    }

    @Test fun remoteImagesAreFound() {
        assertTrue(MailDocument.hasRemoteImages("<img src=\"https://a.example/x.png\">"))
        assertTrue(MailDocument.hasRemoteImages("<td background='http://a.example/bg.gif'>"))
        assertTrue(MailDocument.hasRemoteImages("<div style=\"background:url( 'https://a.example/x')\">"))
        assertFalse(MailDocument.hasRemoteImages("<img src=\"data:image/png;base64,AAAA\"><a href=\"https://a.example\">x</a>"))
    }

    /** What iOS's mail_images.js does, done in the HTML: https images asked of the scheme, srcset gone, text left. */
    @Test fun allowedImagesAreAskedOfNimbrasSchemeOnly() {
        val mail = "<img SRC=\"https://a.example/x.png\" srcset=\"https://a.example/x2.png 2x\">" +
            "<td background='https://a.example/bg.gif'><img src=\"http://a.example/plain.png\">" +
            "<a href=\"https://a.example\">src=https://not.an.attribute</a>"
        val swapped = MailDocument.withImages(mail)
        assertTrue(swapped.contains("SRC=\"nimbra-image:https://a.example/x.png\""))
        assertFalse(swapped.contains("srcset"))
        assertTrue(swapped.contains("background='nimbra-image:https://a.example/bg.gif'"))
        // Plain http stays as it is, for the policy to block.
        assertTrue(swapped.contains("src=\"http://a.example/plain.png\""))
        // Links and text are not images.
        assertTrue(swapped.contains("href=\"https://a.example\""))
        assertTrue(swapped.contains(">src=https://not.an.attribute<"))
        // Without images, the document asks the web for nothing.
        assertFalse(MailDocument.html(mail, images = false).contains("nimbra-image:https"))
    }

    // Where the mail view may go

    @Test fun onlyTappedWebOrMailLinksLeave() {
        val web = "https://example.com/a"
        val mail = "mailto:a@example.com"
        assertEquals(MailNavigation.Open(web), MailNavigation.decide(web, tapped = true))
        assertEquals(MailNavigation.Open(mail), MailNavigation.decide(mail, tapped = true))
        // A link to an email in Nimbra opens it there.
        val message = "nimbra://message/%3Ca@example.com%3E"
        assertEquals(MailNavigation.Open(message), MailNavigation.decide(message, tapped = true))
        assertEquals(MailNavigation.Cancel, MailNavigation.decide(message, tapped = false))
        assertFalse(MailNavigation.leavesApp(message))
        // What the mail starts by itself (a meta refresh, a frame) goes nowhere.
        assertEquals(MailNavigation.Cancel, MailNavigation.decide(web, tapped = false))
        for (link in listOf("javascript:alert(1)", "file:///etc/hosts", "data:text/html,hi", "tel:123", "nimbra-image:https://a.example/x", "https://", "about:blank")) {
            assertEquals(link, MailNavigation.Cancel, MailNavigation.decide(link, tapped = true))
        }
        assertEquals(MailNavigation.Cancel, MailNavigation.decide(null, tapped = true))
    }

    @Test fun aLinkShowsItsRealHost() {
        // A look-alike in other letters (a Cyrillic а) shows as what it is.
        assertEquals("xn--pple-43d.com", MailNavigation.shownHost("https://аpple.com/login"))
        // A name before an @ is not the host.
        assertEquals("evil.test", MailNavigation.shownHost("https://bank.example@evil.test/x"))
        assertEquals("example.com", MailNavigation.shownHost("https://example.com/a"))
        assertEquals("", MailNavigation.shownHost("mailto:a@example.com"))
    }

    // Remote images

    @Test fun theImageSchemeAsksForHttpsImagesOnly() {
        assertEquals("https://a.example/x.png?s=1", RemoteImageScheme.remoteUrl("nimbra-image:https://a.example/x.png?s=1"))
        for (link in listOf("nimbra-image:http://a.example/x.png", "nimbra-image:file:///etc/hosts", "nimbra-image:javascript:1", "https://a.example/x.png", "nimbra-image:https://")) {
            assertNull(link, RemoteImageScheme.remoteUrl(link))
        }
        assertEquals("image/png", RemoteImageScheme.mimeType(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D)))
        assertEquals("image/jpeg", RemoteImageScheme.mimeType(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals("image/gif", RemoteImageScheme.mimeType("GIF89a".toByteArray()))
        assertEquals("image/webp", RemoteImageScheme.mimeType("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray()))
        assertEquals("image/svg+xml", RemoteImageScheme.mimeType(" <svg xmlns='http://www.w3.org/2000/svg'/>".toByteArray()))
        assertEquals("application/octet-stream", RemoteImageScheme.mimeType("<html>".toByteArray()))
    }

    @Test fun theImageSchemeRefusesUntilImagesAreAllowed() = runTest {
        val fetched = mutableListOf<String>()
        val fetch: suspend (String) -> ByteArray? = { url ->
            fetched += url
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        }
        val url = "nimbra-image:https://a.example/x.png"
        assertEquals(RemoteImageScheme.Answer.Refused, RemoteImageScheme.answer(url, allowed = false, fetch))
        assertTrue(fetched.isEmpty())
        // Anything but Nimbra's scheme is refused, allowed or not.
        assertEquals(RemoteImageScheme.Answer.Refused, RemoteImageScheme.answer("https://a.example/x.png", allowed = true, fetch))
        val answer = RemoteImageScheme.answer(url, allowed = true, fetch)
        assertEquals("image/png", (answer as RemoteImageScheme.Answer.Image).mime)
        assertEquals(listOf("https://a.example/x.png"), fetched)
    }
}
