package com.riangle.nimbra.model

import com.riangle.nimbra.core.AvatarSource
import com.riangle.nimbra.core.AvatarSourceId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Settings › Appearance › Profile Pictures (iOS: AppModel+Avatars.swift): where senders'
// pictures come from, in the order they are tried, each on or off. A change shows at once, is
// kept by the engine, and the pictures on screen are looked up again; refused, the engine's own
// order comes back and the alert says why.

private fun AppModel.showSources(sources: List<AvatarSource>) =
    _state.update { it.copy(settings = it.settings.copy(avatarSources = sources)) }

/** Reads the sources the engine keeps. Memory. */
suspend fun AppModel.loadAvatarSources() {
    engine(null) { it.avatarSources() }?.let { showSources(it) }
}

/** Turns a source on or off. */
fun AppModel.setAvatarSource(id: AvatarSourceId, enabled: Boolean) {
    work.launch { switchAvatarSource(id, enabled) }
}

internal suspend fun AppModel.switchAvatarSource(id: AvatarSourceId, enabled: Boolean) {
    val sources = _state.value.settings.avatarSources
    val index = sources.indexOfFirst { it.id == id }
    if (index < 0 || sources[index].enabled == enabled) return
    showSources(sources.mapIndexed { at, source -> if (at == index) source.copy(enabled = enabled) else source })
    saveAvatarSources()
}

/** The sources Profile Pictures lists: Contacts only while it can give photos. */
val AppState.shownAvatarSources: List<AvatarSource>
    get() = settings.avatarSources.filter { it.id != AvatarSourceId.APPLE || contacts.isReading }

/** Moves the shown source at [from] to [to] among those shown ([shownAvatarSources]); one not shown keeps its place in the order. */
fun AppModel.moveAvatarSource(from: Int, to: Int) {
    work.launch { moveAvatarSources(from, to) }
}

internal suspend fun AppModel.moveAvatarSources(from: Int, to: Int) {
    val state = _state.value
    val before = state.settings.avatarSources
    val moved = state.shownAvatarSources.toMutableList()
    if (from !in moved.indices) return
    moved.add(to.coerceIn(0, moved.size - 1), moved.removeAt(from))
    before.forEachIndexed { index, hidden ->
        if (moved.none { it.id == hidden.id }) moved.add(minOf(index, moved.size), hidden)
    }
    showSources(moved)
    if (moved == before) return
    saveAvatarSources()
}

/** Writes the sources as they are now, after any write still on its way, so the engine ends with the last change made. */
private suspend fun AppModel.saveAvatarSources() {
    avatarSourcesEdits += 1
    val edit = avatarSourcesEdits
    val previous = avatarSourcesWrite
    val write = work.async(start = CoroutineStart.LAZY) {
        previous?.join()
        val sources = _state.value.settings.avatarSources
        engine(null, report = true) { it.setAvatarSources(sources) } != null
    }
    avatarSourcesWrite = write
    write.start()
    if (write.await()) {
        pictures.sourcesChanged(_state.value.settings.avatarSources)
    } else if (edit == avatarSourcesEdits) {
        loadAvatarSources()
    }
}
