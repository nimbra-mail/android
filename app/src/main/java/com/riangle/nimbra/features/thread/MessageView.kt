package com.riangle.nimbra.features.thread

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.BlockKind
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.design.AttachmentPill
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.LoadingLines
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PillButton
import com.riangle.nimbra.design.SenderAvatar
import com.riangle.nimbra.features.thread.web.MailDocument
import com.riangle.nimbra.features.thread.web.MailWebView
import com.riangle.nimbra.model.ImagesSource
import com.riangle.nimbra.model.MailDate
import com.riangle.nimbra.model.RelatedMail
import com.riangle.nimbra.model.firstName
import com.riangle.nimbra.model.hasNoContent
import com.riangle.nimbra.model.preview
import com.riangle.nimbra.model.recipients
import kotlinx.coroutines.delay

/** How a message reads where it is shown: from Preferences and the session, per message. */
data class MessageReading(
    /** Its HTML in the mail view (else the reader). */
    val showsOriginal: Boolean,
    val loadsImages: Boolean,
    /** What "Always from" can add for it. */
    val imageChoices: List<ImagesSource>,
    val textScale: Float,
    /** Light mail gets a dark page in the dark theme ("Darken emails"). */
    val darkEmails: Boolean,
    /** The reader shows its conversation's images (`readerImagesShown`). */
    val readerShowsImages: Boolean = true,
    /** The reader loads its remote images (`readerLoadsImages`). */
    val readerLoadsImages: Boolean = false,
    /** Settings' Show images in reader mode, which the conversation may show otherwise. */
    val readerImagesSetting: Boolean = true,
    /** The files come before the text (Settings › Show attachments). */
    val attachmentsAbove: Boolean = false,
)

/** What a message's parts do: fetch an image, follow a link, load images, open or share a file. */
class MessageActions(
    val fetch: suspend (String) -> ByteArray?,
    val open: (String) -> Unit,
    val loadImages: (MailMessage) -> Unit,
    val alwaysLoad: (ImagesSource, MailMessage) -> Unit,
    val openFile: (AttachmentInfo) -> Unit,
    val shareFile: (AttachmentInfo) -> Unit,
    /** A calendar invitation's Add to Calendar. */
    val addToCalendar: (AttachmentInfo) -> Unit,
    val isOwn: (String) -> Boolean,
    /** Find related about a person on the message ([RelatedMail.From] or [RelatedMail.With]), in the thread's account. */
    val findRelated: (RelatedMail, String) -> Unit,
    /** Picks the colour behind the sender's initials; null while a picture shows for them instead. */
    val avatarColor: (MailMessage) -> (() -> Unit)? = { null },
    /** Copies the message's Nimbra link; null when it has none. */
    val copyLink: (MailMessage) -> (() -> Unit)? = { null },
    /** Show images, or Hide images, for the conversation in the reader. */
    val flipReaderImages: () -> Unit = {},
    /** What a message's seal means. */
    val showSecurity: (MailMessage) -> Unit = {},
    /** The key a message was signed with, in Settings, to compare. */
    val compareKey: (String) -> Unit = {},
    /** The account's Security in Settings, for a message that is locked. */
    val openAccountSecurity: () -> Unit = {},
    /** Whether an attachment is an OpenPGP key, and whether to offer Add key for it. */
    val isKey: (AttachmentInfo) -> Boolean = { false },
    val offersKey: (AttachmentInfo) -> Boolean = { false },
    val addKey: (AttachmentInfo) -> Unit = {},
)

/**
 * A message in full: who it is from and to (tapping "to …" shows the details card), its body
 * (the original HTML in the mail view, else the reader, at the mail text size), a notice while
 * its remote images are hidden, and its files. In a conversation, tapping the header folds it
 * to one line (its arrow says so) and the line opens it again: the same view either way, so the
 * sender stays put and the body unrolls under it. A message alone does not fold. (iOS:
 * MessageView.)
 *
 * The body is laid out before it is shown ([preloads], or once opened it stays) and unrolls
 * only once it has its height: the mail view's HTML loads in its own time, and the page would
 * otherwise open empty and jump when it came. Meanwhile a few lines stand in for it.
 */
@Composable
fun MessageView(
    message: MailMessage,
    sender: String,
    reading: MessageReading,
    actions: MessageActions,
    downloading: Set<String>,
    isOpen: Boolean,
    toggle: (() -> Unit)?,
    preloads: Boolean,
) {
    var showsDetails by remember { mutableStateOf(false) }
    var wasOpen by remember { mutableStateOf(isOpen) }
    var htmlIsReady by remember { mutableStateOf(false) }
    val showsHtml = reading.showsOriginal && message.html != null && message.security?.encryption != EncryptionState.LOCKED
    val bodyIsReady = !showsHtml || htmlIsReady
    LaunchedEffect(isOpen) { if (isOpen) wasOpen = true }
    // A mail view that never says it drew still shows, after a while.
    LaunchedEffect(isOpen, showsHtml) {
        if (!isOpen || !showsHtml || htmlIsReady) return@LaunchedEffect
        delay(4_000)
        htmlIsReady = true
    }
    val shown = isOpen && bodyIsReady
    val unrolled by animateFloatAsState(if (shown) 1f else 0f, tween(350), label = "unroll")

    Column(Modifier.padding(vertical = if (isOpen) 0.dp else 12.dp)) {
        Header(message, sender, isOpen, toggle, showsDetails) { showsDetails = !showsDetails }
        AnimatedVisibility(isOpen && !bodyIsReady, enter = fadeIn(), exit = fadeOut()) {
            LoadingLines(stringResource(R.string.loading_message), Modifier.padding(top = 14.dp))
        }
        if (isOpen || wasOpen || preloads) {
            Column(
                Modifier
                    // Its own height always, cut short until it shows (the mail view's page
                    // still reaching the screen's edges).
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                        layout(placeable.width, (placeable.height * unrolled).toInt()) { placeable.place(0, 0) }
                    }
                    .clip(HorizontalBleed(BLEED))
                    .alpha(unrolled)
                    .then(if (shown) Modifier else Modifier.clearAndSetSemantics {}),
            ) {
                AnimatedVisibility(showsDetails, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column(Modifier.padding(top = 14.dp)) { MessageDetails(message, actions.isOwn, actions.findRelated, actions.avatarColor, actions.copyLink) }
                }
                Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    message.security?.let { security ->
                        MessageSeals(security, open = { actions.showSecurity(message) })
                        val signer = security.signature?.signer
                        if (security.signerKeyChanged && signer != null) {
                            ChangedKeyNotice(signer.addresses.firstOrNull() ?: message.from.address) { actions.compareKey(signer.fingerprint) }
                        }
                    }
                    BodyParts(message, reading, actions, downloading) { htmlIsReady = true }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.BodyParts(message: MailMessage, reading: MessageReading, actions: MessageActions, downloading: Set<String>, ready: () -> Unit) {
    val colors = NimbraTheme.colors
    val html = message.html
    val readerHasImages = message.blocks.any { it.kind is BlockKind.Image }
    val original = reading.showsOriginal && html != null
    // Remote images are in the message and not loading: the notice offers them. In the
    // reader, only while it shows images at all.
    val hidesImages = if (original) {
        !reading.loadsImages && MailDocument.hasRemoteImages(html)
    } else {
        readerHasImages && reading.readerShowsImages && !reading.readerLoadsImages
    }
    // The reader shows this conversation's images otherwise than Settings says (Show images in
    // reader mode): left out, or shown on request. Its strip offers the other way, as on the
    // Mac; never with the privacy notice, which comes first.
    val readerImagesDiffer = !original && readerHasImages &&
        (!reading.readerShowsImages || (reading.readerShowsImages != reading.readerImagesSetting && !hidesImages))
    if (readerImagesDiffer) {
        ReaderImagesStrip(shown = reading.readerShowsImages, flip = actions.flipReaderImages)
    } else if (hidesImages) {
        RemoteImagesNotice(
            choices = reading.imageChoices,
            load = { actions.loadImages(message) },
            always = { actions.alwaysLoad(it, message) },
        )
    }
    if (reading.attachmentsAbove) MessageFiles(message.attachments, actions, downloading, above = true)
    val locked = message.security?.takeIf { it.encryption == EncryptionState.LOCKED }
    when {
        // Nothing of it can be read: why, never an empty message.
        locked != null -> LockedNotice(locked.scheme, actions.openAccountSecurity)
        reading.showsOriginal && html != null -> MailWebView(
            html = html,
            images = reading.loadsImages,
            dark = colors.isDark,
            darken = colors.isDark && reading.darkEmails,
            textScale = reading.textScale,
            fetch = actions.fetch,
            open = actions.open,
            ready = ready,
            // Edge to edge: the mail's own background fills the width, and its page keeps the
            // margin (MailDocument.DEFAULTS).
            modifier = Modifier.fillMaxWidth().bleed(BLEED_MAIL),
        )
        message.hasNoContent -> Text(
            stringResource(R.string.no_content),
            style = NimbraTextStyle.Reading.style.scaled(reading.textScale),
            color = colors.textSecondary,
        )
        message.blocks.isNotEmpty() -> ReaderBlocks(
            message.blocks, reading.readerLoadsImages, reading.textScale, actions.fetch, actions.open, showsImages = reading.readerShowsImages,
        )
        else -> SelectionContainer {
            Text(message.text, style = NimbraTextStyle.Reading.style.scaled(reading.textScale), color = colors.textSecondary)
        }
    }
    if (!reading.attachmentsAbove) MessageFiles(message.attachments, actions, downloading)
}

/** How many files show above a message's text before the rest fold behind "+3 more". */
internal const val FILES_ABOVE = 2

/** The files a message shows above its text ([above]) or below it, and how many are folded away. */
internal fun shownFiles(count: Int, above: Boolean, all: Boolean): Int =
    if (!above || all || count <= FILES_ABOVE) count else FILES_ABOVE

/**
 * A message's files. [above] its text, only the first few until the rest are asked for, so the
 * text is not pushed off the screen.
 */
@Composable
private fun ColumnScope.MessageFiles(files: List<AttachmentInfo>, actions: MessageActions, downloading: Set<String>, above: Boolean = false) {
    var all by rememberSaveable { mutableStateOf(false) }
    val shown = shownFiles(files.size, above, all)
    for (file in files.take(shown)) {
        AttachmentChip(
            attachment = file,
            downloading = file.attachmentId in downloading,
            open = { actions.openFile(file) },
            share = { actions.shareFile(file) },
            addToCalendar = { actions.addToCalendar(file) },
            isKey = actions.isKey(file),
        )
        if (actions.offersKey(file)) AttachedKeyNotice(enabled = file.attachmentId !in downloading) { actions.addKey(file) }
    }
    val rest = files.size - shown
    if (rest > 0) {
        val label = pluralStringResource(R.plurals.more_files_label, rest, rest)
        PillButton(
            stringResource(R.string.more_files, rest.toString()), accent = false,
            modifier = Modifier.semantics { contentDescription = label },
        ) { all = true }
    }
}

/**
 * The sender and, open, who it went to under them; folded, the start of its text beside them.
 * Its time and the fold arrow at the end.
 */
@Composable
private fun Header(
    message: MailMessage,
    sender: String,
    isOpen: Boolean,
    toggle: (() -> Unit)?,
    showsDetails: Boolean,
    switchDetails: () -> Unit,
) {
    val colors = NimbraTheme.colors
    val lineScale by animateFloatAsState(if (isOpen) 1f else LINE_SCALE, tween(350), label = "line")
    val timeScale by animateFloatAsState(if (isOpen) 1f else LINE_TIME_SCALE, tween(350), label = "time")
    val foldWord = stringResource(if (isOpen) R.string.fold else R.string.open)
    val wholeWord = stringResource(R.string.shows_whole_message)
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (toggle != null) {
                    Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = toggle)
                } else {
                    Modifier
                },
            )
            .semantics(mergeDescendants = !isOpen) {
                if (toggle != null) {
                    if (!isOpen) stateDescription = wholeWord
                    customActions = listOf(CustomAccessibilityAction(foldWord) { toggle(); true })
                }
            },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SenderAvatar(
            name = message.from.name, address = message.from.address,
            authenticity = message.authenticity, ownCopy = message.ownCopy, size = 36.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                // One font, scaled to the line's size when folded: a change of font would
                // cross-fade two names, a scale moves the one.
                Text(
                    sender,
                    style = NimbraTextStyle.Sender.style,
                    color = if (isOpen) colors.textPrimary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // A long name leaves the Draft chip its room.
                    modifier = Modifier.then(if (message.draft) Modifier.weight(1f, fill = false) else Modifier).graphicsLayer {
                        scaleX = lineScale
                        scaleY = lineScale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
                )
                if (message.draft) DraftChip()
                if (!isOpen) {
                    Text(
                        message.preview,
                        style = NimbraTextStyle.Subhead.style,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            if (isOpen) Recipients(message, showsDetails, switchDetails)
        }
        Row(
            Modifier.graphicsLayer {
                scaleX = timeScale
                scaleY = timeScale
                transformOrigin = TransformOrigin(1f, 0.5f)
            },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A message with files carries the list's paperclip beside its time, folded or
            // open, in the same place so nothing moves as it opens.
            if (message.attachments.isNotEmpty()) AttachmentPill(stringResource(R.string.has_attachments))
            Text(
                MailDate.sent(message.timestampMs),
                style = NimbraTextStyle.Footnote.style,
                color = if (isOpen) colors.textTertiary else colors.textFaint,
                maxLines = 1,
            )
            if (toggle != null) FoldMark(isOpen)
        }
    }
}

/** Beside the name on a message that was written but never sent, as the Mac marks it. */
@Composable
private fun DraftChip() {
    val colors = NimbraTheme.colors
    Text(
        stringResource(R.string.draft),
        style = NimbraTextStyle.Caption.style,
        color = colors.accent,
        maxLines = 1,
        modifier = Modifier.background(colors.surfaceSelected, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** "to …": shows or hides the details card, with its own arrow (apart from folding). */
@Composable
private fun Recipients(message: MailMessage, showsDetails: Boolean, switchDetails: () -> Unit) {
    val colors = NimbraTheme.colors
    val turn by animateFloatAsState(if (showsDetails) 180f else 0f, tween(350), label = "details")
    val names = message.recipients.map { it.firstName }
    val shown = names.take(2).joinToString(", ")
    val text = if (names.size > 2) {
        pluralStringResource(R.plurals.to_recipients_and_more, names.size - 2, shown, names.size - 2)
    } else {
        stringResource(R.string.to_recipients, shown)
    }
    val hint = stringResource(if (showsDetails) R.string.hides_details else R.string.shows_details)
    Row(
        Modifier
            .clickable(role = Role.Button, onClick = switchDetails)
            .semantics(mergeDescendants = true) { onClick(label = hint) { switchDetails(); true } },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(NimbraIcon.Down, size = 11.dp, tint = colors.textTertiary, modifier = Modifier.rotate(turn))
    }
}

/** The fold arrow after a message's time: down while folded, turned up while open. */
@Composable
fun FoldMark(isOpen: Boolean) {
    val turn by animateFloatAsState(if (isOpen) 180f else 0f, tween(350), label = "fold")
    Icon(NimbraIcon.Down, size = 14.dp, tint = NimbraTheme.colors.textFaint, modifier = Modifier.rotate(turn))
}

/** The folded line's sender (Subhead, 15) over the open header's (Sender, 16). */
private const val LINE_SCALE = 15f / 16f
/** The folded line's time (Caption, 12) over the open header's (Footnote, 13). */
private const val LINE_TIME_SCALE = 12f / 13f
/** How far the mail view reaches past the text's margin, to the screen's edges. */
private val BLEED_MAIL = 20.dp
/** What a body's clip leaves on either side, for the mail view that reaches the edges. */
private val BLEED = 40.dp

/** Wider than the view by [width] on either side, as tall as it: clips only top and bottom. */
class HorizontalBleed(private val width: Dp) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val bleed = with(density) { width.toPx() }
        return Outline.Rectangle(Rect(-bleed, 0f, size.width + bleed, size.height))
    }
}

/** Lays the view out [by] wider on either side than its place, centred on it (edge to edge). */
fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val wide = constraints.copy(
        minWidth = constraints.minWidth + extra,
        maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth,
    )
    val placeable = measurable.measure(wide)
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}
