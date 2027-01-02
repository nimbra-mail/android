package com.riangle.nimbra.features.compose

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.riangle.nimbra.R
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.design.Brand
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.NoticeRow
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.ToastView
import com.riangle.nimbra.design.text
import com.riangle.nimbra.features.inbox.CheckedItem
import com.riangle.nimbra.features.templates.RenameTemplateSheet
import com.riangle.nimbra.features.templates.SaveTemplateSheet
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.ComposeDemo
import com.riangle.nimbra.model.Composer
import com.riangle.nimbra.model.SettingsOpening
import com.riangle.nimbra.model.Words
import com.riangle.nimbra.model.attach
import com.riangle.nimbra.model.close
import com.riangle.nimbra.model.composerChanged
import com.riangle.nimbra.model.discard
import com.riangle.nimbra.model.editSignature
import com.riangle.nimbra.model.findKeys
import com.riangle.nimbra.model.forgetDeletedTemplate
import com.riangle.nimbra.model.fromAccounts
import com.riangle.nimbra.model.functions
import com.riangle.nimbra.model.openSettings
import com.riangle.nimbra.model.refreshListedAliases
import com.riangle.nimbra.model.removeFile
import com.riangle.nimbra.model.removeKept
import com.riangle.nimbra.model.resetSignature
import com.riangle.nimbra.model.scheduleSend
import com.riangle.nimbra.model.send
import com.riangle.nimbra.model.sendLaterTimes
import com.riangle.nimbra.model.sendWithout
import com.riangle.nimbra.model.setAttachesKey
import com.riangle.nimbra.model.setFrom
import com.riangle.nimbra.model.setProtection
import com.riangle.nimbra.model.setSignature
import com.riangle.nimbra.model.showTemplates
import com.riangle.nimbra.model.signatureShown
import com.riangle.nimbra.model.signatures
import com.riangle.nimbra.model.suggestions
import com.riangle.nimbra.model.useTemplate
import com.riangle.nimbra.model.vouched
import com.riangle.nimbra.model.watchDraft
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 04 · Compose: From, To (Cc and Bcc on demand), Subject, the files, and the message with its
 * signature, with the formatting bar floating at the bottom. The 13 frames add the address
 * suggestions, the From menu, the files and Send later. (iOS: ComposeView.)
 *
 * Shown over the tabs, as iOS's sheet. Back (predictive) is the sheet's swipe down: it closes,
 * and what was written is saved to Drafts. Only Close asks, for a new message with something
 * in it, whether to keep it as a draft.
 */
@Composable
fun ComposeScreen(model: AppModel, state: AppState, composer: Composer) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val editor = remember(composer.id) { ComposeEditorModel() }
    val requesters = remember { Composer.Field.entries.associateWith { FocusRequester() } }
    val subjectFocus = remember { FocusRequester() }
    /** The message's page was ready once: loaded again (a rotation, its process gone), it does not move the cursor. */
    var hasOpened by rememberSaveable(composer.id) { mutableStateOf(false) }
    var focused by remember { mutableStateOf<Composer.Field?>(null) }
    var suggestions by remember { mutableStateOf(emptyList<Person>()) }
    /** What was typed when `suggestions` were looked up: they trail the typing a little. */
    var suggestionsQuery by remember { mutableStateOf("") }
    var isPickingFrom by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    var isPickingSignature by remember { mutableStateOf(false) }
    var signatures by remember { mutableStateOf(emptyList<SignatureInfo>()) }
    /** New signature was chosen: the account's signatures before it, so one made there signs this message. */
    var knownSignatures by remember { mutableStateOf<Set<String>?>(null) }
    // Back from New signature: one that was made there signs this message.
    LaunchedEffect(state.showsSettings) {
        val known = knownSignatures ?: return@LaunchedEffect
        if (state.showsSettings) return@LaunchedEffect
        knownSignatures = null
        val now = model.signatures(composer.from)
        signatures = now
        now.firstOrNull { it.id !in known }?.let { model.setSignature(it, composer) }
    }
    var isLinking by remember { mutableStateOf(false) }
    var linkText by remember { mutableStateOf("") }
    var isSchedulingLater by remember { mutableStateOf(false) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    // Where the fields are (the suggestions float under the one being typed in, the From menu
    // under From) and where in the editor the signature was tapped (its menu comes up there).
    var fromFrame by remember { mutableStateOf(Rect.Zero) }
    var editorFrame by remember { mutableStateOf(Rect.Zero) }
    // The address rows' scroll area: the suggestions hang from what shows of it.
    var fieldsFrame by remember { mutableStateOf(Rect.Zero) }
    var noticeHeight by remember { mutableFloatStateOf(0f) }
    val fieldsScroll = rememberScrollState()
    val bringers = remember { Composer.Field.entries.associateWith { BringIntoViewRequester() } }
    val cardBringer = remember { BringIntoViewRequester() }
    val subjectBringer = remember { BringIntoViewRequester() }
    var isSubjectFocused by remember { mutableStateOf(false) }
    // The frames are kept in the window and read in the column under the status bar, where
    // the menus and the suggestions are placed, whichever scroll area a field is in.
    var origin by remember { mutableStateOf(Offset.Zero) }
    var spaceHeight by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    fun Modifier.frame(set: (Rect) -> Unit) = onGloballyPositioned { set(Rect(it.positionInWindow(), it.size.toSize())) }
    fun Rect.inSpace() = translate(-origin)
    var signatureSpot by remember { mutableStateOf(Rect.Zero) }
    val fieldFrames = remember { mutableStateMapOf<Composer.Field, Rect>() }

    /** Work that outlives the screen (sending, scheduling, a change of From). */
    fun later(block: suspend () -> Unit) {
        model.work.launch { block() }
    }

    val keyboard = LocalSoftwareKeyboardController.current
    var isSavingTemplate by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<MailTemplate?>(null) }
    val panel = rememberTemplatesPanel(isCovered = isSavingTemplate || renaming != null || isSchedulingLater || isLinking)
    /** What the composer itself has to say, over the bar: the app's toasts are under it. */
    var said by remember { mutableStateOf<ComposeSaid?>(null) }

    /** The keyboard in the panel's place, in the field that has the focus, or in the message. */
    fun writeAgain() = panel.giveWay { if (focused != null || isSubjectFocused) keyboard?.show() else editor.type() }

    fun close() {
        if (composer.hasContent && !composer.isKeptDraft) isClosing = true else model.close(composer)
    }

    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val photo = context.getString(R.string.photo)
        scope.launch { model.attach(Attachments.photos(context.contentResolver, uris, photo), composer) }
    }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch { model.attach(Attachments.files(context.contentResolver, uris), composer) }
    }

    /** Puts the signature in the page, its own pictures in it (they are only shown: it is sent as it is kept). */
    suspend fun showSignature() {
        val signature = composer.signature
        val shown = signature?.let { model.signatureShown(it.html) }
        if (composer.signature == signature) editor.showSignature(shown, edited = signature?.isEdited == true)
    }

    // Sent or deleted from another device while it is open: said under the fields.
    LaunchedEffect(composer.id) { model.watchDraft(composer) }
    LaunchedEffect(composer.id) {
        editor.changed = { html, text ->
            composer.written = html
            composer.text = text
            model.composerChanged(composer)
        }
        editor.signatureText = { composer.signatureText = it }
        editor.signatureEdited = { model.editSignature(it, composer) }
        editor.signatureMenu = { spot ->
            signatureSpot = spot
            scope.launch {
                signatures = model.signatures(composer.from)
                isPickingSignature = true
            }
        }
        editor.focused = { isPickingFrom = false }
        editor.ready = {
            editor.load(composer.written, composer.quoted, focus = false)
            // Opened from Mailboxes › Templates: its text goes in, ready to go on after it.
            val template = composer.template
            if (template != null) {
                composer.template = null
                editor.insertTemplate(template)
                editor.type()
            } else if (!hasOpened && focused == null && !isSubjectFocused && composer.startsInMessage) {
                editor.type()
            }
            hasOpened = true
            scope.launch { showSignature() }
        }
        if (composer.template == null && composer.to.isEmpty() && composer.kind != Composer.Kind.Draft) requesters.getValue(Composer.Field.To).requestFocus()
        when (ComposeDemo.launch) {
            ComposeDemo.From, ComposeDemo.FromAlias -> isPickingFrom = true
            ComposeDemo.Suggestions -> requesters.getValue(Composer.Field.To).requestFocus()
            ComposeDemo.SendLater -> isSchedulingLater = true
            else -> Unit
        }
    }
    LaunchedEffect(composer.signature) { showSignature() }
    // What is typed in the field with the focus, for the suggestions; while typing goes on, a pause first.
    val query = focused?.let { composer.typing(it) }.orEmpty()
    LaunchedEffect(query, focused) {
        if (query.isBlank()) {
            suggestions = emptyList()
            suggestionsQuery = ""
            return@LaunchedEffect
        }
        delay(120)
        suggestions = model.suggestions(query, composer)
        suggestionsQuery = query.trim()
    }

    fun pick(person: Person, field: Composer.Field) {
        composer.add(person.address, field)
        suggestions = emptyList()
        suggestionsQuery = ""
        model.composerChanged(composer)
    }

    fun leave(field: Composer.Field) {
        when (field) {
            Composer.Field.To -> if (composer.showsCcBcc) requesters.getValue(Composer.Field.Cc) else subjectFocus
            Composer.Field.Cc -> requesters.getValue(Composer.Field.Bcc)
            Composer.Field.Bcc -> subjectFocus
        }.requestFocus()
    }

    /**
     * The keyboard's Next, or Enter on a hardware one: a finished address becomes a chip, and a
     * name being typed the highlighted suggestion, with the cursor still there for the next
     * person. With neither, on to the next field.
     */
    fun finish(field: Composer.Field) {
        composer.chipify(field, all = true)
        val typed = composer.typing(field).trim()
        if (typed.isEmpty()) return leave(field)
        if (suggestionsQuery == typed) {
            suggestions.firstOrNull()?.let { pick(it, field) } ?: leave(field)
            return
        }
        // The list is still that of what was typed before: never pick someone from it, nor
        // someone not shown yet. The one for what is typed now comes up, for Next to pick from.
        scope.launch {
            val found = model.suggestions(typed, composer)
            if (focused != field || composer.typing(field).trim() != typed) return@launch
            suggestions = found
            suggestionsQuery = typed
            if (found.isEmpty()) leave(field)
        }
    }

    LaunchedEffect(isPickingFrom) { if (isPickingFrom) model.refreshListedAliases() }

    PredictiveBackHandler(enabled = !isClosing) { progress ->
        try {
            progress.collect { backProgress = it.progress }
            // As iOS's swipe down: closed, and what was written is saved to Drafts.
            model.close(composer)
        } catch (cancelled: CancellationException) {
            backProgress = 0f
            throw cancelled
        }
    }
    // The From menu closes first.
    BackHandler(enabled = isPickingFrom) { isPickingFrom = false }
    LaunchedEffect(said) {
        if (said == null) return@LaunchedEffect
        delay(4_000)
        said = null
    }

    Box(
        Modifier
            .fillMaxSize()
            // The keyboard's keys, before the field being typed in: Esc closes, as Close does
            // (asking first about what was written), and Ctrl+Enter sends, as Send does.
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Escape && !isClosing -> {
                        when {
                            panel.isTall -> panel.shorten()
                            panel.isShown -> writeAgain()
                            else -> close()
                        }
                        true
                    }
                    (event.key == Key.Enter || event.key == Key.NumPadEnter) && (event.isCtrlPressed || event.isMetaPressed) -> {
                        if (!composer.isSending) {
                            focusManager.clearFocus()
                            later { model.send(composer) }
                        }
                        true
                    }
                    else -> false
                }
            }
            .graphicsLayer {
                val scale = 1f - 0.1f * backProgress
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape(28.dp * backProgress)
                clip = backProgress > 0f
            }
            .background(colors.surfaceRaised),
    ) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(panel.insets())) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().onGloballyPositioned {
                    origin = it.positionInWindow()
                    spaceHeight = it.size.height.toFloat()
                },
            ) {
                Header(composer, onClose = ::close) {
                    focusManager.clearFocus()
                    later { model.send(composer) }
                }
                // The address rows over the message. They scroll on their own once they would
                // leave the message too little room (ComposeWritingLayout), as with the keyboard up
                // on a short screen, so what is being written stays in sight.
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val noticeRoom = if (composer.notice == null) 0f else with(density) { noticeHeight.toDp().value }
                    val fieldsRoom = ComposeWritingLayout(availableHeight = maxHeight.value - noticeRoom).fieldsHeight.dp
                    // The field being typed in stays in sight as the room changes.
                    LaunchedEffect(focused, isSubjectFocused, fieldsRoom) {
                        val field = focused
                        when {
                            field != null -> bringers.getValue(field).bringIntoView()
                            isSubjectFocused -> subjectBringer.bringIntoView()
                        }
                    }
                    Column(Modifier.fillMaxSize()) {
                        Column(
                            Modifier
                                .heightIn(max = fieldsRoom)
                                .frame { fieldsFrame = it }
                                .verticalScroll(fieldsScroll),
                        ) {
                            FromField(
                                account = state.account(composer.from),
                                alias = composer.alias,
                                isPicking = isPickingFrom,
                                pick = {
                                    focusManager.clearFocus()
                                    isPickingFrom = !isPickingFrom
                                },
                                modifier = Modifier.frame { fromFrame = it },
                                seal = if (composer.showsProtection) {
                                    {
                                        ProtectionSeal(
                                            composer,
                                            set = { sign, encrypt -> model.setProtection(sign, encrypt, composer) },
                                            attach = { model.setAttachesKey(it, composer) },
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                            for (field in Composer.Field.entries) {
                                if (field != Composer.Field.To && !composer.showsCcBcc) continue
                                Box(Modifier.bringIntoViewRequester(bringers.getValue(field)).frame { fieldFrames[field] = it }) {
                                    RecipientField(
                                        composer = composer,
                                        field = field,
                                        focus = requesters.getValue(field),
                                        onFocused = { isFocused ->
                                            if (isFocused) focused = field else if (focused == field) focused = null
                                        },
                                        changed = { model.composerChanged(composer) },
                                        submit = { finish(field) },
                                        showCcBcc = if (field == Composer.Field.To && !composer.showsCcBcc) {
                                            {
                                                composer.showsCcBcc = true
                                                scope.launch {
                                                    // Once Cc is laid out.
                                                    delay(16)
                                                    requesters.getValue(Composer.Field.Cc).requestFocus()
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                    // An arrow on the line between Cc and Bcc hides the two again, as on the
                                    // Mac; only while both are empty, so no recipient is ever hidden.
                                    if (field == Composer.Field.Bcc && composer.ccAndBccAreEmpty) {
                                        HideCcBcc(Modifier.align(Alignment.TopEnd)) {
                                            composer.showsCcBcc = false
                                            requesters.getValue(Composer.Field.To).requestFocus()
                                        }
                                    }
                                }
                            }
                            composer.block?.let { block ->
                                // Brought into sight: Send was tapped, and did not send.
                                LaunchedEffect(block) { cardBringer.bringIntoView() }
                                ProtectionCard(
                                    block,
                                    look = { model.findKeys(composer, onServer = it) },
                                    sendWithout = { model.sendWithout(composer) },
                                    modifier = Modifier.bringIntoViewRequester(cardBringer).padding(horizontal = 16.dp, vertical = 10.dp),
                                )
                            }
                            SubjectField(
                                composer, subjectFocus, onChange = { model.composerChanged(composer) },
                                modifier = Modifier
                                    .bringIntoViewRequester(subjectBringer)
                                    .onFocusChanged { isSubjectFocused = it.hasFocus },
                            ) {
                                focusManager.clearFocus()
                                editor.focus()
                            }
                            if (composer.files.isNotEmpty() || composer.kept.isNotEmpty()) {
                                AttachmentStrip(
                                    composer = composer,
                                    removeFile = { model.removeFile(it, composer) },
                                    removeKept = { model.removeKept(it, composer) },
                                )
                            }
                        }
                        composer.notice?.let { notice ->
                            Box(Modifier.onSizeChanged { noticeHeight = it.height.toFloat() }) {
                                // The one notice with good news: the keys were found.
                                val found = notice == Words.Resource(R.string.keys_found)
                                NoticeRow(if (found) NimbraIcon.ShieldCheck else NimbraIcon.Alert, if (found) colors.accentMint else colors.accentRose, notice.text(), textColor = colors.textSecondary, modifier = Modifier.padding(horizontal = 4.dp))
                                RowDivider(Modifier.align(Alignment.TopStart))
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth().frame { editorFrame = it }) {
                            ComposeEditor(editor, Modifier.fillMaxSize())
                            RowDivider(Modifier.align(Alignment.TopStart))
                        }
                    }
                }
            }

            // Over the fields under it, so nothing below moves while they come and go. With the
            // fields scrolled, it hangs from the bottom of what shows of them, and scrolls itself
            // if it is taller than the room left.
            val suggestingIn = focused
            val frame = suggestingIn?.let { fieldFrames[it] }?.inSpace()
            val fields = fieldsFrame.inSpace()
            if (suggestingIn != null && frame != null && suggestions.isNotEmpty() && frame.overlaps(fields)) {
                val top = minOf(frame.bottom, fields.bottom)
                val room = maxOf(0f, spaceHeight - top)
                Box(
                    Modifier
                        .statusBarsPadding()
                        .offset { IntOffset(0, top.toInt()) }
                        .heightIn(max = with(density) { room.toDp() })
                        .background(colors.surfaceRaised),
                ) {
                    Box(Modifier.verticalScroll(rememberScrollState())) {
                        SuggestionList(suggestions, composer.typing(suggestingIn), vouched = state::vouched, pick = { pick(it, suggestingIn) })
                    }
                    RowDivider(Modifier.align(Alignment.BottomStart))
                }
            }

            // An empty spot over the tapped signature, for its menu to come up from.
            SignatureAnchor(
                spot = signatureSpot,
                editorTop = editorFrame.inSpace().top,
                expanded = isPickingSignature,
                signatures = signatures,
                selected = composer.signature?.id,
                isEdited = composer.signature?.isEdited == true,
                reset = {
                    isPickingSignature = false
                    model.resetSignature(composer)
                },
                onDismiss = { isPickingSignature = false },
                pick = { signature ->
                    isPickingSignature = false
                    model.setSignature(signature, composer)
                },
                create = {
                    isPickingSignature = false
                    knownSignatures = signatures.map { it.id }.toSet()
                    model.openSettings(SettingsOpening.NewSignature(composer.from))
                },
            )

            AnimatedVisibility(isPickingFrom, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(remember { MutableInteractionSource() }, indication = null) { isPickingFrom = false },
                )
            }
            AnimatedVisibility(
                isPickingFrom,
                enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.96f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)),
                exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.96f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)),
                modifier = Modifier
                    .statusBarsPadding()
                    .offset { IntOffset(0, fromFrame.inSpace().bottom.toInt() + with(density) { 2.dp.roundToPx() }) }
                    .padding(start = maxOf(with(density) { fromFrame.inSpace().left.toDp() } + 89.dp, 16.dp), end = 12.dp),
            ) {
                FromMenu(
                    // The Space shown's accounts, and the From's own when it is another Space's.
                    accounts = state.fromAccounts(composer.from),
                    selected = composer.from,
                    selectedAlias = composer.alias,
                    pick = { account, alias ->
                        isPickingFrom = false
                        later { model.setFrom(account, alias, composer) }
                    },
                    editAddresses = {
                        isPickingFrom = false
                        model.openSettings(SettingsOpening.Addresses(composer.from))
                    },
                    modifier = Modifier.widthIn(max = 320.dp),
                )
            }

            FormattingBar(
                editor = editor,
                hasAttachments = composer.files.isNotEmpty() || composer.kept.isNotEmpty(),
                isSchedulingLater = isSchedulingLater,
                showsTemplates = panel.isShown,
                attachPhotos = { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                attachFiles = { documents.launch(arrayOf("*/*")) },
                templates = {
                    said = null
                    if (panel.isShown) {
                        writeAgain()
                    } else {
                        isPickingFrom = false
                        model.showTemplates()
                        panel.show()
                    }
                },
                link = {
                    linkText = editor.link?.replace("mailto:", "").orEmpty()
                    isLinking = true
                },
                sendLater = {
                    focusManager.clearFocus()
                    editor.blur()
                    isSchedulingLater = true
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            ComposeToast(said, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp))
        }
        TemplatesPanel(
            panel = panel,
            model = model,
            templates = state.templates,
            canSave = composer.isWritten,
            onPick = { template ->
                said = null
                model.useTemplate(template, composer)
                editor.insertTemplate(template.html)
                panel.giveWay { editor.type() }
            },
            onSave = {
                model.forgetDeletedTemplate()
                said = null
                if (composer.isWritten) {
                    isSavingTemplate = true
                } else {
                    // The search covers the composer: closed, so what is said shows.
                    panel.shorten()
                    said = ComposeSaid.NothingWritten
                }
            },
            onRename = { renaming = it },
        )
    }

    if (isSavingTemplate) {
        SaveTemplateSheet(model, composer, onSaved = { said = ComposeSaid.TemplateSaved(it) }) {
            isSavingTemplate = false
            writeAgain()
        }
    }
    renaming?.let { template -> RenameTemplateSheet(model, template) { renaming = null } }
    if (isClosing) {
        SaveDraftDialog(
            save = {
                isClosing = false
                composer.isKeptDraft = true
                model.close(composer)
            },
            delete = {
                isClosing = false
                model.discard(composer)
            },
            keepWriting = { isClosing = false },
        )
    }
    if (isLinking) {
        LinkDialog(
            text = linkText,
            onText = { linkText = it },
            hasLink = editor.link != null,
            add = {
                isLinking = false
                editor.applyLink(linkText)
            },
            remove = {
                isLinking = false
                editor.applyLink("")
            },
            cancel = {
                isLinking = false
                editor.focus()
            },
        )
    }
    if (isSchedulingLater) {
        SendLaterSheet(
            subject = composer.subject,
            functions = model.functions,
            times = remember { model.sendLaterTimes },
            onDismiss = { isSchedulingLater = false },
            schedule = { at -> later { model.scheduleSend(composer, at) } },
        )
    }
}

/** What the composer says over its bar. */
private sealed interface ComposeSaid {
    data class TemplateSaved(val name: String) : ComposeSaid
    data object NothingWritten : ComposeSaid
}

@Composable
private fun ComposeToast(said: ComposeSaid?, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = said,
        modifier = modifier,
        transitionSpec = { (slideInVertically { it / 2 } + fadeIn(tween(250))) togetherWith fadeOut(tween(200)) },
        label = "said",
    ) { shown ->
        when (shown) {
            null -> Unit
            is ComposeSaid.TemplateSaved -> ToastView(NimbraIcon.Check, stringResource(R.string.template_saved, shown.name))
            ComposeSaid.NothingWritten -> ToastView(NimbraIcon.Info, stringResource(R.string.template_empty))
        }
    }
}

/** Close, the title, and Send (a spinner while it is being sent). */
@Composable
private fun Header(composer: Composer, onClose: () -> Unit, onSend: () -> Unit) {
    val colors = NimbraTheme.colors
    val sendLabel = stringResource(R.string.send)
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassIconButton(NimbraIcon.X, stringResource(R.string.close), onClose)
        Text(
            stringResource(composer.kind.title),
            style = NimbraTextStyle.Headline.style,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Brand.button, CircleShape)
                .clickable(enabled = !composer.isSending, onClick = onSend)
                .semantics {
                    contentDescription = sendLabel
                    role = Role.Button
                },
            contentAlignment = Alignment.Center,
        ) {
            if (composer.isSending) {
                CircularProgressIndicator(Modifier.size(20.dp), color = colors.onAccent, strokeWidth = 2.dp)
            } else {
                // The plane's weight sits up and right of its box: centred by eye.
                Icon(NimbraIcon.Send, Modifier.offset(x = (-1.5).dp, y = 1.5.dp), tint = colors.onAccent)
            }
        }
    }
}

/** The title: how it started. */
private val Composer.Kind.title: Int
    get() = when (this) {
        Composer.Kind.Reply, Composer.Kind.ReplyAll -> R.string.compose_title_reply
        Composer.Kind.Forward -> R.string.compose_title_forward
        Composer.Kind.Draft -> R.string.compose_title_draft
        Composer.Kind.New -> R.string.compose_new_message
    }

/** Subject, in Subhead Medium; Next goes on to the message. */
@Composable
private fun SubjectField(composer: Composer, focus: FocusRequester, onChange: () -> Unit, modifier: Modifier = Modifier, next: () -> Unit) {
    val colors = NimbraTheme.colors
    val label = stringResource(R.string.compose_subject)
    Box(modifier) {
    ComposeField(label, tap = { focus.requestFocus() }) {
        BasicTextField(
            value = composer.subject,
            onValueChange = {
                composer.subject = it
                onChange()
            },
            textStyle = NimbraTextStyle.SubheadMedium.style.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { next() }),
            modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = label },
        )
    }
    }
}

/** The arrow on the line between Cc and Bcc that hides them again. */
@Composable
private fun HideCcBcc(modifier: Modifier = Modifier, hide: () -> Unit) {
    val colors = NimbraTheme.colors
    val label = stringResource(R.string.hide_cc_and_bcc)
    Box(
        // Centered on the line, in line with the fields' trailing edge.
        modifier
            .offset(x = (-8).dp, y = (-22).dp)
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = hide)
            .semantics {
                contentDescription = label
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            // Solid, so the line under it does not show through.
            Modifier.size(24.dp).background(colors.surfaceRaised, CircleShape).border(1.dp, colors.borderSubtle, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(NimbraIcon.Up, size = 12.dp, tint = colors.textTertiary)
        }
    }
}

/**
 * The account's signatures to sign this message with, Reset to saved signature once it was
 * edited for this message ([isEdited]), No signature, and New signature, in a menu under the
 * signature's handle. The one in use has a check. (iOS: SignatureMenu.)
 */
@Composable
private fun SignatureAnchor(
    spot: Rect,
    editorTop: Float,
    expanded: Boolean,
    signatures: List<SignatureInfo>,
    selected: String?,
    isEdited: Boolean,
    reset: () -> Unit,
    onDismiss: () -> Unit,
    pick: (SignatureInfo?) -> Unit,
    create: () -> Unit,
) {
    val density = LocalDensity.current
    val top: Dp = with(density) { editorTop.toDp() } + spot.top.dp
    Box(
        Modifier
            .statusBarsPadding()
            .offset(x = spot.left.dp, y = top)
            .size(width = maxOf(spot.width, 1f).dp, height = maxOf(spot.height, 1f).dp),
    ) {
        DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
            val unnamed = stringResource(R.string.signature)
            for (signature in signatures) {
                CheckedItem(signature.name.ifEmpty { unnamed }, checked = signature.id == selected) { pick(signature) }
            }
            if (isEdited) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reset_to_saved_signature), style = NimbraTextStyle.Body.style, color = NimbraTheme.colors.textPrimary) },
                    leadingIcon = { Icon(NimbraIcon.Reload, size = 18.dp, tint = NimbraTheme.colors.textPrimary) },
                    onClick = reset,
                )
            }
            CheckedItem(stringResource(R.string.no_signature), checked = selected == null) { pick(null) }
            HorizontalDivider(color = NimbraTheme.colors.borderSubtle)
            DropdownMenuItem(
                text = { Text(stringResource(R.string.new_signature), style = NimbraTextStyle.Body.style, color = NimbraTheme.colors.accent) },
                leadingIcon = { Icon(NimbraIcon.Plus, size = 18.dp, tint = NimbraTheme.colors.accent) },
                onClick = create,
            )
        }
    }
}

/** Closing a new message with something in it: keep it as a draft, delete it, or go on writing. */
@Composable
private fun SaveDraftDialog(save: () -> Unit, delete: () -> Unit, keepWriting: () -> Unit) {
    val colors = NimbraTheme.colors
    AlertDialog(
        onDismissRequest = keepWriting,
        containerColor = colors.surfaceRaised,
        titleContentColor = colors.textPrimary,
        title = { Text(stringResource(R.string.save_this_draft), style = NimbraTextStyle.Headline.style) },
        // As iOS's action sheet: Save draft, Delete draft, then Keep writing, one under another.
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = save) {
                    Text(stringResource(R.string.save_draft), style = NimbraTextStyle.BodyMedium.style, color = colors.accent)
                }
                TextButton(onClick = delete) {
                    Text(stringResource(R.string.delete_draft), style = NimbraTextStyle.Body.style, color = colors.accentRose)
                }
                TextButton(onClick = keepWriting) {
                    Text(stringResource(R.string.keep_writing), style = NimbraTextStyle.Body.style, color = colors.accent)
                }
            }
        },
    )
}

/**
 * Link: paste or type one; an address becomes a mail link. Remove link while the caret is in
 * one. Settings' signature editor asks with its own [title] and no [hint].
 */
@Composable
internal fun LinkDialog(
    text: String,
    onText: (String) -> Unit,
    hasLink: Boolean,
    add: () -> Unit,
    remove: () -> Unit,
    cancel: () -> Unit,
    title: String = stringResource(R.string.link),
    hint: String? = stringResource(R.string.link_hint),
    placeholder: String = "https://",
) {
    val colors = NimbraTheme.colors
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = cancel,
        containerColor = colors.surfaceRaised,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(title, style = NimbraTextStyle.Headline.style) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                hint?.let { Text(it, style = NimbraTextStyle.Subhead.style) }
                TextField(
                    value = text,
                    onValueChange = onText,
                    placeholder = { Text(placeholder, style = NimbraTextStyle.Body.style, color = colors.textFaint) },
                    singleLine = true,
                    textStyle = NimbraTextStyle.Body.style.copy(color = colors.textPrimary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceHover,
                        unfocusedContainerColor = colors.surfaceHover,
                        cursorColor = colors.accent,
                        focusedIndicatorColor = colors.accent,
                        unfocusedIndicatorColor = colors.borderStrong,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
        },
        confirmButton = {
            Row {
                if (hasLink) {
                    TextButton(onClick = remove) {
                        Text(stringResource(R.string.remove_link), style = NimbraTextStyle.Body.style, color = colors.accentRose)
                    }
                }
                TextButton(onClick = add) {
                    Text(stringResource(R.string.add), style = NimbraTextStyle.BodyMedium.style, color = colors.accent)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = cancel) {
                Text(stringResource(R.string.cancel), style = NimbraTextStyle.Body.style, color = colors.accent)
            }
        },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
