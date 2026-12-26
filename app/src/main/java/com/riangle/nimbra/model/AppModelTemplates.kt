package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.DeletedTemplate
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.core.TemplateException
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Templates (iOS: AppModel+Templates.swift; the engine's `templates.rs`): messages saved to
// start others from, one list for every account and Space, kept with the engine's settings. The
// composer's panel adds one to the message, Mailboxes › Templates starts a message with one.

/** The most templates the engine keeps (`MAX_TEMPLATES`), for the words that say so. */
const val MOST_TEMPLATES = 100

/** The templates as last read, and the one just deleted, while its place offers Undo. */
data class TemplatesState(
    /** In the order they were made; null until read. */
    val saved: List<SavedTemplate>? = null,
    val deleted: DeletedTemplate? = null,
    /** Why Undo could not bring [deleted] back. */
    val undoRefused: Words? = null,
)

/** A template and its text on one line, made as it is read: a picture in it can be large. */
data class SavedTemplate(val template: MailTemplate, val preview: String) {
    constructor(template: MailTemplate) : this(template, TemplateText.of(template.html))
}

/** A row of the templates' list: a template, or the place of the one just deleted. */
sealed interface TemplateEntry {
    data class Saved(val saved: SavedTemplate) : TemplateEntry
    data class Deleted(val name: String, val refused: Words?) : TemplateEntry
}

/** The rows for what is searched ([query]: in the name and the subject), the one just deleted in its place. */
fun TemplatesState.entries(query: String = ""): List<TemplateEntry> {
    val wanted = query.trim()
    val rows = saved.orEmpty().map { it to TemplateEntry.Saved(it) }
    val found = { row: SavedTemplate -> wanted.isEmpty() || "${row.template.name} ${row.template.subject}".contains(wanted, ignoreCase = true) }
    val place = deleted?.place?.toInt()?.coerceAtMost(rows.size)
    return buildList {
        rows.forEachIndexed { index, (row, entry) ->
            if (index == place) add(TemplateEntry.Deleted(deleted.template.name, undoRefused))
            if (found(row)) add(entry)
        }
        if (place == rows.size) add(TemplateEntry.Deleted(deleted.template.name, undoRefused))
    }
}

/** Whether there is nothing to list, once read: how to make one is said instead. */
val TemplatesState.isEmpty: Boolean get() = saved?.isEmpty() == true && deleted == null

/** What became of a message to save as a template. */
sealed interface TemplateSaving {
    data class Saved(val name: String) : TemplateSaving
    /** Another has the name: nothing was saved, Replace is to be asked for. */
    data object NameExists : TemplateSaving
    data class Refused(val why: Words) : TemplateSaving
}

// Reading

/** Reads the templates; of two reads under way, the one started last counts. Memory only. */
internal suspend fun AppModel.loadTemplates() {
    val read = ++templateReads
    val saved = engine(null) { engine -> engine.templates().map(::SavedTemplate) } ?: return
    if (read == templateReads) _state.update { it.copy(templates = it.templates.copy(saved = saved)) }
}

/** The panel or the page opened: the templates as they are now, nothing to undo. */
fun AppModel.showTemplates() {
    forgetDeletedTemplate()
    work.launch { loadTemplates() }
}

/** Something else was done where Undo is offered: it goes. */
fun AppModel.forgetDeletedTemplate() {
    if (_state.value.templates.deleted != null) _state.update { it.copy(templates = it.templates.copy(deleted = null, undoRefused = null)) }
}

/** The template that has a name, as the engine compares them (case and spaces aside). */
suspend fun AppModel.templateNamed(name: String): MailTemplate? = engine(null) { it.templateNamed(name) }

// Using

/**
 * A template added to the message: its subject when the message has none. Its text goes in
 * through the editor's page (`ComposeEditorModel.insertTemplate`), which says what changed.
 */
fun AppModel.useTemplate(template: MailTemplate, composer: Composer) {
    forgetDeletedTemplate()
    if (composer.subject.isBlank() && template.subject.isNotEmpty()) {
        composer.subject = template.subject
        composerChanged(composer)
    }
}

// Changing

/**
 * Saves what the user wrote in [composer] as a template: its subject and its text with the
 * pictures in it, never the signature or the quote. [replacing]: the user was told another has
 * the name. Disk.
 */
fun AppModel.saveTemplate(composer: Composer, name: String, untitled: String, replacing: Boolean, done: (TemplateSaving) -> Unit) {
    val subject = composer.subject
    val written = composer.written
    changeTemplates(
        change = { engine ->
            if (!replacing && engine.templateNamed(name.ifBlank { untitled }) != null) TemplateSaving.NameExists
            else TemplateSaving.Saved(engine.saveTemplate(name, untitled, subject, written).name)
        },
        refused = { done(TemplateSaving.Refused(it.words)) },
        done = done,
    )
}

/** Renames a template; an empty name changes nothing. [done] is given why it was refused, or null. Disk. */
fun AppModel.renameTemplate(id: String, name: String, done: (Words?) -> Unit) =
    changeTemplates(change = { it.renameTemplate(id, name) }, refused = { done(it.words) }) { done(null) }

/** Deletes a template at once; its place offers Undo. Disk. */
fun AppModel.deleteTemplate(id: String) = changeTemplates(
    change = { it.deleteTemplate(id) },
    settled = { deleted -> copy(deleted = deleted, undoRefused = null) },
    refused = { error -> _state.update { it.copy(alert = error) } },
)

/** Puts the template just deleted back in its place, or says there why it cannot be. Disk. */
fun AppModel.undoDeletedTemplate() {
    val deleted = _state.value.templates.deleted ?: return
    changeTemplates(
        change = { it.restoreTemplate(deleted) },
        settled = { if (this.deleted == deleted) copy(deleted = null, undoRefused = null) else this },
        refused = { error ->
            _state.update { if (it.templates.deleted == deleted) it.copy(templates = it.templates.copy(undoRefused = error.words)) else it }
        },
    )
}

/** One [change] on the engine, then the list as it left it, [settled] with it at once. */
private fun <T> AppModel.changeTemplates(
    change: (MailEngine) -> T,
    settled: TemplatesState.(T) -> TemplatesState = { this },
    refused: (MailError) -> Unit,
    done: (T) -> Unit = {},
) {
    val host = host ?: return
    work.launch {
        val read = ++templateReads
        val (made, saved) = try {
            host.call { engine -> change(engine) to engine.templates().map(::SavedTemplate) }
        } catch (error: MailError) {
            refused(error)
            return@launch
        }
        _state.update { state ->
            val list = if (read == templateReads) state.templates.copy(saved = saved) else state.templates
            state.copy(templates = list.settled(made))
        }
        // Read again when something else was read or changed meanwhile.
        if (read != templateReads) loadTemplates()
        done(made)
    }
}

/** Why the engine refused a template, in the app's words. */
internal fun templateRefusal(error: TemplateException): MailError = when (error) {
    is TemplateException.Empty -> MailError.Worded(R.string.template_empty)
    is TemplateException.TooLarge -> MailError.Worded(R.string.template_too_large)
    is TemplateException.NoRoom -> MailError.Worded(R.string.template_no_room)
    is TemplateException.Full -> MailError.Worded(R.string.template_full, listOf("$MOST_TEMPLATES"))
    is TemplateException.NameTaken -> MailError.Worded(R.string.template_taken)
    is TemplateException.Failed -> MailError.Failed(error.reason)
}
