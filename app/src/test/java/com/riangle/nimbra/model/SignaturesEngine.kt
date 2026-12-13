package com.riangle.nimbra.model

import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.AliasSignatureChoice
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.engine.MailEngine

/**
 * [FakeEngine] with signatures and the addresses an account sends from, as iOS's FakeEngine
 * answers them: signatures added, changed, made default and deleted, each alias's signature,
 * Gmail's signature taken in, aliases typed in (checked as the engine checks them), removed, and
 * Gmail's "Send mail as" listed. Accounts live in the base's `accountList`; what is asked goes to
 * its `calls` ("addAlias i1 hello@example.org Ana", "setDefaultSignature g1 none").
 */
class SignaturesEngine(val base: FakeEngine) : MailEngine by base {
    val signatureLists = mutableMapOf<String, MutableList<SignatureInfo>>()
    private val aliasChoices = mutableMapOf<String, MutableMap<String, AliasSignatureChoice>>()
    /** Gmail's "Send mail as" addresses, by account. */
    val gmailAliases = mutableMapOf<String, List<Alias>>()
    private var next = 1

    private fun record(call: String, method: String) {
        base.calls += call
        base.failingOnce.remove(method)?.let { throw it }
        base.failing[method]?.let { throw it }
    }

    override fun signatures(accountId: String): List<SignatureInfo> = signatureLists[accountId].orEmpty().toList()

    override fun addSignature(accountId: String): String {
        record("addSignature $accountId", "addSignature")
        val id = "s-new-${next++}"
        val list = signatureLists.getOrPut(accountId) { mutableListOf() }
        list += SignatureInfo(id, accountId, "", "", list.isEmpty())
        return id
    }

    override fun updateSignature(signatureId: String, name: String, html: String) {
        record("updateSignature $signatureId", "updateSignature")
        for (list in signatureLists.values) list.replaceAll { if (it.id == signatureId) it.copy(name = name, html = html) else it }
    }

    override fun deleteSignature(signatureId: String) {
        record("deleteSignature $signatureId", "deleteSignature")
        for (list in signatureLists.values) {
            val removed = list.firstOrNull { it.id == signatureId } ?: continue
            list.remove(removed)
            if (removed.isDefault && list.isNotEmpty()) list[0] = list[0].copy(isDefault = true)
        }
    }

    override fun setDefaultSignature(accountId: String, signatureId: String?) {
        record("setDefaultSignature $accountId ${signatureId ?: "none"}", "setDefaultSignature")
        signatureLists[accountId]?.replaceAll { it.copy(isDefault = it.id == signatureId) }
    }

    override fun signatureFor(accountId: String, from: String?): SignatureInfo? {
        val list = signatures(accountId)
        val choice = from?.let { aliasSignature(accountId, it) }
        if (choice == null || choice.followsAccount) return list.firstOrNull { it.isDefault }
        return choice.signatureId?.let { id -> list.firstOrNull { it.id == id } }
    }

    override fun aliasSignature(accountId: String, address: String): AliasSignatureChoice =
        aliasChoices[accountId]?.get(address.lowercase()) ?: AliasSignatureChoice(true, null)

    override fun setAliasSignature(accountId: String, address: String, followAccount: Boolean, signatureId: String?) {
        record("setAliasSignature $accountId $address", "setAliasSignature")
        val choices = aliasChoices.getOrPut(accountId) { mutableMapOf() }
        if (followAccount) choices.remove(address.lowercase()) else choices[address.lowercase()] = AliasSignatureChoice(false, signatureId)
    }

    override fun importGmailSignature(accountId: String, address: String): String {
        record("importGmailSignature $accountId $address", "importGmailSignature")
        val id = addSignature(accountId)
        updateSignature(id, address, "<div>From Gmail</div>")
        val own = base.accountList.first { it.id == accountId }.email.equals(address, ignoreCase = true)
        if (own) setDefaultSignature(accountId, id) else setAliasSignature(accountId, address, false, id)
        base.accountList = base.accountList.map { account ->
            when {
                account.id != accountId -> account
                own -> account.copy(gmailSignature = false)
                else -> account.copy(aliases = account.aliases.map { if (it.address.equals(address, ignoreCase = true)) it.copy(gmailSignature = false) else it })
            }
        }
        return id
    }

    override fun addAlias(accountId: String, address: String, name: String) {
        record("addAlias $accountId $address $name", "addAlias")
        if (!Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(address)) throw NimbraException.Invalid("That is not an email address.")
        base.accountList = base.accountList.map {
            if (it.id == accountId) it.copy(aliases = it.aliases + Alias(address, name, fromGmail = false)) else it
        }
    }

    override fun removeAlias(accountId: String, address: String) {
        record("removeAlias $accountId $address", "removeAlias")
        base.accountList = base.accountList.map { account ->
            if (account.id == accountId) account.copy(aliases = account.aliases.filter { !it.address.equals(address, ignoreCase = true) }) else account
        }
    }

    override fun refreshAliases(accountId: String): List<Alias> {
        record("refreshAliases $accountId", "refreshAliases")
        val listed = gmailAliases[accountId] ?: return base.accountList.first { it.id == accountId }.aliases
        base.accountList = base.accountList.map { if (it.id == accountId) it.copy(aliases = listed) else it }
        return listed
    }
}
