package com.riangle.nimbra.model

import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.SendOutcome
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The demo launch's composer and toasts, for screenshots of the 04, 13 and 14 frames (iOS:
// AppModel+ComposeDemo.swift). Debug builds only: `--es compose new|reply|attachments|
// suggestions|from|from-alias|send-later|signature-edited|draft-gone`, `--es toast undo|offline` (with `--ez offline true`
// the sample engine is offline: sends wait for the connection).

/** What `--es compose` asks the composer to show at launch. */
enum class ComposeDemo(val launchName: String) {
    New("new"),
    Reply("reply"),
    Attachments("attachments"),
    Suggestions("suggestions"),
    From("from"),
    /** The From menu with the work account's alias picked (13 · Compose · From · Aliases). */
    FromAlias("from-alias"),
    SendLater("send-later"),
    /** The signature edited for this message alone: its handle says Edited. */
    SignatureEdited("signature-edited"),
    /** A draft deleted (or sent, with `--es draftState sent`) from another device while it is open (`checkDraft`). */
    DraftGone("draft-gone");

    companion object {
        /** The demo asked for at launch; set by the activity in debug builds only. */
        var launch: ComposeDemo? = null

        fun named(name: String?): ComposeDemo? = entries.firstOrNull { it.launchName == name }
    }
}

/** Opens the composer and shows the toast the demo launch asked for ([toast]: "undo" or "offline"). */
fun AppModel.startComposeDemo(toast: String?) {
    ComposeDemo.launch?.let { demo ->
        val composer = Composer(if (demo == ComposeDemo.New) Composer.Kind.New else Composer.Kind.Reply, SampleData.work.id, functions)
        if (demo != ComposeDemo.New) {
            composer.to = listOf(SampleData.mira.address)
            composer.subject = "Re: Q4 launch plan"
            val text = "Looks great, signing off now. One note on slide 14: let’s keep the annual discount at 20%."
            composer.written = "<div>$text</div>"
            composer.text = text
        }
        val signature = "<div>Luan Gjokaj</div><div>UX Engineer &amp; Designer</div><div>nimbra.me</div>"
        composer.signature = Composer.Signature("sample-signature-work", signature, saved = signature)
        if (demo == ComposeDemo.SignatureEdited) {
            // The Work signature with its title left out, for this message only.
            val work = SampleData.signatures[0]
            composer.signature = Composer.Signature(work).copy(html = work.html.replace("<div>UX Engineer &amp; Designer</div>", ""))
        }
        if (demo == ComposeDemo.Attachments) {
            composer.files = listOf(
                Composer.File("Q4-Launch-Plan.pdf", "application/pdf", ByteArray(4_200_000)),
                Composer.File("Pricing-tiers.png", "image/png", ByteArray(860_000)),
            )
        }
        if (demo == ComposeDemo.Suggestions) composer.typingTo = "jo"
        if (demo == ComposeDemo.FromAlias) composer.alias = SampleData.gmailAliases.first()
        _state.update { it.copy(composer = composer) }
        if (demo == ComposeDemo.DraftGone) {
            // Last in Drafts a minute ago, and not there now: asked once the engine is open.
            composer.draftId = "draft-gone"
            composer.inDraftsAt = now() - 60_000
            work.launch {
                delay(2_000)
                checkDraft(composer)
            }
        }
    }
    when (toast) {
        "undo" -> {
            val start = now()
            show(Toast(Toast.What.Sending, durationMs = null, undoSend = -1, countdown = start..start + 10_000))
        }
        "offline" -> {
            _state.update { it.copy(isOffline = true, waitingMessages = it.waitingMessages + (SampleData.work.id to 2)) }
            // Two messages wait in the sample engine, so the catch-ups keep them waiting.
            for (subject in listOf("Q4 launch plan", "Coffee next week?")) {
                val message = OutgoingMessage(SampleData.mira.address, "", "", subject, "", null, emptyList(), emptyList(), null)
                host?.engine?.waitForConnection(SampleSend(SampleData.work.id, message, 0) { SendOutcome.WaitingForConnection })
            }
            show(Toast(Toast.What.WaitingForConnection(kept = true), durationMs = null))
        }
    }
}
