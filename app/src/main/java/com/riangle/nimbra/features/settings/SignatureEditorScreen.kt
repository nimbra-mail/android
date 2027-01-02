package com.riangle.nimbra.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SegmentedControl
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.design.color
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.design.text
import com.riangle.nimbra.features.compose.ComposeEditor
import com.riangle.nimbra.features.compose.ComposeEditorModel
import com.riangle.nimbra.features.compose.LinkDialog
import com.riangle.nimbra.features.compose.Tool
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.SignatureHTML
import com.riangle.nimbra.model.SignatureParts
import com.riangle.nimbra.model.SignaturePicture
import com.riangle.nimbra.model.SignaturePictures
import com.riangle.nimbra.model.Words
import com.riangle.nimbra.model.deleteSignature
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.functions
import com.riangle.nimbra.model.loadSignatures
import com.riangle.nimbra.model.picture
import com.riangle.nimbra.model.saveSignature
import com.riangle.nimbra.model.signatureParts
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How the signature is edited: as text with formatting, as its HTML, or seen as sent (iOS: SignatureEditorMode). */
enum class SignatureEditorMode(val label: Int) {
    Text(R.string.mode_text),
    Html(R.string.mode_html),
    Preview(R.string.mode_preview),
}

/** A style the formatting bar toggles (iOS: SignatureStyle): its glyph, its name, and the editor's command. */
enum class SignatureStyle(val icon: NimbraIcon, val label: Int, val command: String) {
    Bold(NimbraIcon.Bold, R.string.bold, "bold"),
    Italic(NimbraIcon.Italic, R.string.italic, "italic"),
    Underline(NimbraIcon.Underline, R.string.underline, "underline"),
}

/** The longest name a signature takes, on one line. */
private const val NAME_LIMIT = 60

/**
 * 08 · Settings · Signature (iOS: SignatureEditorView): its name, whether it is the account's
 * default, and its content as formatted text, as HTML, or previewed. Kept with Save; leaving
 * by any other way (back, the arrow, the sheet dragged down) asks first when something changed. A new signature ([signatureId] null) is added when it is kept.
 *
 * Text is the composer's editor page (`ComposeEditor`, with its locked-down web view), so it
 * writes the same HTML a message does; HTML that page cannot keep (images, tables, lists) is
 * edited as HTML instead, as on iOS. The signature's own picture stands beside or above that
 * text, in a card under the editor ([SignaturePictureCard]).
 */
@Composable
fun SignatureEditorScreen(model: AppModel, state: AppState, accountId: String, signatureId: String?, isStart: Boolean, guard: SheetGuard, closeSheet: () -> Unit, onBack: () -> Unit) {
    val colors = NimbraTheme.colors
    val scope = rememberCoroutineScope()
    val editor = remember { ComposeEditorModel() }
    val signature = state.signatures[accountId]?.firstOrNull { it.id == signatureId }
    val accountName = state.account(accountId)?.displayName.orEmpty()
    val untitled = stringResource(R.string.signature)

    var isLoaded by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var isDefault by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(SignatureEditorMode.Text) }
    /** The HTML: what is edited in HTML, and the content when the text editor cannot keep all of it. */
    var source by rememberSaveable { mutableStateOf("") }
    /** What the text editor holds now, as HTML, without the [picture]. */
    var written by rememberSaveable { mutableStateOf("") }
    /** The picture beside or above what is written. */
    var picture by rememberSaveable(stateSaver = PictureSaver) { mutableStateOf<SignaturePicture?>(null) }
    /** Whether [written] and [picture] are the [source]'s, whose picture takes a moment to read: until then the source counts. */
    var isRead by rememberSaveable { mutableStateOf(false) }
    var reading by remember { mutableStateOf<Job?>(null) }
    var isComplete by rememberSaveable { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var asksForLink by remember { mutableStateOf(false) }
    var typedLink by remember { mutableStateOf("") }
    /** What there was to start with, once read. */
    var original by rememberSaveable { mutableStateOf<List<String>?>(null) }
    /** Asked before the changes are lost: what leaves once they may be. */
    var leaving by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmsDelete by remember { mutableStateOf(false) }

    fun showParts(parts: SignatureParts) {
        isComplete = SignatureHTML.text(parts.text).isComplete
        written = parts.text
        picture = parts.picture
        isRead = true
        if (isComplete) editor.load(parts.text, null, focus = false)
    }

    fun readSource() {
        reading?.cancel()
        isRead = false
        if (SignaturePictures.SCHEME !in source) return showParts(SignatureParts(source, null))
        reading = scope.launch { showParts(model.signatureParts(source)) }
    }

    LaunchedEffect(Unit) {
        editor.changed = { html, _ -> written = html }
        editor.ready = { if (mode == SignatureEditorMode.Text && isComplete && isRead) editor.load(written, null, focus = false) }
        if (isLoaded) {
            // Put away while a picture was being read: read again.
            if (mode == SignatureEditorMode.Text && !isRead) readSource()
            return@LaunchedEffect
        }
        isLoaded = true
        if (state.signatures[accountId] == null) model.loadSignatures(accountId)
        val found = model.state.value.signatures[accountId]?.firstOrNull { it.id == signatureId }
        if (found != null) {
            name = found.name
            isDefault = found.isDefault
            source = found.html
        } else {
            name = untitled
            isDefault = model.state.value.signatures[accountId].isNullOrEmpty()
        }
        readSource()
    }

    /** The HTML as it stands: from the text editor when it holds it all, else as typed. */
    fun currentHtml(): String {
        if (mode != SignatureEditorMode.Text || !isComplete || !isRead) return source
        return picture?.let { SignaturePictures.html(written, it, model.functions) } ?: written
    }

    val now = listOf(name, isDefault.toString(), currentHtml())
    // Its picture is being read again: what is written is not known for a moment.
    val isKnown = mode != SignatureEditorMode.Text || isRead
    LaunchedEffect(isKnown, isLoaded) { if (isLoaded && isKnown && original == null) original = now }
    val isChanged = original != null && isKnown && !isSaving && now != original
    BackHandler(isChanged) { leaving = onBack }
    DisposableEffect(isChanged) {
        if (isChanged) guard.asks = { leaving = closeSheet }
        onDispose { guard.asks = null }
    }

    fun switchMode(to: SignatureEditorMode) {
        if (to == mode) return
        source = currentHtml()
        mode = to
        if (to == SignatureEditorMode.Text) readSource()
    }

    val save: () -> Unit = save@{
        if (isSaving) return@save
        isSaving = true
        scope.launch {
            val kept = model.saveSignature(signatureId, accountId, name.trim(), currentHtml().trim(), isDefault)
            isSaving = false
            if (kept != null) {
                original = null
                onBack()
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            EditorNavBar(stringResource(R.string.signature), isStart, { if (isChanged) leaving = onBack else onBack() }, save, enabled = !isSaving)
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GroupCard {
                    FieldRow(
                        label = stringResource(R.string.signature_name),
                        value = name,
                        onValueChange = { typed -> name = typed.takeWhile { it != '\n' }.take(NAME_LIMIT) },
                        divider = false,
                        placeholder = stringResource(R.string.untitled),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    ToggleRow(stringResource(R.string.default_for, accountName), isDefault, { isDefault = it })
                }
                SegmentedControl(
                    options = SignatureEditorMode.entries.map { it to stringResource(it.label) },
                    selection = mode,
                    onSelect = ::switchMode,
                    modifier = Modifier.padding(top = 4.dp),
                )
                EditorCard(Modifier.padding(top = 4.dp)) {
                    when (mode) {
                        SignatureEditorMode.Text -> if (isComplete) {
                            ComposeEditor(editor, Modifier.fillMaxWidth().height(220.dp), label = stringResource(R.string.signature), placeholder = "")
                        } else {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(stringResource(R.string.signature_incomplete), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary)
                                Text(
                                    stringResource(R.string.edit_in_html),
                                    style = NimbraTextStyle.SubheadMedium.style,
                                    color = colors.accent,
                                    modifier = Modifier.clickable(role = Role.Button) { switchMode(SignatureEditorMode.Html) },
                                )
                            }
                        }
                        SignatureEditorMode.Html -> {
                            val label = stringResource(R.string.signature_html)
                            BasicTextField(
                                value = source,
                                onValueChange = { source = it },
                                textStyle = NimbraTextStyle.Mono.style.copy(color = colors.textPrimary),
                                cursorBrush = SolidColor(colors.accent),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 176.dp)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .semantics { contentDescription = label },
                            )
                        }
                        SignatureEditorMode.Preview -> if (SignaturePictures.SCHEME in source) {
                            PicturePreview(model, source)
                        } else {
                            val image = stringResource(R.string.image_placeholder)
                            val imageWith = stringResource(R.string.image_with_alt, "%s")
                            val preview = SignatureHTML.text(
                                currentHtml(),
                                preview = true,
                                link = SpanStyle(color = colors.accent, textDecoration = TextDecoration.Underline),
                                image = { alt -> if (alt.isEmpty()) image else imageWith.replace("%s", alt) },
                            ).text
                            Box(Modifier.fillMaxWidth().heightIn(min = 176.dp).padding(horizontal = 16.dp, vertical = 14.dp)) {
                                if (preview.isEmpty()) {
                                    Text(stringResource(R.string.signature_empty), style = NimbraTextStyle.Reading.style, color = colors.textTertiary)
                                } else {
                                    Text(preview, style = NimbraTextStyle.Reading.style, color = colors.textPrimary)
                                }
                            }
                        }
                    }
                }
                GroupFootnote(stringResource(R.string.signature_footnote))
                if (mode == SignatureEditorMode.Text && isComplete && isRead) {
                    SignaturePictureCard(model, picture) { picture = it }
                }
                if (signature != null) {
                    GroupCard(Modifier.padding(top = 4.dp)) {
                        ListRow(
                            stringResource(R.string.delete_signature),
                            icon = NimbraIcon.Trash,
                            titleColor = colors.accentRose,
                            iconColor = colors.accentRose,
                            divider = false,
                            onClick = { confirmsDelete = true },
                        )
                    }
                }
            }
        }
        if (mode == SignatureEditorMode.Text && isComplete) {
            SignatureFormattingBar(
                editor,
                addLink = { asksForLink = true },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding(),
            )
        }
    }

    if (asksForLink) {
        LinkDialog(
            text = typedLink,
            onText = { typedLink = it },
            hasLink = editor.link != null,
            add = {
                asksForLink = false
                SignatureHTML.link(typedLink)?.let(editor::applyLink)
                typedLink = ""
            },
            remove = {
                asksForLink = false
                editor.applyLink("")
            },
            cancel = {
                asksForLink = false
                typedLink = ""
            },
            title = stringResource(R.string.add_a_link),
            hint = null,
            placeholder = stringResource(R.string.paste_or_type_a_link),
        )
    }
    leaving?.let { leave ->
        DiscardDialog(cancel = { leaving = null }) {
            leaving = null
            original = null
            guard.asks = null
            leave()
        }
    }
    if (confirmsDelete && signature != null) DeleteDialog(signature, { confirmsDelete = false }) {
        confirmsDelete = false
        scope.launch { if (model.deleteSignature(signature)) onBack() }
    }
}

/** The nav bar with Back (or Close, on its own from the composer) and Save, the signature's check. */
@Composable
private fun EditorNavBar(title: String, isStart: Boolean, onBack: () -> Unit, save: () -> Unit, enabled: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val leading = if (isStart) SheetLeading.Close else SheetLeading.Back
        GlassIconButton(leading.icon, stringResource(if (isStart) R.string.close else R.string.back), onBack)
        Text(
            title,
            style = NimbraTextStyle.Headline.style,
            color = NimbraTheme.colors.textPrimary,
            maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Box(Modifier.alpha(if (enabled) 1f else 0.5f)) {
            GlassIconButton(NimbraIcon.Done, stringResource(R.string.save), { if (enabled) save() })
        }
    }
}

/** The editor's card: the list's fill and hairline, 18 dp round. */
@Composable
private fun EditorCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .fillMaxWidth()
            .background(colors.surfaceHover, shape)
            .border(1.dp, colors.borderSubtle, shape),
    ) { content() }
}

/**
 * The text styles for a signature in a glass capsule (iOS: SignatureFormattingBar): bold,
 * italic, underline and a link, each lit while the text at the caret has it.
 */
@Composable
private fun SignatureFormattingBar(editor: ComposeEditorModel, addLink: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(bottom = 8.dp).glass(CircleShape).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (style in SignatureStyle.entries) {
            val on = when (style) {
                SignatureStyle.Bold -> editor.isBold
                SignatureStyle.Italic -> editor.isItalic
                SignatureStyle.Underline -> editor.isUnderlined && editor.link == null
            }
            Tool(style.icon, stringResource(style.label), on) { editor.exec(style.command) }
        }
        Tool(NimbraIcon.Link, stringResource(R.string.link), isOn = false, onClick = addLink)
    }
}

/** Discard your changes?, before a signature that changed is left. */
@Composable
private fun DiscardDialog(cancel: () -> Unit, discard: () -> Unit) {
    val colors = NimbraTheme.colors
    AlertDialog(
        onDismissRequest = cancel,
        confirmButton = {
            TextButton(discard) { Text(stringResource(R.string.discard_changes), style = NimbraTextStyle.BodyMedium.style, color = colors.accentRose) }
        },
        dismissButton = {
            TextButton(cancel) { Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
        },
        title = { Text(stringResource(R.string.discard_changes_title), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
        text = { Text(stringResource(R.string.signature_not_saved), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
        containerColor = colors.surfaceRaised,
    )
}

/** Delete "Work"?: what stays as it is, confirmed first. */
@Composable
private fun DeleteDialog(signature: SignatureInfo, cancel: () -> Unit, delete: () -> Unit) {
    val colors = NimbraTheme.colors
    AlertDialog(
        onDismissRequest = cancel,
        confirmButton = {
            TextButton(delete) { Text(stringResource(R.string.delete), style = NimbraTextStyle.BodyMedium.style, color = colors.accentRose) }
        },
        dismissButton = {
            TextButton(cancel) { Text(stringResource(R.string.cancel), style = NimbraTextStyle.BodyMedium.style, color = colors.accent) }
        },
        title = { Text(stringResource(R.string.delete_signature_title, signature.name), style = NimbraTextStyle.Headline.style, color = colors.textPrimary) },
        text = { Text(stringResource(R.string.delete_signature_message), style = NimbraTextStyle.Subhead.style, color = colors.textSecondary) },
        containerColor = colors.surfaceRaised,
    )
}
