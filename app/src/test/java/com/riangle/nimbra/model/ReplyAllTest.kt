package com.riangle.nimbra.model

import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.message
import com.riangle.nimbra.model.FakeEngine.Companion.row
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When Reply all reaches anyone Reply does not (iOS: ParityDesignTests' reply-all tests). */
class ReplyAllTest {
    private val own = listOf("me@example.com", "alias@example.com")
    private val me = Person("Me", "me@example.com")
    private val alias = Person("Alias", "alias@example.com")
    private val ana = Person("Ana", "ana@example.com")
    private val ben = Person("Ben", "ben@example.com")

    private fun mail(
        from: Person,
        to: List<Person> = emptyList(),
        cc: List<Person> = emptyList(),
        bcc: List<Person> = emptyList(),
        replyTo: Person? = null,
    ): MailMessage = message("m1", from = from).copy(to = to, cc = cc, bcc = bcc, replyTo = replyTo)

    @Test fun theAccountsAddressesAndRepeatedAddressesReachNoOneElse() {
        val message = mail(
            ana,
            to = listOf(Person("Me", "ME@example.com"), Person("Alias", " ALIAS@example.com "), Person("Ana again", "ANA@example.com ")),
            cc = listOf(ana),
        )
        assertFalse(message.canReplyAll(own))
        assertTrue(message.copy(cc = message.cc + ben).canReplyAll(own))
    }

    @Test fun replyToIsWhomReplyAnswersAndBccShowsOnlyOnTheAccountsOwnMessage() {
        val reply = Person("Reply address", "reply@example.com")
        val message = mail(ana, to = listOf(me, reply), bcc = listOf(ben), replyTo = reply)
        assertFalse(message.canReplyAll(own))
        assertTrue(message.copy(cc = listOf(ben)).canReplyAll(own))
        val sent = mail(alias, to = listOf(ana))
        assertFalse(sent.canReplyAll(own))
        assertTrue(sent.copy(bcc = listOf(ben)).canReplyAll(own))
    }

    /** Reply on the account's own message already goes to all of its To (core's `composing.rs`). */
    @Test fun onTheAccountsOwnMessageOnlyCcOrBccBeyondItsToCount() {
        val sent = mail(me, to = listOf(ana, ben))
        assertFalse(sent.canReplyAll(listOf("me@example.com")))
        val again = sent.copy(cc = listOf(Person("Ben again", "BEN@example.com")))
        assertFalse(again.canReplyAll(listOf("me@example.com")))
        assertTrue(again.copy(cc = again.cc + Person("Carla", "carla@example.com")).canReplyAll(listOf("me@example.com")))
    }

    @Test fun theAccountsAddressesAreItsOwnAndItsAliases() {
        val account = imap.copy(aliases = listOf(Alias("alias@example.org", "Alias", fromGmail = false)))
        assertEquals(listOf("ana@example.org", "alias@example.org"), account.addresses)
    }

    /** Before its messages are read nothing is known: Reply all stays offered, as before. */
    @Test fun itIsUnknownUntilTheMessagesAreRead() {
        val key = ThreadKey("i1", "t1")
        val unread = AppState(allAccounts = listOf(imap), opened = mapOf(key to OpenedThread(row("t1"))))
        assertNull(unread.replyAllReachesOthers(key))
        val read = unread.copy(opened = mapOf(key to OpenedThread(row("t1"), listOf(mail(ben, to = listOf(Person("", "ana@example.org")), cc = listOf(ana))))))
        assertEquals(true, read.replyAllReachesOthers(key))
    }
}
