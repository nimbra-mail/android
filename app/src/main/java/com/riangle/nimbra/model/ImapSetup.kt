package com.riangle.nimbra.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AppPasswordProvider
import com.riangle.nimbra.core.Discovery
import com.riangle.nimbra.core.JmapDiscovery
import com.riangle.nimbra.core.MailServer
import com.riangle.nimbra.core.MailServers
import com.riangle.nimbra.core.ServerSecurity
import com.riangle.nimbra.core.isEmailAddress
import com.riangle.nimbra.engine.MailError

/**
 * 10 · IMAP setup, step by step: the address and password; then Nimbra finds the servers
 * and checks the password on both; the servers typed in when they could not be found (or
 * the person chose to); and what went wrong, in words to act on.
 *
 * An address with a JMAP server goes in over it: once the address is typed, [lookUpJmap]
 * asks for one. Fastmail's signs in with an API token, so the form takes a token; any other
 * server's (Stalwart's, say) with the password, or an API key where it makes them. The person
 * may still choose IMAP instead.
 *
 * The Gmail form ([gmail]) is the same steps for a Gmail address with an app password, while
 * Google's sign-in is closed to new accounts: Gmail has no JMAP, and its servers are known.
 *
 * The screen owns one while it is up; its fields are Compose state, so the screen follows
 * them. [isAddress] is the engine's address check (tests pass their own, as the engine's
 * library is not loaded on the JVM).
 */
class ImapSetup(
    /** The Gmail form: an app password from the person's Google Account. */
    val gmail: Boolean = false,
    private val isAddress: (String) -> Boolean = { isEmailAddress(it) },
) {
    enum class Step {
        /** The address and the password. */
        Form,

        /** The servers, typed in. */
        Servers,
    }

    /** What the notice row under the fields says. */
    sealed interface Notice {
        /** Finding the servers and checking the password. */
        data object Checking : Notice

        /** The servers were not found: they are typed in below. */
        data object NotFound : Notice

        data class Failed(val message: Words) : Notice

        /** The password was not taken: it is the one to type again. */
        data class Refused(val refusal: PasswordRefusal) : Notice

        /** The address is Fastmail's: it signs in with an API token, not the password. */
        data object UseToken : Notice

        /** A server's certificate is for another name, one that works: offered to use. */
        data class Certificate(val offer: CertificateOffer) : Notice
    }

    /**
     * A name a server's certificate is for, whose server answers with it checked, as the Mac
     * offers it: with a yes, it goes in that server's field and the account is checked again,
     * its certificate as usual.
     */
    data class CertificateOffer(
        val incoming: Boolean,
        val name: String,
        /**
         * Not a certificate's name but the JMAP server [name], which the domain [asked] lists
         * though it belongs to another organization: nothing was sent to it, and a yes lets the
         * sign-in go there.
         */
        val asked: String? = null,
    ) {
        val message: Words
            get() = if (asked == null) {
                MailError.certificateMessage(incoming, "", emptyList(), name)
            } else {
                Words.Resource(R.string.jmap_foreign_host, listOf(asked, name))
            }
    }

    /** The other organization's JMAP server the person said yes to, for this address. */
    private var agreedHost: Pair<String, String>? = null

    /** The offer waiting for a yes (the confirmation shown over the form). */
    var confirming by mutableStateOf<CertificateOffer?>(null)

    var step by mutableStateOf(Step.Form)
    var notice by mutableStateOf<Notice?>(null)
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var incoming by mutableStateOf(ServerFields(ServerFields.Role.Imap))
    var outgoing by mutableStateOf(ServerFields(ServerFields.Role.Smtp))
    var username by mutableStateOf("")

    /** The API token, for an address with a JMAP server. */
    var token by mutableStateOf("")

    /** The account was added: the sheet can close. */
    var isDone by mutableStateOf(false)

    /** The address's JMAP server, as [lookUpJmap] found it for [jmapEmail]. */
    var jmap by mutableStateOf<JmapDiscovery?>(null)
        private set

    /** The address last asked about (trimmed, lowercased), found or not. */
    var jmapEmail by mutableStateOf<String?>(null)
        private set

    /** The person chose IMAP over the JMAP server found. */
    var usesPassword by mutableStateOf(false)

    /**
     * iCloud refused an iCloud+ custom domain under its own name: the servers step is open
     * on an empty User name, for the account's iCloud address.
     */
    var asksICloudAddress by mutableStateOf(false)
        private set

    val isChecking: Boolean get() = notice == Notice.Checking

    /** The address goes in over its JMAP server: it has one and the person did not choose IMAP. */
    val usesJmap: Boolean
        get() = !gmail && step == Step.Form && !usesPassword && jmap != null && jmapEmail == key(email)

    /** The form takes an API token: the JMAP server is Fastmail's (any other takes the password). */
    val usesToken: Boolean get() = usesJmap && jmap?.fastmail == true

    /** The JMAP server is another than Fastmail's: the password field signs in to it. */
    val usesJmapPassword: Boolean get() = usesJmap && jmap?.fastmail != true

    /** The JMAP server found is Fastmail's: its token page is offered. */
    val isFastmail: Boolean get() = usesToken

    val canSubmit: Boolean
        get() {
            if (isChecking || !isAddress(email.trim())) return false
            if (usesToken) return token.isNotBlank()
            if (password.isEmpty()) return false
            return step == Step.Form || (incoming.isComplete && outgoing.isComplete)
        }

    /**
     * Asks once per address whether it has a JMAP server, when the address is typed (it
     * leaves the field). A changed address while it asks drops the answer. Network (none for
     * Fastmail's own domains).
     */
    suspend fun lookUpJmap(app: AppModel) {
        val key = key(email)
        if (gmail || key == jmapEmail || !isAddress(key)) return
        val found = app.discoverJmap(key)
        if (key(email) != key) return
        jmapEmail = key
        jmap = found
        if (found != null) usesPassword = false
    }

    /** "Use a password instead": the address goes in over IMAP after all. */
    fun choosePassword() {
        usesPassword = true
        notice = null
    }

    /** Back to the API token, for an address with a JMAP server. */
    fun chooseToken() {
        usesPassword = false
        notice = null
    }

    /**
     * Sign in: on the form, finds the servers first; with the servers typed in, uses them.
     * An address with a JMAP server goes in with its token.
     */
    suspend fun submit(app: AppModel) {
        if (!canSubmit) return
        if (!gmail && step == Step.Form && !usesPassword && jmapEmail != key(email)) {
            // Signed in before the address was asked about: ask now, and if it has a JMAP
            // server, the form turns to its token rather than trying the password.
            notice = Notice.Checking
            lookUpJmap(app)
            notice = null
            if (usesToken) {
                notice = Notice.UseToken
                return
            }
        }
        notice = Notice.Checking
        val jmap = jmap
        if (usesJmap && jmap != null) {
            addJmap(jmap, app)
            return
        }
        when (step) {
            Step.Form -> try {
                when (val found = app.discoverServers(email)) {
                    is Discovery.Servers -> {
                        fill(found.servers)
                        add(found.servers, app)
                    }
                    is Discovery.Google -> {
                        fill(found.servers)
                        add(found.servers, app)
                    }
                    is Discovery.NeedsOAuth -> notice = Notice.Failed(needsOAuth(found.provider))
                    Discovery.Unknown -> {
                        suggestServers()
                        step = Step.Servers
                        notice = Notice.NotFound
                    }
                }
            } catch (error: MailError) {
                notice = failure(error)
            }
            Step.Servers -> add(servers, app)
        }
    }

    /** "Enter the servers yourself": the servers step, with what is known filled in. */
    fun enterServers() {
        usesPassword = true
        suggestServers()
        notice = null
        step = Step.Servers
    }

    /** Back from the servers to the address and password. */
    fun backToForm() {
        step = Step.Form
        notice = null
        asksICloudAddress = false
    }

    /** The servers as typed. */
    val servers: MailServers
        get() {
            val address = email.trim()
            val user = username.trim()
            return MailServers(user.ifEmpty { address }, incoming.server, outgoing.server)
        }

    private suspend fun add(servers: MailServers, app: AppModel) {
        try {
            app.addImapAccount(email, servers, password)
            notice = null
            isDone = true
        } catch (error: MailError) {
            if (iCloudWantsItsAddress(error, email, servers.username)) {
                // The servers step, filled in, with the User name emptied to type it.
                fill(servers)
                username = ""
                step = Step.Servers
                asksICloudAddress = true
                notice = Notice.Refused(PasswordRefusal(Words.Resource(R.string.imap_icloud_custom_domain), error.appPasswordHelp))
            } else if (error is MailError.CertificateName && error.suggested != null) {
                // The servers step, filled in, so the name offered shows where it goes.
                fill(servers)
                step = Step.Servers
                val offer = CertificateOffer(error.incoming, error.suggested)
                notice = Notice.Certificate(offer)
                confirming = offer
            } else {
                notice = failure(error)
            }
        }
    }

    /**
     * Yes to the name offered: it goes in that server's field, and the account is checked
     * again with it (its certificate checked under that name, as any other). To another
     * organization's JMAP server: the sign-in goes to it.
     */
    suspend fun useCertificateName(offer: CertificateOffer, app: AppModel) {
        confirming = null
        if (offer.asked != null) {
            agreedHost = key(email) to offer.name
            submit(app)
            return
        }
        if (offer.incoming) incoming = incoming.copy(host = offer.name) else outgoing = outgoing.copy(host = offer.name)
        step = Step.Servers
        usesPassword = true
        notice = Notice.Checking
        add(servers, app)
    }

    private suspend fun addJmap(discovery: JmapDiscovery, app: AppModel) {
        val isToken = discovery.fastmail
        // Another organization's server may be someone posing as the provider: asked first, with
        // nothing sent.
        val foreign = discovery.foreignHost
        if (foreign != null && agreedHost != key(email) to foreign) {
            val offer = CertificateOffer(incoming = true, name = foreign, asked = key(email).substringAfterLast('@'))
            notice = Notice.Certificate(offer)
            confirming = offer
            return
        }
        try {
            if (isToken) {
                app.addJmapAccount(email, discovery, token)
            } else {
                app.addJmapPasswordAccount(email, discovery, password)
            }
            notice = null
            isDone = true
        } catch (error: MailError) {
            notice = when {
                isToken && error == MailError.Offline -> Notice.Failed(tokenMessage(error))
                isToken -> Notice.Refused(PasswordRefusal.token(error))
                // The engine's words for a refused password say what to check.
                error is MailError.Invalid -> Notice.Refused(PasswordRefusal(Words.Verbatim(error.reason)))
                else -> failure(error)
            }
        }
    }

    private fun fill(servers: MailServers) {
        incoming = ServerFields(ServerFields.Role.Imap, servers.imap)
        outgoing = ServerFields(ServerFields.Role.Smtp, servers.smtp)
        username = servers.username
    }

    /** The domain's usual server names, shown as placeholders until typed over. */
    private fun suggestServers() {
        val domain = email.split("@").lastOrNull { it.isNotEmpty() }.orEmpty()
        incoming = incoming.copy(suggestion = if (domain.isEmpty()) "" else "imap.$domain")
        outgoing = outgoing.copy(suggestion = if (domain.isEmpty()) "" else "smtp.$domain")
    }

    companion object {
        /**
         * The demo launch's setup, set by the activity in debug builds only: `--es imapDemo
         * certificate` (with `--es present other-address`) fills in servers whose certificate
         * is for another name, and signs in, for screenshots of the offer to use it; `--es
         * imapDemo signing-in` fills in ana@gmail.com and shows the page while it signs in.
         */
        var demoLaunch: String? = null

        /** Google's page for making an app password (it needs 2-Step Verification on). */
        const val GOOGLE_APP_PASSWORDS = "https://myaccount.google.com/apppasswords"

        /** Fastmail's API tokens page (Settings, Privacy & Security, API tokens). */
        const val FASTMAIL_TOKENS = "https://app.fastmail.com/settings/security/tokens"

        private fun key(email: String) = email.trim().lowercase()

        private fun failure(error: MailError): Notice = when (error) {
            is MailError.SignedOut, is MailError.NeedsAppPassword -> Notice.Refused(PasswordRefusal.of(error))
            else -> Notice.Failed(message(error))
        }

        /**
         * iCloud refused a sign-in for an iCloud+ custom domain (the address is not an iCloud
         * one, though iCloud hosts its mail) under its own name: the address, or the part
         * before its @. iCloud takes only the account's iCloud address there. With another
         * name typed already, the password is what is wrong. As the Mac's `add_account.rs`.
         */
        fun iCloudWantsItsAddress(error: MailError, email: String, username: String): Boolean {
            if (error !is MailError.NeedsAppPassword || error.provider != AppPasswordProvider.APPLE) return false
            val address = email.trim().lowercase()
            val user = username.trim().lowercase()
            val at = address.lastIndexOf('@')
            if (at < 0) return false
            val local = address.substring(0, at)
            val domain = address.substring(at + 1)
            val onICloud = domain in setOf("icloud.com", "me.com", "mac.com")
            return !onICloud && (user == address || user == local)
        }

        /** What a failure means here: a password the server refused is a password to check. */
        fun message(error: MailError): Words = when {
            error is MailError.SignedOut -> Words.Resource(R.string.imap_password_refused)
            error is MailError.NeedsAppPassword -> Words.Resource(
                when (error.provider) {
                    AppPasswordProvider.GOOGLE -> R.string.imap_app_password_google
                    AppPasswordProvider.YAHOO -> R.string.imap_app_password_yahoo
                    AppPasswordProvider.AOL -> R.string.imap_app_password_aol
                    AppPasswordProvider.APPLE -> R.string.imap_app_password_apple
                },
            )
            error == MailError.Offline -> Words.Resource(R.string.imap_offline)
            else -> error.words
        }

        /**
         * What a refused API token means: the server's reason when it gave one (the engine's
         * words say what the token lacks), else to check it.
         */
        fun tokenMessage(error: MailError): Words = when {
            error is MailError.SignedOut || error is MailError.NeedsAppPassword -> Words.Resource(R.string.imap_token_refused)
            error == MailError.Offline -> Words.Resource(R.string.imap_token_offline)
            else -> error.words
        }

        private fun needsOAuth(provider: String): Words = when (provider) {
            "Microsoft" -> Words.Resource(R.string.imap_needs_microsoft)
            else -> Words.Resource(R.string.imap_needs_oauth, listOf(provider))
        }
    }
}

/** One server as typed: its name, port and security. */
data class ServerFields(
    /** Which of the two servers it is, for its usual ports. */
    val role: Role,
    val host: String = "",
    val port: Int = role.port(ServerSecurity.TLS),
    val security: ServerSecurity = ServerSecurity.TLS,
    /** The usual name for it, shown until one is typed. */
    val suggestion: String = "",
) {
    enum class Role {
        Imap,
        Smtp;

        fun port(security: ServerSecurity): Int = when (this) {
            Imap -> if (security == ServerSecurity.TLS) 993 else 143
            Smtp -> if (security == ServerSecurity.TLS) 465 else 587
        }
    }

    constructor(role: Role, server: MailServer) : this(role, server.host, server.port.toInt(), server.security)

    /** With another security: the port moves along while it is still the usual one. */
    fun secured(security: ServerSecurity): ServerFields =
        copy(security = security, port = if (port == role.port(this.security)) role.port(security) else port)

    val isComplete: Boolean get() = resolvedHost.isNotEmpty() && port in 1..65535

    /** The name typed, else the suggestion. */
    private val resolvedHost: String get() = host.trim().ifEmpty { suggestion }

    val server: MailServer get() = MailServer(resolvedHost, port.coerceIn(0, 65535).toUShort(), security)
}
