package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.ThreadRow
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The mail the previews, the tests and the demo launch (`--ez signedIn true`) show: the same
 * threads as the Figma frames and the iOS app's `SampleData`. [SampleEngine] serves it as
 * the engine would. Never shown to someone who signed in.
 */
object SampleData {
    val me = Person("Luan Gjokaj", "luan@riangle.com")
    val mira = Person("Mira Kovač", "mira@northwind.studio")
    val jonah = Person("Jonah Reyes", "jonah@northwind.studio")
    val ana = Person("Ana Petrović", "ana@northwind.studio")
    val stripe = Person("Stripe", "payouts@stripe.com")
    val linear = Person("Linear", "notifications@linear.app")
    val elena = Person("Elena Brooks", "elena@northwind.studio")

    /** A Gmail account (with the split inbox) and one with its own servers. */
    val work = Account(id = "sample-work", email = "luan@riangle.com", kind = AccountKind.GMAIL, isDefault = true, aliases = emptyList())
    val personal = Account(id = "sample-personal", email = "luan@example.com", kind = AccountKind.IMAP, isDefault = false, aliases = emptyList())
    val accounts = listOf(work, personal)

    /** A sample thread: its row, its messages, its account and its Gmail category. */
    data class Item(
        val account: Account,
        val row: ThreadRow,
        val thread: MailThread,
        val category: SplitCategory?,
        /** Its labels, by name (the row has their ids). */
        val labels: List<String> = emptyList(),
    )

    /** Times are today's (9:41 and earlier) or this week's. */
    fun mail(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<Item> {
        fun at(hour: Int, minute: Int) = today.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()
        fun daysAgo(days: Long, hour: Int = 10) =
            today.minusDays(days).atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
        return listOf(
            item(
                work, "launch", "Q4 launch plan, final review", SplitCategory.PRIMARY,
                labels = listOf("Needs reply", "Product", "Due Fri"), unread = true, attachments = true,
                messages = listOf(
                    message(mira, listOf(me, jonah), daysAgo(2), "First pass of the deck. Timeline still says Nov 28, fixing now."),
                    message(jonah, listOf(mira, me), daysAgo(1), "Numbers look right to me. Looping Luan in for final sign-off."),
                    message(
                        mira, listOf(me, jonah), at(9, 41),
                        "Hi Luan,\n\nFinal deck is attached with the updated timeline. We pushed the public launch to " +
                            "December 9, so the new onboarding flow gets one more round of testing.\n\nTwo things before " +
                            "Friday: the pricing tiers on slide 14, and a date for the press embargo.",
                    ),
                ),
            ),
            item(
                work, "payout", "November payout", SplitCategory.UPDATES, unread = true,
                messages = listOf(message(stripe, listOf(me), at(9, 12), "€24,180.00 arrives Nov 22 in your account ending 4421.")),
            ),
            item(
                work, "audit", "Component audit", SplitCategory.PRIMARY, unread = true,
                messages = listOf(
                    message(elena, listOf(jonah), daysAgo(1), "Can you look at the menus before the review?"),
                    message(jonah, listOf(me), at(8, 47), "Two edge cases with focus rings in dark mode, and the menu spacing."),
                ),
            ),
            item(
                work, "offsite", "Lisbon offsite", SplitCategory.PRIMARY, labels = listOf("Travel"), attachments = true,
                messages = listOf(message(ana, listOf(me), at(7, 38), "Flights booked. Everyone lands Thursday afternoon, dinner at eight.")),
            ),
            item(
                work, "issues", "3 issues assigned", SplitCategory.UPDATES,
                messages = listOf(message(linear, listOf(me), at(7, 2), "NIM-214 Command palette fuzzy matching, and two more for this cycle.")),
            ),
            item(
                personal, "moodboard", "Nimbra moodboard", null,
                messages = listOf(message(elena, listOf(me), daysAgo(3), "Pulled a few more references for the aurora, see the board.")),
            ),
        )
    }

    // Mailboxes (iOS: SampleData+Mailboxes.swift): the mail outside the inboxes, as the
    // 06 · Mailboxes and 11 · mailbox frames show it.

    val tap = Person("TAP Air Portugal", "booking@flytap.com")
    val airbnb = Person("Airbnb", "automated@airbnb.com")

    /** Each account's labels, in Gmail's order (by name) as 15 · Labels lists them. */
    val labels: Map<String, List<String>> = mapOf(
        work.id to listOf("Product", "Needs reply", "Due Fri", "Design", "Finance", "Finance/Investing", "Finance/Investing/Bonds", "Finance/Taxes", "Travel"),
        personal.id to listOf("Travel"),
    )

    /** Each account's blocked senders (12 · Blocked senders). */
    val blocked: Map<String, List<String>> = mapOf(
        work.id to listOf("hello@dealsdaily.co", "news@growthweekly.io"),
        personal.id to listOf("kai@brenner.io"),
    )

    /** A label's id, as the sample engine names it (Gmail's are opaque, `Label_…`). */
    fun labelId(name: String) = "Label_$name"

    /** A sample thread kept in one mailbox other than the inbox: Drafts, Sent or Done. */
    data class Filed(val item: Item, val mailbox: Mailbox)

    /**
     * Drafts, sent mail with reminders on it, and Done. In Sent and Drafts the row names who
     * it is to, as the engine's rows do.
     */
    fun filed(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<Filed> {
        fun at(days: Long, hour: Int, minute: Int = 0) =
            today.minusDays(days).atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()
        fun filed(
            account: Account, id: String, subject: String, who: Person?, snippet: String, timestampMs: Long,
            mailbox: Mailbox, labels: List<String> = emptyList(),
        ): Filed {
            val own = mailbox == Mailbox.Drafts || mailbox == Mailbox.Sent
            val from = if (own) me else who ?: me
            val text = snippet.removePrefix("You: ")
            val base = item(account, id, subject, null, listOf(message(from, listOfNotNull(if (own) who else me), timestampMs, text)), labels)
            val row = base.row.copy(
                sender = who?.name.orEmpty(),
                senderAddress = who?.address,
                snippet = snippet,
                labels = labels.map(::labelId),
            )
            return Filed(base.copy(row = row), mailbox)
        }
        return listOf(
            filed(work, "draft-launch", "Re: Q4 launch plan", mira,
                "Looks great, signing off now. One note on slide 14: let\u2019s keep the annual discount at 20%.", at(0, 9, 52), Mailbox.Drafts),
            filed(work, "draft-audit", "Re: Component audit", jonah,
                "Both fixed. The focus ring now follows the accent in dark mode.", at(1, 17, 20), Mailbox.Drafts),
            filed(work, "draft-holiday", "Holiday plans", null,
                "Thinking about the last week of December, somewhere warm.", at(2, 21, 5), Mailbox.Drafts),
            filed(work, "sent-launch", "Q4 launch plan", mira,
                "You: Signing off now. One note on slide 14 about the annual discount.", at(0, 9, 58), Mailbox.Sent),
            filed(work, "sent-audit", "Component audit", jonah,
                "You: Sending the two dark mode fixes tomorrow morning.", at(0, 8, 55), Mailbox.Sent),
            filed(work, "sent-offsite", "Lisbon offsite", ana,
                "You: Can you book the dinner for eight? I will send the list.", at(1, 18, 10), Mailbox.Sent, listOf("Travel")),
            filed(work, "kickoff", "Kickoff notes", elena,
                "Notes from Monday are in the doc. Owners next to every item.", at(5, 11), Mailbox.Done),
            filed(personal, "tap", "Your booking TP1351", tap,
                "Lisbon, December 3. Check-in opens 36 hours before you fly.", at(3, 10), Mailbox.Done, listOf("Travel")),
            filed(personal, "airbnb", "Reservation confirmed", airbnb,
                "Alfama loft, December 3 to 6. Your host is In\u00eas.", at(8, 10), Mailbox.Done, listOf("Travel")),
        )
    }

    /** The reminders on sent mail (11 · Reminders): back at 8:00 if nobody replies by then. */
    fun reminders(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<SnoozedThread> {
        fun morning(days: Long) = today.plusDays(days).atTime(LocalTime.of(8, 0)).atZone(zone).toInstant().toEpochMilli()
        return filed(today, zone).filter { it.mailbox == Mailbox.Sent }.mapIndexed { index, filed ->
            val row = filed.item.row
            SnoozedThread(
                threadId = row.id, accountId = filed.item.account.id, untilMs = morning(if (index < 2) 1 else 5),
                onlyIfNoReply = true, subject = row.subject, sender = row.sender, snippet = row.snippet,
            )
        }
    }

    private fun item(
        account: Account,
        id: String,
        subject: String,
        category: SplitCategory?,
        messages: List<MailMessage>,
        labels: List<String> = emptyList(),
        unread: Boolean = false,
        attachments: Boolean = false,
    ): Item {
        val latest = messages.last()
        val row = ThreadRow(
            id = id,
            accountId = account.id,
            sender = latest.from.name,
            senderAddress = latest.from.address,
            subject = subject,
            snippet = latest.snippet,
            timestampMs = latest.timestampMs,
            messageCount = messages.size.toUInt(),
            unread = unread,
            starred = false,
            labels = listOf("INBOX") + listOfNotNull(category?.labelId) + labels.map(::labelId),
            participants = messages.map { it.from.name.substringBefore(' ') }.distinct().joinToString(", "),
            loaded = true,
            brandDomain = null,
            authenticity = Authenticity.PASS,
            hasAttachments = attachments,
        )
        return Item(account, row, MailThread(id, messages), category, labels)
    }

    private fun message(from: Person, to: List<Person>, timestampMs: Long, body: String) = MailMessage(
        key = "$timestampMs",
        from = from,
        to = to,
        cc = emptyList(),
        bcc = emptyList(),
        replyTo = null,
        sender = from.name,
        address = from.address,
        others = emptyList(),
        messageId = "<$timestampMs@sample.nimbra>",
        timestampMs = timestampMs,
        snippet = body.replace('\n', ' ').replace(Regex(" +"), " ").take(140),
        blocks = emptyList(),
        text = body,
        html = null,
        attachments = emptyList(),
        unsubscribe = null,
        authenticity = Authenticity.PASS,
        ownCopy = false,
    )
}
