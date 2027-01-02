package com.riangle.nimbra.model

import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.ProtonPlace
import com.riangle.nimbra.core.RoleFolder

/**
 * What deleting one of an account's labels or folders does to the mail in it, which the
 * question says before and the toast after, as the Mac does (iOS: LabelDeletion.swift). The
 * screens word it (`LabelEditing`).
 */
enum class LabelDeletion {
    /** A Gmail label: its mail stays. */
    GmailLabel,

    /** A JMAP label: its mail stays (the engine files what only that label held). */
    ServerLabel,

    /** A tag of an IMAP server, a keyword on its messages: they stay. */
    Tag,

    /** Proton Mail Bridge's: a label's mail stays, and a folder's stays in All Mail. */
    ProtonLabel,
    ProtonFolder,

    /** A folder of an IMAP or Microsoft account: the server deletes the mail in it too. */
    FolderWithMail,
    ;

    companion object {
        /**
         * Whether an account signed in to with a password is on Gmail's servers, where folders
         * are labels. The engine names no Trash or Sent of theirs, as it does of any other
         * server's, so a Gmail address read from another server is not taken for one. [roles]
         * are those known once the server has listed its folders.
         */
        fun isGmail(email: String, roles: List<RoleFolder>): Boolean {
            val domain = email.lowercase().substringAfterLast('@')
            return (domain == "gmail.com" || domain == "googlemail.com") && roles.all { it.serverLabelId == null }
        }

        /**
         * The labels among [listed] that an account with folders keeps the mail of, by id: on
         * Gmail's servers ([onGmail]), all of them.
         */
        fun keepingMail(listed: List<Label>, onGmail: Boolean): Map<String, LabelDeletion> = buildMap {
            for (label in listed) {
                val kept = when {
                    onGmail -> GmailLabel
                    label.tag -> Tag
                    label.proton == null -> null
                    label.proton == ProtonPlace.FOLDERS -> ProtonFolder
                    else -> ProtonLabel
                }
                if (kept != null) put(label.id, kept)
            }
        }
    }
}
