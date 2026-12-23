package com.riangle.nimbra.model

import androidx.compose.runtime.mutableStateMapOf
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * The colours picked behind people's initials, by address (`avatarColor`), for every avatar
 * with no picture. An avatar says whose it shows ([show]); the engine is asked once for each
 * address, every avatar of a frame together, and only the colours picked are kept, so an
 * avatar redraws when its own colour changes and no other does. Used on the main thread only.
 */
class AvatarColors(private val scope: () -> CoroutineScope) {
    private var host: EngineHost? = null
    /** `#rrggbb` by address, in lower case. */
    private val picked = mutableStateMapOf<String, String>()
    private val asked = mutableSetOf<String>()
    private val toAsk = mutableSetOf<String>()
    private var asking: Job? = null

    /** The engine the colours come from, once it is open. */
    fun attach(host: EngineHost) {
        this.host = host
        ask()
    }

    /** The colour picked for [address]; null for the one its address gives. */
    fun of(address: String): String? = picked[key(address)]

    /** An avatar shows [address]: its colour is read, once. */
    fun show(address: String) {
        val key = key(address)
        if ('@' !in key || !asked.add(key)) return
        toAsk += key
        ask()
    }

    /** Every colour is read again: a settings backup brought its own. */
    fun readAgain() {
        toAsk += asked
        ask()
    }

    internal fun put(address: String, color: String?) {
        val key = key(address)
        asked += key
        toAsk -= key
        if (color == null) picked.remove(key) else picked[key] = color
    }

    private fun ask() {
        val host = host ?: return
        if (asking?.isActive == true || toAsk.isEmpty()) return
        asking = scope().launch {
            // The other avatars of this frame join the same read.
            yield()
            while (toAsk.isNotEmpty()) {
                val keys = toAsk.toList()
                toAsk.clear()
                val colors = try {
                    host.call { engine -> keys.associateWith { engine.avatarColor(it) } }
                } catch (_: MailError) {
                    // Asked again the next time they show.
                    asked -= keys.toSet()
                    return@launch
                }
                for ((key, color) in colors) if (color == null) picked.remove(key) else picked[key] = color
            }
        }
    }

    private fun key(address: String) = address.trim().lowercase()
}

/**
 * Colours [address]'s initials wherever they show, one of [palette]'s, or null for the colour
 * the address gives. Shown at once, put back when it is refused. Disk.
 */
suspend fun AppModel.setAvatarColor(address: String, color: String?) {
    val before = avatarColors.of(address)
    if (before == color) return
    avatarColors.put(address, color)
    if (engine(null, report = true) { it.setAvatarColor(address, color) } == null) avatarColors.put(address, before)
}

/** [setAvatarColor], for a screen: a swatch picked. */
fun AppModel.pickAvatarColor(address: String, color: String?) {
    work.launch { setAvatarColor(address, color) }
}

/**
 * Whose colour the initials on mail from [address] have: the account's own on the user's mail
 * from one of its aliases, when the mail is [vouched] for (their own copy, or passed), as their
 * picture shows; else the address. A forged "From: me" keeps to its own.
 */
fun avatarColorAddress(address: String, vouched: Boolean, own: Map<String, List<String>>): String {
    if (!vouched) return address
    val trimmed = address.trim()
    return own.values.firstOrNull { addresses -> addresses.any { it.equals(trimmed, ignoreCase = true) } }?.firstOrNull() ?: address
}
