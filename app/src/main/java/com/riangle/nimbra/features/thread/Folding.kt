package com.riangle.nimbra.features.thread

import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.model.id

/**
 * How a thread's messages show under its header: oldest first and the latest last, as the Mac
 * shows a conversation (or newest first, as Settings › Appearance may say); each folded to a
 * line or open. The latest is open until it is folded. (iOS: Folding.swift.)
 */
object Folding {
    /** The messages (oldest first, as a thread keeps them) in the order shown. */
    fun ordered(messages: List<MailMessage>, newestFirst: Boolean): List<MailMessage> =
        if (newestFirst) messages.reversed() else messages

    /**
     * The messages shown open, by id: the ones opened by hand, and the latest unless it was
     * folded. A message alone is always open: only a conversation folds.
     */
    fun open(messages: List<MailMessage>, expanded: Set<String>, latestFolded: Boolean): Set<String> {
        val latest = messages.lastOrNull() ?: return expanded
        if (latestFolded && folds(messages)) return expanded
        return expanded + latest.id
    }

    /** Whether its messages fold: a conversation of two or more. */
    fun folds(messages: List<MailMessage>): Boolean = messages.size > 1
}
