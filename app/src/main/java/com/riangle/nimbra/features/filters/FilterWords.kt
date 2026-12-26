package com.riangle.nimbra.features.filters

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.core.MailFilter
import com.riangle.nimbra.model.FilterField
import com.riangle.nimbra.model.FilterSearch
import com.riangle.nimbra.model.MailLabel

/** The field's name. */
val FilterField.label: Int
    get() = when (this) {
        FilterField.From -> R.string.filters_from
        FilterField.To -> R.string.filters_to
        FilterField.Subject -> R.string.filters_subject
        FilterField.Words -> R.string.filters_words
        FilterField.Without -> R.string.filters_without
        FilterField.Attachment -> R.string.filters_attachment
    }

/** Several of a line's values: any is enough. */
@Composable
internal fun either(values: List<String>): String = values.joinToString(" ${stringResource(R.string.filters_or)} ")

/** A filter's search in words: "Subject invoice or receipt, Has an attachment". */
@Composable
internal fun searchInWords(query: String): String {
    val lines = FilterSearch.read(query).map { line ->
        val label = stringResource(line.field.label)
        when (line.field) {
            FilterField.Words -> either(line.values)
            FilterField.Attachment -> label
            else -> "$label ${either(line.values)}"
        }
    }
    return lines.joinToString(", ")
}

/** What a filter does: "Skip the inbox, label Finance"; empty when all of it was for a label that is gone. */
@Composable
internal fun actionsInWords(filter: MailFilter, labels: List<MailLabel>, hasLabels: Boolean): String {
    val names = labels.associate { it.id to it.name }
    val does = buildList {
        if (filter.trash) add(stringResource(R.string.filters_does_trash))
        // On an account with labels, moving is a label and out of the inbox.
        if (!filter.trash && (filter.archive || (hasLabels && filter.moveTo != null))) add(stringResource(R.string.filters_does_archive))
        if (filter.markRead) add(stringResource(R.string.filters_does_read))
        if (filter.star) add(stringResource(R.string.filters_does_star))
        val places = (filter.labelIds + listOfNotNull(filter.moveTo)).distinct().mapNotNull(names::get)
        if (!filter.trash) for (name in places) add(stringResource(if (hasLabels) R.string.filters_does_label else R.string.filters_does_move, name))
    }
    return does.joinToString(", ").replaceFirstChar { it.titlecase() }
}
