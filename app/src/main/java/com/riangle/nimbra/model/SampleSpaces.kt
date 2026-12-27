package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.Space

/**
 * Spaces as the engine keeps them (core's `settings.rs`: `add_space`, `remove_space`,
 * `space_accounts`…), in memory, for [SampleEngine]: the demo's `--ez sampleSpaces true` and
 * the tests. Not thread-safe: [SampleEngine] calls it under its lock.
 *
 * One alone holds every account; with none, every account is in the one implicit Space. An
 * account with no Space, or one that is gone, is in the first.
 */
class SampleSpaces(
    private var list: List<Space> = emptyList(),
    /** Each account's Space, by account id. */
    private val accountSpaces: MutableMap<String, String> = mutableMapOf(),
    private var active: String = "",
) {
    private var nextId = 1
    /** The accounts known so far ([adopt]): one not seen before was just added. Null until the first look. */
    private var seen: Set<String>? = null

    /** The Spaces in order. */
    fun spaces(): List<Space> = list

    /** The Space shown: the first when none was picked; "" without Spaces. */
    fun active(): String = when {
        list.isEmpty() -> ""
        list.any { it.id == active } -> active
        else -> list.first().id
    }

    /** The Space [account] is in; "" without Spaces. */
    fun spaceOf(account: String): String {
        if (list.isEmpty()) return ""
        return accountSpaces[account]?.takeIf { id -> list.any { it.id == id } } ?: list.first().id
    }

    /** The accounts with their Space filled in, as `Engine::accounts` gives them. */
    fun resolved(accounts: List<Account>): List<Account> = accounts.map { it.copy(space = spaceOf(it.id)) }

    /** The accounts listed in the Space shown, in their order: every one without Spaces. */
    fun listed(accounts: List<Account>): List<Account> {
        if (list.isEmpty()) return accounts
        val shown = active()
        return accounts.filter { spaceOf(it.id) == shown }
    }

    /** The default account when it is in the Space shown, else the Space's first. */
    fun defaultAccount(accounts: List<Account>): String? {
        val listed = listed(accounts)
        return (listed.firstOrNull { it.isDefault } ?: listed.firstOrNull())?.id
    }

    /** Whether new mail of [account] stays silent for its Space. */
    fun muted(account: String): Boolean = list.any { it.id == spaceOf(account) && it.muted }

    /** Whether the badge leaves out the mail of [account] for its Space. */
    fun offBadge(account: String): Boolean = list.any { it.id == spaceOf(account) && it.hiddenFromBadge }

    /**
     * Each account's Space and the Space shown as they resolve now, written down (core's
     * `pin_spaces`), so a change to the list (a new first Space) moves no account.
     */
    private fun pin(accounts: List<String>) {
        if (list.isEmpty()) return
        for (account in accounts) accountSpaces[account] = accountSpaces[account]?.takeIf { id -> list.any { it.id == id } } ?: list.first().id
        if (list.none { it.id == active }) active = list.first().id
    }

    /**
     * The accounts as the engine lists them now: one added since the last look joins the
     * Space shown, as the engine puts it (an account added while Spaces are on).
     */
    fun adopt(accounts: List<String>) {
        val before = seen
        if (before != null && list.isNotEmpty()) {
            val shown = active()
            for (account in accounts) if (account !in before && account !in accountSpaces) accountSpaces[account] = shown
        }
        seen = accounts.toSet()
    }

    fun add(firstName: String, name: String, icon: String?, color: String?, palette: Set<String>, accounts: List<String>): String {
        val kept = name(name)
        if (kept.isEmpty()) throw NimbraException.Invalid("A Space needs a name.")
        if (list.isEmpty()) {
            list = listOf(Space(newId(), name(firstName), null, null, false))
        }
        pin(accounts)
        val id = newId()
        list = list + Space(id, kept, icon, color?.lowercase()?.takeIf { it in palette }, false)
        return id
    }

    /**
     * [add] with the [moving] accounts in it. Made with no Spaces, the one before it stays, with
     * a house for icon, only when an account that is on was left out.
     */
    fun make(firstName: String, name: String, icon: String?, color: String?, moving: List<String>, palette: Set<String>, accounts: List<Account>): String {
        val isFirst = list.isEmpty()
        val ids = accounts.map { it.id }
        val id = add(firstName, name, icon, color, palette, ids)
        for (account in moving) setAccountSpace(account, id, accounts)
        if (isFirst) {
            val rest = list.first()
            if (accounts.any { !it.off && spaceOf(it.id) == rest.id }) {
                list = list.map { if (it.id == rest.id) it.copy(icon = "house") else it }
            } else {
                remove(rest.id, ids)
            }
        }
        return id
    }

    fun update(id: String, name: String, icon: String?, color: String?, palette: Set<String>) {
        val space = find(id)
        val kept = name(name).ifEmpty { space.name }
        list = list.map { if (it.id == id) it.copy(name = kept, icon = icon, color = color?.lowercase()?.takeIf { c -> c in palette }) else it }
    }

    fun remove(id: String, accounts: List<String>) {
        find(id)
        pin(accounts)
        val wasShown = active() == id
        list = list.filter { it.id != id }
        val first = list.firstOrNull()?.id
        if (first == null) {
            accountSpaces.clear()
            active = ""
            return
        }
        for ((account, space) in accountSpaces.toMap()) if (space == id) accountSpaces[account] = first
        if (wasShown) active = first
    }

    fun move(id: String, to: UInt, accounts: List<String>) {
        val space = find(id)
        pin(accounts)
        val rest = list.filter { it.id != id }
        list = rest.toMutableList().apply { add(minOf(to.toInt(), rest.size), space) }
    }

    fun setAccountSpace(account: String, space: String, accounts: List<Account>) {
        find(space)
        if (accounts.none { it.id == account }) throw NimbraException.Invalid("There is no such account.")
        pin(accounts.map { it.id })
        accountSpaces[account] = space
    }

    fun switch(id: String) {
        find(id)
        active = id
    }

    fun mute(id: String, muted: Boolean) {
        find(id)
        list = list.map { if (it.id == id) it.copy(muted = muted) else it }
    }

    fun hideFromBadge(id: String, hidden: Boolean) {
        find(id)
        list = list.map { if (it.id == id) it.copy(hiddenFromBadge = hidden) else it }
    }

    private fun find(id: String): Space =
        list.firstOrNull { it.id == id } ?: throw NimbraException.Invalid("There is no such Space.")

    private fun newId(): String {
        while (true) {
            val id = "space-${nextId++}"
            if (list.none { it.id == id }) return id
        }
    }

    private fun name(text: String): String =
        text.filter { !Character.isISOControl(it) }.let { line ->
            // As the engine counts: characters (code points), never half a pair.
            if (line.codePointCount(0, line.length) <= SPACE_NAME_CHARS) line else line.substring(0, line.offsetByCodePoints(0, SPACE_NAME_CHARS))
        }.trim()

    companion object {
        /** core's `SPACE_NAME_CHARS`. */
        const val SPACE_NAME_CHARS = 40

        /**
         * The demo's Spaces (`--ez sampleSpaces true`), as desktop's `NIMBRA_SPACES`: Work
         * (shown, the work account), Personal (the personal one) and Side project (the press
         * account, [SampleData.press]).
         */
        fun sample(work: String, personal: String, side: String, workAccount: String, personalAccount: String, sideAccount: String): SampleSpaces {
            val spaces = listOf(
                Space("sample-space-work", work, "briefcase", "#4a86e8", false),
                Space("sample-space-personal", personal, "house", "#43d692", false),
                Space("sample-space-side", side, "rocket", "#ffad47", false),
            )
            return SampleSpaces(
                list = spaces,
                accountSpaces = mutableMapOf(workAccount to spaces[0].id, personalAccount to spaces[1].id, sideAccount to spaces[2].id),
                active = spaces[0].id,
            )
        }
    }
}
