package com.riangle.nimbra.features.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SheetTitle
import com.riangle.nimbra.design.text
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.Composer
import com.riangle.nimbra.model.TemplateSaving
import com.riangle.nimbra.model.TemplateText
import com.riangle.nimbra.model.Words
import com.riangle.nimbra.model.renameTemplate
import com.riangle.nimbra.model.saveTemplate
import com.riangle.nimbra.model.templateNamed
import kotlinx.coroutines.launch

/**
 * Save as template: names what is written in [composer], starting from its subject or its first
 * line. A name another template has is said under it, and the button replaces that one.
 * [onSaved] is given the name it was kept under.
 */
@Composable
fun SaveTemplateSheet(model: AppModel, composer: Composer, onSaved: (String) -> Unit, onDone: () -> Unit) {
    val untitled = stringResource(R.string.template_untitled)
    val start = remember { composer.subject.trim().ifEmpty { TemplateText.firstLine(composer.written) }.take(TemplateText.NAME_LENGTH) }
    var name by remember { mutableStateOf(start) }
    // The name another template is known to have. Any other name typed since is not to replace one.
    var taken by remember { mutableStateOf<String?>(null) }
    val exists = taken == name
    LaunchedEffect(name) { taken = name.takeIf { model.templateNamed(it.ifBlank { untitled }) != null } }
    var refused by remember { mutableStateOf<Words?>(null) }
    NameSheet(
        title = stringResource(R.string.template_save_title),
        detail = stringResource(R.string.template_save_detail),
        start = start,
        note = when {
            refused != null -> Note.Refused(refused!!)
            exists -> Note.Exists
            else -> Note.Hint
        },
        button = stringResource(if (exists) R.string.template_replace else R.string.template_save),
        onName = {
            name = it
            refused = null
        },
        onSave = { typed, close ->
            model.saveTemplate(composer, typed, untitled, replacing = taken == typed) { saving ->
                when (saving) {
                    is TemplateSaving.Saved -> {
                        onSaved(saving.name)
                        close()
                    }
                    TemplateSaving.NameExists -> taken = typed
                    is TemplateSaving.Refused -> refused = saving.why
                }
            }
        },
        onDone = onDone,
    )
}

/** Rename: the same sheet, without its detail. A name left empty changes nothing. */
@Composable
fun RenameTemplateSheet(model: AppModel, template: MailTemplate, onDone: () -> Unit) {
    var refused by remember { mutableStateOf<Words?>(null) }
    NameSheet(
        title = stringResource(R.string.template_rename),
        detail = null,
        start = template.name,
        note = refused?.let { Note.Refused(it) },
        button = stringResource(R.string.template_save),
        onName = { refused = null },
        onSave = { name, close -> model.renameTemplate(template.id, name) { why -> if (why == null) close() else refused = why } },
        onDone = onDone,
    )
}

/** The line under the name. */
private sealed interface Note {
    /** Its name is how one is replaced. */
    data object Hint : Note
    data object Exists : Note
    data class Refused(val why: Words) : Note
}

/** The sheet: [start] in the field, all of it selected; [onName] as another is typed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NameSheet(
    title: String,
    detail: String?,
    start: String,
    note: Note?,
    button: String,
    onName: (String) -> Unit,
    onSave: (String, close: () -> Unit) -> Unit,
    onDone: () -> Unit,
) {
    val colors = NimbraTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var field by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { onDone() } }
    val save = { onSave(field.text, close) }
    LaunchedEffect(Unit) { focus.requestFocus() }

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textFaint) },
    ) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            SheetTitle(title)
            Column(Modifier.padding(horizontal = 20.dp)) {
                if (detail != null) {
                    Text(detail, style = NimbraTextStyle.Subhead.style, color = colors.textSecondary, modifier = Modifier.padding(bottom = 14.dp))
                }
                NameField(
                    field,
                    {
                        if (it.text != field.text) onName(it.text)
                        field = it
                    },
                    focus,
                    save,
                )
                Text(
                    when (note) {
                        Note.Hint -> stringResource(R.string.template_replace_how)
                        Note.Exists -> stringResource(R.string.template_replaces)
                        is Note.Refused -> note.why.text()
                        null -> ""
                    },
                    style = NimbraTextStyle.Subhead.style,
                    color = when (note) {
                        Note.Exists -> colors.accentAmber
                        is Note.Refused -> colors.accentRose
                        else -> colors.textTertiary
                    },
                    modifier = Modifier
                        .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 14.dp)
                        .semantics { if (note == Note.Exists || note is Note.Refused) liveRegion = LiveRegionMode.Polite },
                )
                PrimaryButton(button, onClick = save)
            }
        }
    }
}

@Composable
private fun NameField(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, focus: FocusRequester, onDone: () -> Unit) {
    val colors = NimbraTheme.colors
    val label = stringResource(R.string.template_name)
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .background(colors.surfaceHover, shape)
            .border(1.dp, colors.borderSubtle, shape)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.text.isEmpty()) Text(label, style = NimbraTextStyle.Body.style, color = colors.textFaint)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = NimbraTextStyle.Body.style.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label },
        )
    }
}
