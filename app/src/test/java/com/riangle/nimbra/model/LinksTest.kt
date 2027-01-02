package com.riangle.nimbra.model

import com.riangle.nimbra.core.LinkedMessage
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Links to an email (`nimbra://message/…`): opened, never acted on, and copied. */
@OptIn(ExperimentalCoroutinesApi::class)
class LinksTest {
    private class Linked(val base: FakeEngine) : MailEngine by base {
        val found = mutableMapOf<String, LinkedMessage>()
        val asked = mutableListOf<String>()
        var failure: NimbraException? = null

        override fun findLinkedMessage(messageId: String): LinkedMessage? {
            asked += messageId
            failure?.let { throw it }
            return found[messageId]
        }

        override fun threadSummary(accountId: String, threadId: String): ThreadRow = FakeEngine.row(threadId).copy(subject = "Lunch")
    }

    private val link = "nimbra://message/a@x.test"

    @Test fun aLinkOpensItsConversationAndChangesNothing() = runTest {
        val engine = Linked(FakeEngine(listOf(gmail, gmail2)))
        engine.found["<a@x.test>"] = LinkedMessage("g2", "t9")
        val model = FakeEngine.model(engine, this)
        // The tap that starts the app waits for it to be open.
        model.openMessageLink(link)
        assertTrue(engine.asked.isEmpty())
        model.start()
        advanceUntilIdle()
        val key = ThreadKey("g2", "t9")
        assertEquals(key, model.state.value.notifications.notifiedThread)
        assertEquals("Lunch", model.state.value.thread(key)?.subject)
        assertEquals("g2", model.state.value.thread(key)?.accountId)
        assertNull(model.state.value.toast)
        assertFalse(engine.base.calls.any { it.startsWith("act") || it.startsWith("apply") })
    }

    @Test fun aMailtoLinkThatStartsTheAppWaitsForItToBeOpen() = runTest {
        val model = FakeEngine.model(FakeEngine(listOf(gmail)), this)
        model.openMailtoFromOutside("mailto:ben@example.com?subject=Lunch")
        assertNull(model.state.value.composer)
        model.openSettings()
        model.start()
        advanceUntilIdle()
        val composer = model.state.value.composer!!
        assertEquals(listOf("ben@example.com"), composer.to)
        assertEquals("Lunch", composer.subject)
        assertFalse(model.state.value.showsSettings)
    }

    @Test fun aLongTextGivenBesideALinkIsWhole() {
        val text = "plain words ".repeat(5_000)
        assertEquals(text, FakeFunctions().parseMailto(mailtoWith("mailto:", text = text))!!.body)
        // Never past what the engine reads.
        assertTrue(mailtoWith("mailto:", text = "\u65e5".repeat(60_000)).length < 256 * 1024)
    }

    @Test fun whatAnAppGivesBesideAMailtoLinkIsInTheMessage() {
        val functions = FakeFunctions()
        val bare = functions.parseMailto(
            mailtoWith("mailto:", listOf("ana@example.com", "ben@example.com"), listOf("cy@example.com"), listOf("di@example.com"), "Lunch & tea", "Friday?\n1 + 1 = 2"),
        )!!
        assertEquals(listOf("cy@example.com"), bare.cc)
        assertEquals(listOf("di@example.com"), bare.bcc)
        assertEquals("Lunch & tea", bare.subject)
        assertEquals("Friday?\n1 + 1 = 2", bare.body)
        // The link's own subject and text come first.
        assertEquals(
            "mailto:ana@example.com?Subject=Hi&cc=cy%40example.com&body=Text",
            mailtoWith("mailto:ana@example.com?Subject=Hi#top", cc = listOf("cy@example.com", " "), subject = "Lunch", text = "Text"),
        )
        assertEquals("mailto:?to=ana%40example.com&to=ben%40example.com", mailtoWith("mailto:", to = listOf("ana@example.com", "ben@example.com")))
        // Nothing beside it: the link as it came.
        assertEquals("mailto:ana@example.com", mailtoWith("mailto:ana@example.com", subject = ""))
    }

    @Test fun aLinkNoAccountHasSaysSo() = runTest {
        val model = FakeEngine.model(Linked(FakeEngine(listOf(gmail))), this)
        model.start()
        model.openMessageLink(link)
        runCurrentAll()
        assertEquals(Toast.What.LinkNotFound, model.state.value.toast?.what)
        assertNull(model.state.value.notifications.notifiedThread)
    }

    @Test fun aNewerVersionsLinkIsNotLookedFor() = runTest {
        val engine = Linked(FakeEngine(listOf(gmail)))
        val model = FakeEngine.model(engine, this)
        model.start()
        model.openMessageLink("nimbra://archive/a@x.test")
        runCurrentAll()
        assertEquals(Toast.What.LinkNotUnderstood, model.state.value.toast?.what)
        assertTrue(engine.asked.isEmpty())
    }

    @Test fun offlineIsNotTheSameAsNotFound() = runTest {
        val engine = Linked(FakeEngine(listOf(gmail)))
        val model = FakeEngine.model(engine, this)
        model.start()
        engine.failure = NimbraException.Offline()
        model.openMessageLink(link)
        runCurrentAll()
        assertEquals(MailError.Offline, model.state.value.alert)
        assertNull(model.state.value.toast)
    }

    @Test fun onlyNimbrasOwnSchemeIsItsLink() {
        assertTrue(isNimbraLink("nimbra://message/a"))
        assertTrue(isNimbraLink("NIMBRA:anything"))
        for (other in listOf("https://nimbra.me", "nimbra", "nimbra-sig:a", "nimbra-image:https://x", "mailto:nimbra:a")) {
            assertFalse(other, isNimbraLink(other))
        }
    }

    @Test fun theLinkCopiedIsTheLatestMessagesThatHasOne() = runTest {
        val base = FakeEngine(listOf(gmail))
        base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(FakeEngine.row("t1"))
        base.threads["t1"] = MailThread(
            "t1", listOf(FakeEngine.message("one@x.test"), FakeEngine.message("two@x.test"), FakeEngine.message("")),
        )
        val model = FakeEngine.model(base, this)
        model.start()
        assertEquals("nimbra://message/two@x.test", model.messageLink(ThreadKey("g1", "t1")))
    }

    private fun kotlinx.coroutines.test.TestScope.runCurrentAll() = testScheduler.runCurrent()
}
