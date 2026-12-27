package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.engine.MailEngine

/**
 * [inner] with Spaces, kept as the engine keeps them ([SampleSpaces], core's rules): the
 * accounts carry their Space, and `spaceAccounts` lists the Space shown's. New mail is left
 * as [inner] says it, so the app's own muting of a muted Space is what the tests see.
 */
class SpacesEngine(val inner: MailEngine, var keeper: SampleSpaces = SampleSpaces()) : MailEngine by inner {
    private val palette = FakeFunctions().colorPalette().map { it.hex }.toSet()
    /** The Spaces importing a backup brings: they replace the keeper's, with the Space shown. */
    var imported: SampleSpaces? = null

    override fun accounts(): List<Account> {
        val accounts = inner.accounts()
        keeper.adopt(accounts.map { it.id })
        return keeper.resolved(accounts)
    }

    override fun spaces(): List<Space> = keeper.spaces()

    override fun activeSpace(): String = keeper.active()

    override fun spaceAccounts(): List<String> = keeper.listed(inner.accounts().filter { !it.off }).map { it.id }

    override fun spaceDefaultAccount(): String? = keeper.defaultAccount(inner.accounts().filter { !it.off })

    override fun makeSpace(firstName: String, name: String, icon: String?, color: String?, accountIds: List<String>): String =
        keeper.make(firstName, name, icon, color, accountIds, palette, inner.accounts())

    override fun updateSpace(spaceId: String, name: String, icon: String?, color: String?) =
        keeper.update(spaceId, name, icon, color, palette)

    override fun removeSpace(spaceId: String) = keeper.remove(spaceId, inner.accounts().map { it.id })

    override fun moveSpace(spaceId: String, to: UInt) = keeper.move(spaceId, to, inner.accounts().map { it.id })

    override fun setAccountSpace(accountId: String, spaceId: String) = keeper.setAccountSpace(accountId, spaceId, inner.accounts())

    override fun switchSpace(spaceId: String) = keeper.switch(spaceId)

    override fun muteSpace(spaceId: String, muted: Boolean) = keeper.mute(spaceId, muted)

    override fun hideSpaceFromBadge(spaceId: String, hidden: Boolean) = keeper.hideFromBadge(spaceId, hidden)

    override fun reviewSettingsBackup(bytes: ByteArray): BackupReview =
        BackupReview(accounts = emptyList(), added = emptyList(), missing = emptyList(), spaces = imported?.spaces()?.size?.toUInt() ?: 0u)

    override fun importSettingsBackup(bytes: ByteArray): BackupReview {
        val review = reviewSettingsBackup(bytes)
        imported?.let { keeper = it }
        return review
    }

    companion object {
        /** Work (shown) holding [work], Personal holding [personal], and Side project holding none. */
        fun three(work: List<String>, personal: List<String>): SampleSpaces {
            val keeper = SampleSpaces(
                list = listOf(
                    Space("work", "Work", "briefcase", "#4a86e8", false),
                    Space("personal", "Personal", "house", "#43d692", false),
                    Space("side", "Side project", "rocket", "#ffad47", false),
                ),
                accountSpaces = (work.map { it to "work" } + personal.map { it to "personal" }).toMap().toMutableMap(),
                active = "work",
            )
            return keeper
        }
    }
}
