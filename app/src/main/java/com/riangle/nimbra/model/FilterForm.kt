package com.riangle.nimbra.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.riangle.nimbra.core.MailFilter
import com.riangle.nimbra.core.ThreadRow
import java.util.concurrent.atomic.AtomicLong

/** The mail a new filter is made from ("Filter messages like this"): who wrote it, and its subject's words to tap. */
class FilterSource(val address: String, subject: String) {
    val domain: String = address.substringAfterLast('@')

    /** Everyone there, as a value of From: the engine looks inside addresses, and `mail.com` alone is in `gmail.com` too. */
    val everyone: String = "@$domain"
    val words = SubjectWords(subject)
}

/** One line of a filter's page: its values so far, and what is being typed after them, which counts too. */
class FilterFormLine(val field: FilterField, values: List<String> = emptyList()) {
    val id: Long = ids.incrementAndGet()
    var values: List<String> by mutableStateOf(values)
        internal set
    var typed: String by mutableStateOf("")
        internal set

    /** Its values, what is typed among them. */
    val all: List<String> get() = (values + FilterSearch.values(this.field, typed)).distinct()

    private companion object {
        val ids = AtomicLong()
    }
}

/** How much mail a filter's search catches now. */
sealed interface FilterCount {
    /** Nothing to say: no search yet, one that is refused, or the count failed (offline). */
    data object Unknown : FilterCount
    data object Counting : FilterCount

    /** [count] messages; [MOST] stands for that many or more. */
    data class Known(val count: Int) : FilterCount

    companion object {
        const val MOST = 500
    }
}

/** Why a filter is not saved, said under the part it is about. */
enum class FilterRefusal { NeedsMatch, CannotUse, NeedsAction, TooMany, NotSaved }

/** What a filter does that is on or off. */
enum class FilterAction { Archive, Read, Star, Trash }

/** The mail a filter's search catches now, on its own page: null [rows] while it is being listed. */
data class CaughtMail(val rows: List<ThreadRow>? = null, val hasMore: Boolean = false, val failed: Boolean = false)

/**
 * A filter being made or changed (iOS: FilterForm): the lines of its search and what it does,
 * as typed. The model keeps it while its page is up, so turning the phone loses nothing. A new
 * one has no [filter]; one made from a mail has its [source]. [hasLabels]: the account has
 * labels, several on a mail; else folders, and mail is moved to one. Main thread.
 */
class FilterForm(
    val accountId: String,
    val hasLabels: Boolean,
    val filter: MailFilter? = null,
    val source: FilterSource? = null,
    /** Called after each change (the model counts again). */
    private val changed: (FilterForm) -> Unit = {},
) {
    val lines = mutableStateListOf<FilterFormLine>()
    var archive by mutableStateOf(filter?.archive == true || (hasLabels && filter?.moveTo != null))
        private set
    var read by mutableStateOf(filter?.markRead == true)
        private set
    var star by mutableStateOf(filter?.star == true)
        private set
    var trash by mutableStateOf(filter?.trash == true)
        private set

    /** The labels it puts on, or the one folder it moves to; one that is gone stays until it is saved. */
    var places: List<String> by mutableStateOf(
        (filter?.labelIds.orEmpty() + listOfNotNull(filter?.moveTo)).distinct().let { if (hasLabels) it else it.take(1) },
    )
        private set

    /** Do it to the mail already there too, once saved. */
    var alsoExisting by mutableStateOf(false)

    var count: FilterCount by mutableStateOf(FilterCount.Unknown)
        internal set
    /** The search [count] is of. */
    internal var counted: String? = null
    var refusal: FilterRefusal? by mutableStateOf(null)
        private set

    /** Bumped at each refusal: the same one again is shown and said again. */
    var refusals by mutableIntStateOf(0)
        private set
    var isSaving by mutableStateOf(false)
        internal set

    /** The mail it catches, while that page is over the form. */
    var caught: CaughtMail? by mutableStateOf(null)
        internal set

    /** The line to put the cursor in, once. */
    var focus: Long? by mutableStateOf(null)

    /** Made from a mail, only "+ More" is there until it is tapped. */
    var showsMore by mutableStateOf(source == null)
        private set

    /** Where in the subject the words last tapped are. */
    private var tapped: IntRange? by mutableStateOf(null)

    /** The search as it was opened: written back as it is while its lines say the same. */
    private val opened: List<FilterLine>

    init {
        when {
            filter != null -> FilterSearch.read(filter.query).forEach { lines += FilterFormLine(it.field, it.values) }
            source != null -> {
                lines += FilterFormLine(FilterField.From, listOf(source.address))
                if (source.words.words.isNotEmpty()) lines += FilterFormLine(FilterField.Subject)
            }
            else -> lines += FilterFormLine(FilterField.From).also { focus = it.id }
        }
        opened = asked()
    }

    val isNew: Boolean get() = filter == null

    private fun asked(): List<FilterLine> = lines.map { FilterLine(it.field, it.all) }.filterNot { it.isEmpty }

    /** What it searches for, in the engine's words. */
    val query: String
        get() {
            val lines = asked()
            return if (filter != null && lines == opened) filter.query else FilterSearch.write(lines)
        }

    /**
     * The filter as it is saved, over the one it was: [known], the account's labels, leaves out
     * those that are gone (none known: each is taken to be there).
     */
    fun made(known: List<MailLabel>): MailFilter {
        val there = places.filter { id -> known.isEmpty() || known.any { it.id == id } }.takeUnless { trash }.orEmpty()
        val folder = if (hasLabels) null else there.firstOrNull()
        return MailFilter(
            id = filter?.id.orEmpty(), query = query,
            archive = archive && !trash && folder == null, markRead = read, star = star,
            labelIds = if (hasLabels) there else emptyList(), moveTo = folder, trash = trash,
            madeMs = filter?.madeMs ?: 0,
        )
    }

    // The search

    /** What can be added: not a field that has an empty line already, and once for what is asked once. */
    val addable: List<FilterField>
        get() = FilterField.entries.filter { field ->
            when (field) {
                FilterField.Without, FilterField.Attachment -> lines.none { it.field == field }
                else -> lines.none { it.field == field && it.all.isEmpty() }
            }
        }

    fun showMore() {
        showsMore = true
    }

    /** A line for [field], with the cursor in it. */
    fun add(field: FilterField) {
        val line = FilterFormLine(field)
        lines += line
        if (field != FilterField.Attachment) focus = line.id
        change()
    }

    fun remove(line: FilterFormLine) {
        lines -= line
        change()
    }

    /** What is typed in [line]; a comma or OR after a value makes it one. */
    fun type(line: FilterFormLine, text: String) {
        if (line.typed == text) return
        line.typed = text
        if (FilterSearch.endsValue(text)) return keep(line)
        change()
    }

    /** What is typed in [line] becomes a value of it (Return, a comma, +). */
    fun keep(line: FilterFormLine) {
        line.values = line.all
        line.typed = ""
        change()
    }

    fun remove(value: String, line: FilterFormLine) {
        line.values = line.values - value
        change()
    }

    /** Backspace with nothing typed: the last value goes. False when there is none. */
    fun removeLast(line: FilterFormLine): Boolean {
        if (line.typed.isNotEmpty() || line.values.isEmpty()) return false
        line.values = line.values.dropLast(1)
        change()
        return true
    }

    // From a mail

    /** The line the mail's chips fill: the first of its field. */
    fun isSuggested(line: FilterFormLine): Boolean = source != null && lines.firstOrNull { it.field == line.field } === line

    /** From takes in everyone of the sender's domain. */
    fun takesDomain(line: FilterFormLine): Boolean = source != null && line.all.any { it.equals(source.everyone, ignoreCase = true) }

    /** Anyone at the domain in the sender's place, or the sender alone again; the line's other values stay. */
    fun toggleDomain(line: FilterFormLine) {
        val source = source ?: return
        val (old, new) = if (takesDomain(line)) source.everyone to source.address else source.address to source.everyone
        val all = line.all
        val at = all.indexOfFirst { it.equals(old, ignoreCase = true) }
        line.values = (if (at < 0) all + new else all.mapIndexed { index, value -> if (index == at) new else value }).distinctBy { it.lowercase() }
        line.typed = ""
        change()
    }

    /** The subject's words picked now. */
    fun picked(line: FilterFormLine): IntRange? = source?.words?.picked(line.all, tapped)

    /** A tap on one of the subject's words: those picked are one value of [line], in its place. */
    fun tap(word: Int, line: FilterFormLine) {
        val words = source?.words ?: return
        val picked = picked(line)
        val next = words.tapped(word, picked)
        val old = picked?.let(words::phrase)
        val phrase = next?.let(words::phrase)
        val all = line.all
        val at = all.indexOfFirst { it.equals(old, ignoreCase = true) }
        line.values = when {
            at < 0 -> all + listOfNotNull(phrase)
            phrase == null -> all.filterIndexed { index, _ -> index != at }
            else -> all.mapIndexed { index, value -> if (index == at) phrase else value }
        }.distinctBy { it.lowercase() }
        line.typed = ""
        tapped = next
        change()
    }

    // What it does

    fun turn(action: FilterAction, on: Boolean) = act {
        when (action) {
            FilterAction.Archive -> archive = on
            FilterAction.Read -> read = on
            FilterAction.Star -> star = on
            FilterAction.Trash -> trash = on
        }
    }

    /** A tap on a label: on, or off. A folder takes the place of the one there; null is none. */
    fun pick(id: String?) = act {
        places = when {
            id == null -> emptyList()
            !hasLabels -> listOf(id)
            id in places -> places - id
            else -> places + id
        }
    }

    private fun act(change: () -> Unit) {
        change()
        refusal = null
    }

    // Refusals

    internal fun startSaving() {
        refusal = null
        isSaving = true
    }

    internal fun refuse(why: FilterRefusal) {
        refusal = why
        refusals += 1
    }

    private fun change() {
        refusal = null
        changed(this)
    }
}
