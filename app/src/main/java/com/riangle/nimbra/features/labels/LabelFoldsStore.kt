package com.riangle.nimbra.features.labels

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.riangle.nimbra.model.LabelFolds

/**
 * The labels folded in Mailboxes, kept over a relaunch ([LabelFolds], iOS:
 * `@AppStorage("FoldedLabels")`). Every screen that reads it sees another's change at once.
 */
@Composable
fun rememberLabelFolds(): MutableState<String> {
    val preferences = LocalContext.current.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    val folds = remember { FoldsState(preferences) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == LabelFolds.KEY) folds.stored.value = preferences.getString(LabelFolds.KEY, "").orEmpty()
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return folds
}

/** The folds as a state, written through to the preferences. */
private class FoldsState(private val preferences: SharedPreferences) : MutableState<String> {
    val stored = mutableStateOf(preferences.getString(LabelFolds.KEY, "").orEmpty())

    override var value: String
        get() = stored.value
        set(new) {
            stored.value = new
            preferences.edit().putString(LabelFolds.KEY, new).apply()
        }

    override fun component1() = value
    override fun component2(): (String) -> Unit = { value = it }
}

private const val PREFERENCES = "labels"
