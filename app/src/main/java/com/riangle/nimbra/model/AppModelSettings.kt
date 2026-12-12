package com.riangle.nimbra.model

import com.riangle.nimbra.core.Preferences
import kotlinx.coroutines.flow.update

// The engine's preferences (iOS: AppModel+Settings.swift's loadPreferences and setPreference).
// Settings itself comes with its own screens.

/** Reads the engine's preferences. Disk. Null when they could not be read. */
internal suspend fun AppModel.loadPreferences(): Preferences? {
    val read = engine(null) { it.preferences() } ?: return null
    _state.update { it.copy(preferences = read) }
    return read
}

/**
 * Changes the preferences: shown at once, kept by the engine, and put back when the engine
 * refuses (the notice says why). What was kept, or null when refused.
 */
internal suspend fun AppModel.setPreferences(changed: Preferences): Preferences? {
    val before = _state.value.preferences
    if (before == changed) return changed
    _state.update { it.copy(preferences = changed) }
    if (engine(null, report = true) { it.setPreferences(changed) } == null) {
        _state.update { it.copy(preferences = before) }
        return null
    }
    return changed
}
