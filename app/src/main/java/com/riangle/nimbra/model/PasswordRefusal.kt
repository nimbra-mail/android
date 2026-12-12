package com.riangle.nimbra.model

import com.riangle.nimbra.engine.MailError

/**
 * A password the server did not take, as IMAP setup and Sign in again show it: what to do,
 * and, when only an app password will do, the help page on making one.
 */
data class PasswordRefusal(val message: Words, val help: String? = null) {
    companion object {
        /** A refused password: what [ImapSetup.message] says, with the provider's help page. */
        fun of(error: MailError) = PasswordRefusal(ImapSetup.message(error), error.appPasswordHelp)

        /** An API token a JMAP server did not take: the engine's reason when it gives one. */
        fun token(error: MailError) = PasswordRefusal(ImapSetup.tokenMessage(error))
    }
}
