package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.BlockKind
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.TextBlock
import com.riangle.nimbra.core.TextSpan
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
    val noor = Person("Noor Haddad", "noor@northwind.studio")

    /** People the address suggestions offer (13 · Compose · Suggestions). */
    val joana = Person("Joana Silva", "joana@riangle.com")
    val jordan = Person("Jordan Pike", "jordan@pike.dev")

    /**
     * The work account's verified "Send mail as" addresses in Gmail: one Gmail sends, one on
     * another domain it sends too (so it may be treated as spam), and one it sends through that
     * domain's own server.
     */
    val gmailAliases = listOf(
        Alias("info@riangle.com", "Luan Gjokaj", fromGmail = true),
        Alias("luan@gjokaj.dev", "Luan Gjokaj", fromGmail = true, replyTo = "desk@gjokaj.dev", gmailSignature = true, unaligned = true),
        Alias("studio@gjokaj.dev", "Gjokaj Studio", fromGmail = true, relay = "smtp.gjokaj.dev"),
    )

    /** A Gmail account (with the split inbox) and one with its own servers. */
    val work = Account(
        id = "sample-work", email = "luan@riangle.com", kind = AccountKind.GMAIL, isDefault = true, aliases = gmailAliases,
        replyTo = "hello@riangle.com", gmailSignature = true,
    )
    val personal = Account(
        id = "sample-personal", email = "luan@example.com", kind = AccountKind.IMAP, isDefault = false,
        aliases = listOf(Alias("hello@example.com", "Luan Gjokaj", fromGmail = false)),
        nickname = "Personal", color = "#16a766",
    )
    val accounts = listOf(work, personal)

    /**
     * A third account with no mail, for the demo launch's Spaces (`--ez sampleSpaces true`):
     * Side project's, so every Space has an account (iOS: `SampleData.press`).
     */
    val press = Account(id = "sample-press", email = "press@riangle.com", kind = AccountKind.IMAP, isDefault = false, aliases = emptyList(), nickname = "Press")

    /** The accounts of the demo launch with Spaces ([SampleSpaces.sample]). */
    val spaced = listOf(work, personal, press)

    /** The signatures Settings starts with: two for the work account. */
    val signatures = listOf(
        SignatureInfo(
            "sample-signature-work", work.id, "Work",
            "<div>Luan Gjokaj</div><div>UX Engineer &amp; Designer</div><div><a href=\"https://nimbra.me\">nimbra.me</a></div>", true,
        ),
        SignatureInfo("sample-signature-short", work.id, "Short", "<div>Luan</div>", false),
    )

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
                    // New since the thread was last read: it opens on these (`Folding.opening`).
                    message(jonah, listOf(mira, me), daysAgo(1), "Numbers look right to me. Looping Luan in for final sign-off.", unread = true),
                    message(
                        mira, listOf(me, jonah), at(9, 41), unread = true, security = SampleSecurity.miras, body =
                        "Hi Luan,\n\nFinal deck is attached with the updated timeline. We pushed the public launch to " +
                            "December 9, so the new onboarding flow gets one more round of testing.\n\nTwo things before " +
                            "Friday: the pricing tiers on slide 14, and a date for the press embargo.",
                        cc = listOf(ana),
                        replyTo = Person("", "launch@northwind.studio"),
                        files = listOf(SampleFile("Q4-Launch-Plan.pdf", "application/pdf", 4_200_000u)),
                    ),
                ),
            ),
            item(
                work, "payout", "November payout", SplitCategory.UPDATES, unread = true,
                messages = listOf(
                    message(
                        stripe, listOf(me), at(9, 12), "€24,180.00 arrives Nov 22 in your account ending 4421.", unread = true,
                        html = payoutHtml, blocks = payoutBlocks, unsubscribe = "https://example.com/unsubscribe",
                    ),
                ),
            ),
            item(
                work, "audit", "Component audit", SplitCategory.PRIMARY, unread = true,
                messages = listOf(
                    message(
                        elena, listOf(jonah), daysAgo(1), "Can you look at the menus before the review?",
                        files = listOf(SampleFile("OpenPGP_0xC49F06A15DE7B813.asc", "application/pgp-keys", 3_180u)),
                    ),
                    message(jonah, listOf(me), at(8, 47), "Two edge cases with focus rings in dark mode, and the menu spacing.", unread = true, security = SampleSecurity.jonahs),
                ),
            ),
            item(
                work, "offsite", "Lisbon offsite", SplitCategory.PRIMARY, labels = listOf("Travel"), attachments = true, starred = true,
                messages = listOf(
                    message(
                        ana, listOf(me), at(7, 38), "Flights booked. Everyone lands Thursday afternoon, dinner at eight.",
                        // The reader's text with a remote image (Settings › Show images in reader mode).
                        blocks = listOf(
                            TextBlock(BlockKind.Paragraph, 0u, "Flights booked. Everyone lands Thursday afternoon, dinner at eight.", emptyList()),
                            TextBlock(BlockKind.Image("https://images.example.com/lisbon-dinner.jpg", "The restaurant in Alfama"), 0u, "", emptyList()),
                        ),
                        files = listOf(
                            SampleFile("Lisbon-Itinerary.pdf", "application/pdf", 320_000u),
                            // A calendar invitation: Add to Calendar (`CalendarInvite`).
                            SampleFile("Offsite-dinner.ics", "text/calendar", 1_000u),
                        ),
                    ),
                ),
            ),
            // A long conversation: its middle folds into one line (Folding.hidden).
            item(
                work, "website", "Website copy, round two", SplitCategory.PRIMARY, labels = listOf("Product"),
                messages = listOf(
                    message(mira, listOf(me, jonah), daysAgo(4), "Pasted the new hero line and the three feature blurbs into the doc."),
                    message(jonah, listOf(mira, me), daysAgo(4, 15), "The second blurb runs long on mobile. Can we cut it to one sentence?"),
                    message(noor, listOf(mira, jonah, me), daysAgo(3), "Legal is fine with everything except the word \"unlimited\" on pricing."),
                    message(mira, listOf(jonah, noor, me), daysAgo(3, 16), "Swapped it for \"generous\". Jonah, shorter blurb is in."),
                    message(me, listOf(mira, jonah, noor), daysAgo(2), "Reads well. One more pass on the download page and we ship it."),
                    message(jonah, listOf(mira, noor, me), daysAgo(1), "Download page is updated, screenshots too."),
                    message(mira, listOf(jonah, noor, me), daysAgo(1, 17), "Merged. It goes live with Thursday's deploy, thanks all."),
                ),
            ),
            item(
                work, "issues", "3 issues assigned", SplitCategory.UPDATES,
                messages = listOf(message(linear, listOf(me), at(7, 2), "NIM-214 Command palette fuzzy matching, and two more for this cycle.")),
            ),
            item(
                personal, "moodboard", "Nimbra moodboard", null, attachments = true,
                messages = listOf(
                    message(
                        elena, listOf(me), daysAgo(3), "Pulled a few more references for the aurora, see the board.",
                        files = listOf(
                            SampleFile("Aurora-references.pdf", "application/pdf", 1_800_000u),
                            // Named by a machine: Search calls it as its mail.
                            SampleFile("image001.png", "image/png", 240_000u),
                        ),
                    ),
                ),
            ),
        )
    }

    /** The demo with mail grouped by sender: two more from Stripe, so one sender has several to share a row. */
    fun groupedMail(now: Long = System.currentTimeMillis()): List<Item> = listOf(
        item(
            work, "stripe0", "Your invoice is ready", SplitCategory.PRIMARY, unread = true,
            messages = listOf(message(stripe, listOf(me), now - 3_600_000, "Your invoice is ready", unread = true)),
        ),
        item(
            work, "stripe1", "Payout schedule updated", SplitCategory.PRIMARY,
            messages = listOf(message(stripe, listOf(me), now - 90_000_000, "Payout schedule updated")),
        ),
    )

    // Reading

    /**
     * The payout notice as HTML (a light, table-laid email with a remote picture and a link):
     * what the Thread screen shows in the mail view.
     */
    val payoutHtml = """
        <html><body style="background:#f6f9fc;margin:0">
        <table width="600" cellpadding="0" cellspacing="0" style="margin:0 auto;background:#ffffff;border:1px solid #e3e8ee;border-radius:8px">
        <tr><td style="padding:32px 40px 8px"><img src="https://images.example.com/payout.png" width="520" height="120" alt="Payout"></td></tr>
        <tr><td style="padding:16px 40px;font:16px/24px -apple-system,Helvetica,Arial,sans-serif;color:#414552">
        <h1 style="font-size:24px;color:#1a1b25;margin:0 0 12px">Your payout is on its way</h1>
        <p>€24,180.00 arrives <b>Nov 22</b> in your account ending 4421.</p>
        <p><a href="https://example.com/payouts/po_1" style="display:inline-block;background:#635bff;color:#ffffff;padding:10px 18px;border-radius:6px;text-decoration:none">View payout</a></p>
        <p style="color:#8792a2;font-size:13px">You get this because payout notices are on for your account.</p>
        </td></tr></table></body></html>
    """.trimIndent()

    /** The payout notice as the engine's reader blocks: what the reader view shows of it. */
    val payoutBlocks: List<TextBlock> = listOf(
        TextBlock(BlockKind.Image("https://images.example.com/payout.png", "Payout"), 0u, "", emptyList()),
        TextBlock(BlockKind.Heading(1u), 0u, "Your payout is on its way", emptyList()),
        // "Nov 22" starts at byte 21: "€" is three bytes.
        TextBlock(BlockKind.Paragraph, 0u, "€24,180.00 arrives Nov 22 in your account ending 4421.", listOf(TextSpan(21u, 27u, true, false, false, null))),
        TextBlock(BlockKind.Paragraph, 0u, "View payout", listOf(TextSpan(0u, 11u, false, false, false, "https://example.com/payouts/po_1"))),
        TextBlock(BlockKind.Paragraph, 0u, "You get this because payout notices are on for your account.", emptyList()),
    )

    /** A file on a sample message: its name, type and size. */
    data class SampleFile(val name: String, val mime: String, val size: ULong)

    // Mailboxes (iOS: SampleData+Mailboxes.swift): the mail outside the inboxes, as the
    // 06 · Mailboxes and 11 · mailbox frames show it.

    val tap = Person("TAP Air Portugal", "booking@flytap.com")
    val airbnb = Person("Airbnb", "automated@airbnb.com")
    val prize = Person("Rewards Desk", "rewards@prize-desk.example")

    /** Each account's labels, in Gmail's order (by name) as 15 · Labels lists them. */
    val labels: Map<String, List<String>> = mapOf(
        work.id to listOf("Product", "Needs reply", "Due Fri", "Design", "Finance", "Finance/Investing", "Finance/Investing/Bonds", "Finance/Taxes", "Travel"),
        personal.id to listOf("Travel"),
    )

    /** The colours the sample labels have, by account then label name (as Gmail keeps them). */
    val labelColors: Map<String, Map<String, String>> = mapOf(
        work.id to mapOf("Product" to "#4a86e8", "Needs reply" to "#fb4c2f", "Finance" to "#16a766", "Travel" to "#ffad47"),
    )

    /** The first mail of people the user does not know, which waits for an answer in Gatekeeper. */
    fun waiting(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<Item> {
        fun at(days: Long, hour: Int, minute: Int) =
            today.minusDays(days).atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()
        fun first(account: Account, id: String, name: String, address: String, subject: String, timestampMs: Long, body: String) = item(
            account, id, subject, if (account.kind == AccountKind.GMAIL) SplitCategory.PRIMARY else null, unread = true,
            messages = listOf(message(Person(name, address), listOf(Person("Luan Gjokaj", account.email)), timestampMs, body, unread = true)),
        )
        return listOf(
            first(
                work, "waiting-talk", "Nora Weiss", "nora.weiss@example.com", "Question about your talk", at(0, 9, 32),
                "Hi Luan,\n\nI was in the second row on Thursday and had one more question about how you handle offline mail." +
                    "\n\nWould you have ten minutes next week?\n\nNora",
            ),
            first(
                work, "waiting-booking", "Hotel Aurora", "desk@aurora.example.com", "Your booking in Lisbon", at(0, 8, 15),
                "Hello,\n\nYour two rooms are booked from December 9 to 12. Breakfast is included." +
                    "\n\nLet us know when you plan to arrive.",
            ),
            first(
                personal, "waiting-quote", "Studio Delta", "team@delta.example.com", "Quote for the spring campaign", at(0, 7, 50),
                "Hello,\n\nHere is the quote you asked for on our site. It covers the shoot and two rounds of edits." +
                    "\n\nIt stays valid until the end of January.",
            ),
            first(
                work, "waiting-leads", "BestPrice Leads", "sales@leads.example.com", "Grow your sales by 300%", at(1, 16, 20),
                "Hi there,\n\nI noticed your website could be getting a lot more visitors." +
                    "\n\nCan I send you our price list?",
            ),
        )
    }

    /** Each account's blocked senders (12 · Blocked senders). */
    val blocked: Map<String, List<String>> = mapOf(
        work.id to listOf("hello@dealsdaily.co", "news@growthweekly.io"),
        personal.id to listOf("kai@brenner.io"),
    )

    /**
     * Unread conversations in each account's own folders and labels, outside the inbox
     * (`countUnreadElsewhere`, for the badge of all folders).
     */
    val unreadElsewhere: Map<String, UInt> = mapOf(work.id to 3u, personal.id to 1u)

    /** A label's id, as the sample engine names it (Gmail's are opaque, `Label_…`). */
    fun labelId(name: String) = "Label_$name"

    /** A sample thread kept in one mailbox other than the inbox: Drafts, Sent, Done, Trash or Spam. */
    data class Filed(val item: Item, val mailbox: Mailbox)

    /**
     * Drafts, sent mail with reminders on it, Done, Trash and Spam. In Sent and Drafts the row
     * names who it is to, as the engine's rows do.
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
                recipients = if (own) listOfNotNull(who) else base.row.recipients,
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
            // Search's Trash and Spam switch finds these.
            filed(work, "trash-launch", "Q4 launch plan, first draft", mira,
                "The first pass at the deck. Superseded by the final one.", at(9, 15), Mailbox.Trash),
            filed(work, "spam-prize", "Your Q4 launch reward is waiting", prize,
                "Claim your reward before Friday. Click the link to confirm your details.", at(2, 4, 12), Mailbox.Spam),
        )
    }

    /**
     * The demo's drafts as Drafts opens them: the reply to Mira as Gmail's web app saves one (its
     * own wrapper, then the quote with its "On … wrote:" line), the others plain.
     */
    fun draft(threadId: String): DraftMessage? = when (threadId) {
        "draft-launch" -> {
            val quoted = "On Thu, 26 Nov 2026 at 09:41, Mira Kova\u010d <${mira.address}> wrote:\n> Final deck is attached with the updated timeline."
            val quote = "<div class=\"gmail_quote gmail_quote_container\"><div dir=\"ltr\" class=\"gmail_attr\">On Thu, 26 Nov 2026 at 09:41, " +
                "Mira Kova\u010d &lt;${mira.address}&gt; wrote:<br></div><blockquote class=\"gmail_quote\"><div>Final deck is attached " +
                "with the <b>updated timeline</b>.</div></blockquote></div>"
            val written = "Looks great, signing off now. One note on slide 14: let\u2019s keep the annual discount at 20%."
            DraftMessage(
                id = threadId, threadId = threadId, to = mira.address, cc = "", bcc = "", subject = "Re: Q4 launch plan",
                body = "$written\n\n$quoted", quoted = quoted, html = "<div dir=\"ltr\"><div>$written</div></div><br>$quote",
                attachments = emptyList(), reply = null, from = null,
            )
        }
        "draft-audit" -> plainDraft(threadId, jonah.address, "Re: Component audit", "Both fixed. The focus ring now follows the accent in dark mode.")
        "draft-holiday" -> plainDraft(threadId, "", "Holiday plans", "Thinking about the last week of December, somewhere warm.")
        else -> null
    }

    private fun plainDraft(id: String, to: String, subject: String, written: String) = DraftMessage(
        id = id, threadId = id, to = to, cc = "", bcc = "", subject = subject, body = written, quoted = null,
        html = "<div dir=\"ltr\"><div>$written</div></div>", attachments = emptyList(), reply = null, from = null,
    )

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
        starred: Boolean = false,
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
            starred = starred,
            labels = listOf("INBOX") + listOfNotNull(category?.let { InboxSplit.of(Mailbox.Split(it)) }?.labelIds?.first()) + labels.map(::labelId),
            participants = messages.map { it.from.name.substringBefore(' ') }.distinct().joinToString(", "),
            loaded = true,
            brandDomain = null,
            authenticity = Authenticity.PASS,
            hasAttachments = attachments,
            senders = messages.asReversed().map { it.from }.distinctBy { it.address.lowercase() },
            recipients = (latest.to + latest.cc).distinctBy { it.address.lowercase() },
        )
        return Item(account, row, MailThread(id, messages), category, labels)
    }

    private fun message(
        from: Person,
        to: List<Person>,
        timestampMs: Long,
        body: String,
        cc: List<Person> = emptyList(),
        replyTo: Person? = null,
        html: String? = null,
        blocks: List<TextBlock> = emptyList(),
        unsubscribe: String? = null,
        files: List<SampleFile> = emptyList(),
        unread: Boolean = false,
        security: MessageSecurity? = null,
    ): MailMessage {
        val id = "<$timestampMs@sample.nimbra>"
        // What the user wrote is the account's own copy (its Sent or Drafts), with no check.
        val own = accounts.any { it.email.equals(from.address, ignoreCase = true) }
        return MailMessage(
            key = "$timestampMs",
            from = from,
            to = to,
            cc = cc,
            bcc = emptyList(),
            replyTo = replyTo,
            sender = from.name,
            address = from.address,
            others = (to + cc).map { it.address },
            messageId = id,
            timestampMs = timestampMs,
            snippet = body.replace('\n', ' ').replace(Regex(" +"), " ").take(140),
            blocks = blocks,
            text = body,
            html = html,
            attachments = files.map { AttachmentInfo(messageId = id, attachmentId = it.name, name = it.name, mime = it.mime, size = it.size) },
            unsubscribe = unsubscribe,
            authenticity = if (own) Authenticity.UNKNOWN else Authenticity.PASS,
            ownCopy = own,
            unread = unread,
            security = security,
        )
    }
}
