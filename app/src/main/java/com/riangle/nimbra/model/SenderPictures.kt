package com.riangle.nimbra.model

import androidx.compose.ui.graphics.ImageBitmap
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.AvatarSource
import com.riangle.nimbra.core.AvatarSourceId
import com.riangle.nimbra.core.SenderPicture
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * Senders' pictures for the avatars on screen (iOS: `SenderPictures`). An avatar shows its
 * initials at once and says it is showing ([show]) and gone ([hide]), with the slot it draws
 * from; the pictures already kept on the device are read for every avatar of the frame
 * together, and the rest are asked of the network, four at a time, for the avatars still on
 * screen. Each picture is decoded at its size on an engine thread, then set in the slots of
 * the avatars that show it, so no other avatar redraws.
 *
 * A missing picture is not asked for again for a day; a failure (offline, a server error) is
 * asked for again the next time its avatar shows, or on [retry]. Used on the main thread only.
 */
class SenderPictures(
    /** Where its lookups run: the model's. */
    private val scope: () -> CoroutineScope,
    /** Decodes a picture for an avatar ([Images.avatar]). */
    private val decode: (ByteArray, Int) -> ImageBitmap?,
) {
    /** A picture ready to draw, and the source it came from: null for the user's own account picture (`ownPicture`). */
    private class Found(val image: ImageBitmap, val source: AvatarSourceId?)

    private var host: EngineHost? = null
    /** The slots of the avatars that show each picture now. */
    private val shown = mutableMapOf<SenderPictureKey, MutableList<SenderPictureSlot>>()
    private var found = mutableMapOf<SenderPictureKey, Found>()
    /** Found before the sources changed: still drawn until the new answer comes. */
    private val stale = mutableSetOf<SenderPictureKey>()
    /** When a picture was found missing, in ms since 1970. */
    private var missing = mutableMapOf<SenderPictureKey, Long>()
    /** Could not be asked now (offline, a server error). */
    private var failed = mutableSetOf<SenderPictureKey>()
    /** To look up in what the device keeps, with the next read. */
    private val toRead = mutableSetOf<SenderPictureKey>()
    /** To ask the network for, oldest first. */
    private val toAsk = ArrayDeque<SenderPictureKey>()
    private val waiting = mutableSetOf<SenderPictureKey>()
    private val asking = mutableSetOf<SenderPictureKey>()
    private var reading: Job? = null
    private val askers = mutableListOf<Job>()
    /** Moves on when the sources change or the pictures are cleared: answers asked for before then are not shown. */
    private var generation = 0
    var now: () -> Long = System::currentTimeMillis

    /** The engine the pictures come from, once it is open. */
    fun attach(host: EngineHost) {
        this.host = host
        if (shown.isNotEmpty()) lookAgain { true }
    }

    /** An avatar drawing from [slot] shows [key]'s picture. */
    fun show(key: SenderPictureKey, slot: SenderPictureSlot) {
        val slots = shown.getOrPut(key) { mutableListOf() }
        if (slots.none { it === slot }) slots += slot
        draw(found[key]?.image, slot)
        if (!needsLooking(key)) return
        toRead += key
        scheduleRead()
    }

    /** The avatar drawing from [slot] went away: a picture not asked for yet no longer is. */
    fun hide(key: SenderPictureKey, slot: SenderPictureSlot) {
        val slots = shown[key] ?: return
        slots.removeAll { it === slot }
        if (slots.isEmpty()) shown.remove(key)
    }

    /** Whether an avatar on screen shows a picture for mail from [address], held as said, rather than its initials. */
    fun isShown(address: String, authenticity: Authenticity, ownCopy: Boolean): Boolean {
        val wanted = address.trim().lowercase()
        return found.keys.any { it.address == wanted && it.authenticity == authenticity && it.ownCopy == ownCopy }
    }

    /** The sources or their order changed: every picture on screen is looked up again. One from a source now off goes at once. */
    fun sourcesChanged(sources: List<AvatarSource>) {
        val enabled = sources.filter { it.enabled }.map { it.id }.toSet()
        lookAgain { source -> source == null || source in enabled }
    }

    /** An account's picture was chosen, removed or found again: the user's own pictures on screen are looked up again. */
    fun accountPicturesChanged() = lookAgain { it != null }

    /** Contacts were forgotten (access gone, switched off): a picture from them goes at once, and every picture on screen is looked up again. */
    fun systemContactsForgotten() = lookAgain { it != AvatarSourceId.APPLE }

    /** The pictures kept were cleared (Settings › Privacy): none is shown until found again. */
    fun clear() = lookAgain { false }

    /** Asks again for the pictures on screen that could not be asked for: when the connection or the app is back. */
    fun retry() {
        val keys = failed.filter { isShown(it) }
        failed = mutableSetOf()
        for (key in keys) if (needsLooking(key)) wait(key)
        startAskers()
    }

    /** Returns once nothing is being looked up. */
    suspend fun settled() {
        while (true) {
            val job = reading ?: askers.firstOrNull() ?: return
            job.join()
        }
    }

    // Looking up

    private fun isShown(key: SenderPictureKey) = key in shown

    private fun needsLooking(key: SenderPictureKey): Boolean {
        if (key in waiting || key in asking) return false
        if (key in found) return key in stale
        val since = missing[key]
        if (since != null && now() - since < MISSING_FOR_MS) return false
        return true
    }

    private fun lookAgain(keeps: (AvatarSourceId?) -> Boolean) {
        generation += 1
        missing = mutableMapOf()
        failed = mutableSetOf()
        toAsk.clear()
        waiting.clear()
        found = found.filter { isShown(it.key) && keeps(it.value.source) }.toMutableMap()
        stale.clear()
        stale += found.keys
        for ((key, slots) in shown) if (key !in found) slots.forEach { draw(null, it) }
        toRead.clear()
        toRead += shown.keys
        scheduleRead()
    }

    private fun scheduleRead() {
        if (reading != null || toRead.isEmpty()) return
        // Started once it is set, so a read that ends at once (no engine yet) clears it.
        val job = scope().launch(start = CoroutineStart.LAZY) {
            // The other avatars of this frame join the same read.
            yield()
            read()
        }
        reading = job
        job.start()
    }

    /** Reads what the device keeps for the avatars waiting, then asks for the rest. */
    private suspend fun read() {
        val keys = toRead.filter { isShown(it) }
        toRead.clear()
        val host = host
        if (host != null && keys.isNotEmpty()) {
            val generation = generation
            val answers: List<Found?> = try {
                host.call { engine ->
                    // The user's own pictures first, then what is kept for the others.
                    val answers = keys.map { own(engine, it) }.toMutableList()
                    val others = keys.indices.filter { answers[it] == null }
                    for (chunk in others.chunked(READ_LIMIT)) {
                        val pictures = engine.cachedSenderPictures(chunk.map { keys[it].request })
                        chunk.forEachIndexed { offset, index ->
                            if (offset < pictures.size) answers[index] = decoded(pictures[offset], keys[index].pixels)
                        }
                    }
                    answers
                }
            } catch (_: MailError) {
                emptyList()
            }
            if (generation == this.generation) {
                keys.forEachIndexed { index, key ->
                    val answer = answers.getOrNull(index)
                    when {
                        answer != null -> keep(answer, key)
                        isShown(key) -> wait(key)
                        key in stale -> forget(key)
                    }
                }
                trim()
            } else {
                toRead += keys.filter { isShown(it) }
            }
        }
        startAskers()
        reading = null
        scheduleRead()
    }

    private fun wait(key: SenderPictureKey) {
        if (!waiting.add(key)) return
        toAsk.addLast(key)
    }

    private fun startAskers() {
        while (askers.size < minOf(ASKING_AT_ONCE, toAsk.size)) {
            val job = scope().launch(start = CoroutineStart.LAZY) { askWhileWaiting() }
            askers += job
            job.invokeOnCompletion { askers.remove(job) }
            job.start()
        }
    }

    private suspend fun askWhileWaiting() {
        while (true) {
            val key = nextToAsk() ?: return
            ask(key)
        }
    }

    /** The next picture still on screen and not found yet. */
    private fun nextToAsk(): SenderPictureKey? {
        while (toAsk.isNotEmpty()) {
            val key = toAsk.removeFirst()
            waiting.remove(key)
            if (isShown(key) && key !in asking && (key !in found || key in stale)) return key
        }
        return null
    }

    private suspend fun ask(key: SenderPictureKey) {
        val host = host ?: return
        asking += key
        try {
            val generation = generation
            val result: Result<Found?> = try {
                Result.success(
                    host.call { engine ->
                        own(engine, key) ?: decoded(engine.senderPicture(key.address, key.authenticity, key.pixels), key.pixels)
                    },
                )
            } catch (error: MailError) {
                Result.failure(error)
            }
            if (generation != this.generation) {
                if (isShown(key)) {
                    toRead += key
                    scheduleRead()
                }
                return
            }
            failed.remove(key)
            val answer = result.getOrNull()
            when {
                result.isFailure -> failed += key // Asked again when it shows again, or on retry; a stale picture stays until then.
                answer != null -> keep(answer, key)
                else -> {
                    forget(key)
                    missing[key] = now()
                }
            }
            trim()
        } finally {
            asking -= key
        }
    }

    private fun keep(answer: Found, key: SenderPictureKey) {
        found[key] = answer
        stale -= key
        shown[key]?.forEach { draw(answer.image, it) }
    }

    private fun forget(key: SenderPictureKey) {
        found.remove(key)
        stale -= key
        shown[key]?.forEach { draw(null, it) }
    }

    /** Sets the slot's picture only when it is another one, so its avatar redraws only then. */
    private fun draw(image: ImageBitmap?, slot: SenderPictureSlot) {
        if (slot.image !== image) slot.image = image
    }

    private fun trim() {
        if (found.size > KEPT_AT_MOST) {
            found = found.filterKeys { isShown(it) }.toMutableMap()
            stale.retainAll(found.keys)
        }
        if (missing.size > KEPT_AT_MOST) missing = missing.filterKeys { isShown(it) }.toMutableMap()
        if (failed.size > KEPT_AT_MOST) failed = failed.filter { isShown(it) }.toMutableSet()
    }

    /** The account's picture when [key] is one of the user's own addresses and how the mail is held allows it. Disk, no network. */
    private fun own(engine: MailEngine, key: SenderPictureKey): Found? {
        val own = engine.ownPicture(key.address, key.held) ?: return null
        return decode(own.bytes, key.pixels.toInt())?.let { Found(it, null) }
    }

    /** The picture decoded to fill [pixels] square. Null for bytes that are not an image. */
    private fun decoded(picture: SenderPicture?, pixels: UInt): Found? {
        picture ?: return null
        return decode(picture.bytes, pixels.toInt())?.let { Found(it, picture.source) }
    }

    companion object {
        /** At most this many pictures are asked of the network at once. */
        const val ASKING_AT_ONCE = 4
        /** How long a missing picture stays missing before it is asked for again. */
        const val MISSING_FOR_MS = 24L * 60 * 60 * 1000
        /** The most pictures the engine reads from the device in one call. */
        const val READ_LIMIT = 1000
        /** Past this many pictures or misses, those of avatars no longer on screen are let go. */
        const val KEPT_AT_MOST = 200
    }
}
