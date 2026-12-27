package com.riangle.nimbra.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.model.Words

/** The text of words the model handed over: a string resource, or text as it came. */
@Composable
fun Words.text(): String = when (this) {
    is Words.Resource -> stringResource(id, *args.toTypedArray())
    is Words.Verbatim -> text
    is Words.Number -> pluralStringResource(id, count, count)
    is Words.Counted -> pluralStringResource(id, list.size, Words.joined(list, LocalConfiguration.current.locales[0]))
    is Words.At -> stringResource(id, Words.time(atMs))
    is Words.Because -> stringResource(id, why.text())
    is Words.Listing -> stringResource(id, *(args + Words.joined(list, LocalConfiguration.current.locales[0])).toTypedArray())
}
