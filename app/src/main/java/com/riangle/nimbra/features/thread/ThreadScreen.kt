package com.riangle.nimbra.features.thread

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.CalendarContract
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.riangle.nimbra.BuildConfig
import com.riangle.nimbra.R
import com.riangle.nimbra.app.SealedAttachments
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageBin
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.Unsubscribe
import com.riangle.nimbra.design.BarAction
import com.riangle.nimbra.design.FloatingChrome
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.LabelPill
import com.riangle.nimbra.design.LoadingLines
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.TabBarMeasures
import com.riangle.nimbra.design.ThreadActionBar
import com.riangle.nimbra.design.engineColor
import com.riangle.nimbra.design.text
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.features.gatekeeper.GatekeeperQuestion
import com.riangle.nimbra.features.labels.LabelsSheet
import com.riangle.nimbra.features.mailboxes.SenderCategoryDialog
import com.riangle.nimbra.features.mailboxes.icon
import com.riangle.nimbra.features.mailboxes.title
import com.riangle.nimbra.features.snooze.SnoozeSheet
import com.riangle.nimbra.features.thread.web.MailNavigation
import com.riangle.nimbra.model.Answer
import com.riangle.nimbra.model.AfterHandling
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.ReplyChoices
import com.riangle.nimbra.model.replyChoices
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.filterSource
import com.riangle.nimbra.model.newFilterLike
import com.riangle.nimbra.model.CalendarInvite
import com.riangle.nimbra.model.DeleteOutcome
import com.riangle.nimbra.model.HandedFile
import com.riangle.nimbra.model.KEY_FILE_LIMIT
import com.riangle.nimbra.model.LabelRequest
import com.riangle.nimbra.model.OpenedThread
import com.riangle.nimbra.model.RelatedMail
import com.riangle.nimbra.model.SenderWords
import com.riangle.nimbra.model.SettingsOpening
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.addAttachedKey
import com.riangle.nimbra.model.allowImages
import com.riangle.nimbra.model.alwaysLoadChoices
import com.riangle.nimbra.model.alwaysLoadImages
import com.riangle.nimbra.model.attachmentFile
import com.riangle.nimbra.model.avatarColorAddress
import com.riangle.nimbra.model.bin
import com.riangle.nimbra.model.blockSenderOf
import com.riangle.nimbra.model.canReportSpam
import com.riangle.nimbra.model.canSnooze
import com.riangle.nimbra.model.deleteForever
import com.riangle.nimbra.model.findRelated
import com.riangle.nimbra.model.flipReaderImages
import com.riangle.nimbra.model.functions
import com.riangle.nimbra.model.gmailUrl
import com.riangle.nimbra.model.grantFullAccessThenDelete
import com.riangle.nimbra.model.hasLabels
import com.riangle.nimbra.model.id
import com.riangle.nimbra.model.isBlocked
import com.riangle.nimbra.model.isInDrafts
import com.riangle.nimbra.model.isNimbraLink
import com.riangle.nimbra.model.isOwnAddress
import com.riangle.nimbra.model.keepUnread
import com.riangle.nimbra.model.labelColor
import com.riangle.nimbra.model.labelNames
import com.riangle.nimbra.model.loadCategories
import com.riangle.nimbra.model.loadKeys
import com.riangle.nimbra.model.loadMessages
import com.riangle.nimbra.model.loadsImages
import com.riangle.nimbra.model.markDoneFromThread
import com.riangle.nimbra.model.messageLink
import com.riangle.nimbra.model.moveToInbox
import com.riangle.nimbra.model.open
import com.riangle.nimbra.model.openMailto
import com.riangle.nimbra.model.openMessageLink
import com.riangle.nimbra.model.openSettings
import com.riangle.nimbra.model.outsideInbox
import com.riangle.nimbra.model.ownAddresses
import com.riangle.nimbra.model.ownAddressesByAccount
import com.riangle.nimbra.model.readerImagesShown
import com.riangle.nimbra.model.readerLoadsImages
import com.riangle.nimbra.model.remoteImage
import com.riangle.nimbra.model.removeAttachmentFiles
import com.riangle.nimbra.model.replyAllReachesOthers
import com.riangle.nimbra.model.reportSpam
import com.riangle.nimbra.model.showAlert
import com.riangle.nimbra.model.shownFrom
import com.riangle.nimbra.model.shownSubject
import com.riangle.nimbra.model.showsOriginal
import com.riangle.nimbra.model.snooze
import com.riangle.nimbra.model.sortsSender
import com.riangle.nimbra.model.startAnswer
import com.riangle.nimbra.model.startUnsubscribe
import com.riangle.nimbra.model.switchView
import com.riangle.nimbra.model.toggleStar
import com.riangle.nimbra.model.trash
import com.riangle.nimbra.model.unblockSenderOf
import com.riangle.nimbra.model.waitingName
import com.riangle.nimbra.model.waitingRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 03 · Thread: the subject beside Back in the header with the arrows and Star, then the labels, who
 * is on it, earlier messages folded and the latest in full (it folds too), and the actions, with
 * their names and More, in a floating glass bar. Opening it reads its messages and marks it read as Preferences say; links
 * show their address before they leave the app. Done, trashed or snoozed from here, it closes
 * ([onGone], else [onBack]). (iOS: ThreadView.)
 *
 * Opened from Gatekeeper, [onAnswer] takes the answer about its sender: the question is above the
 * subject for as long as they wait, and Block sender is that Block.
 *
 * On a foldable, [leading] takes Back's place (the button that hides the list). Beside the
 * list on a tablet, [column] is its top bar instead (iOS: ThreadColumn's toolbar), the subject
 * leads the page, and [LocalThreadLayout] keeps the text to a readable width; [snoozing] is
 * the column's, for the keyboard's Snooze.
 *
 * [steps] are the conversations above and below, for the arrows and what follows one handled
 * ([ThreadReader]); [arrival] is which way this one was reached from another.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThreadScreen(
    model: AppModel,
    state: AppState,
    key: ThreadKey,
    leading: (@Composable () -> Unit)? = null,
    column: ThreadColumnBar? = null,
    snoozing: MutableState<Boolean> = remember { mutableStateOf(false) },
    steps: ThreadSteps? = null,
    arrival: ThreadSteps.Direction? = null,
    onGone: (() -> Unit)? = null,
    onAnswer: ((accept: Boolean) -> Unit)? = null,
    onBack: () -> Unit,
) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val row = state.thread(key)
    // Who waits for an answer, while they do.
    val asked = if (onAnswer != null) state.waitingRow(key) else null
    val subjectLeads = column != null || onAnswer != null
    val opened = state.opened[key]
    val untitled = stringResource(R.string.untitled)
    val subject = shownSubject(row?.subject.orEmpty(), untitled)
    var wasShown by remember { mutableStateOf(false) }
    var left by remember { mutableStateOf(false) }
    val layout = LocalThreadLayout.current
    // A tapped web link, waiting for the person to open it, and its whole address.
    var link by remember { mutableStateOf<LinkConfirmation?>(null) }
    var fullLink by remember { mutableStateOf<String?>(null) }
    // A tapped phone number, waiting for the person to call or write to it.
    var phone by remember { mutableStateOf<PhoneLink?>(null) }
    val accessibility = LocalDensity.current.fontScale >= ACCESSIBILITY_FONT_SCALE
    val availableHeight = LocalConfiguration.current.screenHeightDp.toFloat()
    var unsubscribePage by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var needsAccess by remember { mutableStateOf(false) }
    var showingAside by remember { mutableStateOf(false) }
    // Earlier messages opened in full: the unread ones at first (`Folding.opening`).
    var expanded by remember { mutableStateOf(setOf<String>()) }
    // The thread whose unread messages `expanded` was opened on, once its messages came.
    var openedOn by remember { mutableStateOf<ThreadKey?>(null) }
    var latestFolded by remember { mutableStateOf(false) }
    // A long conversation's hidden middle was shown (Folding.hidden).
    var revealedMiddle by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(setOf<String>()) }
    var labelling by remember { mutableStateOf<LabelRequest?>(null) }
    var sortingSender by remember { mutableStateOf(false) }
    LaunchedEffect(key.accountId) { if (key.accountId !in state.categories) model.loadCategories(key.accountId) }
    // A calendar invitation's event, shown before it goes to the calendar app.
    var adding by remember { mutableStateOf<PendingInvite?>(null) }

    // The one to open once this one has left its list, as Settings say; null, the list.
    var following by remember { mutableStateOf<ThreadKey?>(null) }
    // When it came up, for a second tap meant for the one before it.
    val shownAt = remember { SystemClock.uptimeMillis() }
    fun leave() {
        left = true
        following?.let { steps?.go?.invoke(it, ThreadSteps.Direction.Next) } ?: (onGone ?: onBack)()
    }
    // Done, Snooze, Move to trash or Report spam, then the next conversation when Settings say
    // so. One kept by its list (Done, from a label) is handled all the same. [action] says
    // whether it was made: refused, it does not go on by itself. In the app's own scope: the
    // next one takes this screen's place before the action ends, and its Undo must still come.
    fun handle(action: suspend () -> Boolean) {
        // The second tap of a double tap on the one before, whose place this one just took.
        if (SystemClock.uptimeMillis() - shownAt < DOUBLE_TAP_MS) return
        // Before the action takes this one out of the list.
        following = if (state.afterHandling == AfterHandling.Next) steps?.next else null
        model.work.launch {
            if (!action()) following = null else if (following != null && !left) leave()
        }
    }

    LaunchedEffect(key) { model.open(key) }
    // Opens on what is new, once: reading it does not fold it again.
    LaunchedEffect(key, opened?.messages.isNullOrEmpty()) {
        val messages = opened?.messages?.ifEmpty { null } ?: return@LaunchedEffect
        if (openedOn == key) return@LaunchedEffect
        openedOn = key
        expanded = expanded + Folding.opening(messages)
    }
    DisposableEffect(key) { onDispose { model.removeAttachmentFiles(key) } }
    // Done, trashed or snoozed from here: the thread has left the mailbox. (Before it was
    // shown, it is still being listed.)
    LaunchedEffect(row == null) {
        if (row != null) wasShown = true
        else if (wasShown && !left) {
            leave()
        }
    }

    fun follow(url: String) {
        if (isNimbraLink(url)) {
            model.openMessageLink(url)
            return
        }
        PhoneLink.of(url)?.let {
            phone = it
            return
        }
        if (!MailNavigation.leavesApp(url)) return
        if (url.startsWith("mailto:", ignoreCase = true)) {
            model.openMailto(url)
            return
        }
        val confirmation = LinkConfirmation(url, accessibility, availableHeight)
        if (confirmation.opensFullLinkDirectly) fullLink = url else link = confirmation
    }
    fun file(attachment: AttachmentInfo, use: (HandedFile) -> Unit) {
        if (attachment.attachmentId in downloading) return
        downloading = downloading + attachment.attachmentId
        scope.launch {
            val written = model.attachmentFile(attachment, key)
            downloading = downloading - attachment.attachmentId
            written?.let(use)
        }
    }
    val inTrash = state.outsideInbox(key) == Mailbox.Trash
    fun trashOrDelete() {
        // In Trash it is for good, so it asks first, as the menu does.
        if (inTrash) deleting = true else handle { model.trash(key) != null }
    }

    val more: @Composable (() -> Unit) -> Unit = { close ->
        More(
            model = model, state = state, key = key, thread = opened, close = close,
            unsubscribe = { unsubscribe(it, model, key, ::follow) { page -> unsubscribePage = page } },
            openInBrowser = { browse(context, it) },
            delete = { deleting = true },
            trash = { handle { model.trash(key) != null } },
            reportSpam = { handle { model.reportSpam(key) != null } },
            label = { labelling = LabelRequest(key, it) },
            sortSender = { sortingSender = true },
            blockSender = { if (asked != null && onAnswer != null) onAnswer(false) else model.blockSenderOf(key) },
        )
    }

    // Reached from the one above or below, it comes in from that side.
    val arrived = remember { Animatable(if (arrival == null) 1f else 0f) }
    LaunchedEffect(Unit) { arrived.animateTo(1f, tween(ARRIVAL_MS)) }
    val from = if (arrival == ThreadSteps.Direction.Previous) -ArrivalDistance else ArrivalDistance

    // One reached from another says its subject, as nothing else tells TalkBack the page changed.
    val announced = if (arrival != null && row != null) Modifier.semantics { paneTitle = subject } else Modifier
    Box(Modifier.fillMaxSize().background(colors.bgList).then(announced)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (column != null) {
                ColumnHeader(
                    bar = column,
                    actions = listOf(
                        BarAction(NimbraIcon.Done, stringResource(R.string.done)) { handle { model.markDoneFromThread(key) != null } },
                        BarAction(NimbraIcon.Clock, stringResource(R.string.snooze)) { snoozing.value = true }.takeIf { state.canSnooze(key) },
                        BarAction(NimbraIcon.Reply, stringResource(R.string.reply)) { model.startAnswer(Answer.Reply, key) },
                        // Only once the latest message shows there is someone else to answer;
                        // More has it otherwise.
                        BarAction(NimbraIcon.ReplyAll, stringResource(R.string.reply_all)) { model.startAnswer(Answer.ReplyAll, key) }
                            .takeIf { state.replyAllReachesOthers(key) == true },
                        BarAction(NimbraIcon.Forward, stringResource(R.string.forward)) { model.startAnswer(Answer.Forward, key) },
                    ).filterNotNull().takeIf { row != null }.orEmpty(),
                    starred = row?.starred == true,
                    onStar = { scope.launch { model.toggleStar(key) } },
                    more = more,
                )
            } else Header(
                subject = if (row != null && !subjectLeads) subject else "",
                starred = row?.starred == true,
                onBack = onBack,
                leading = leading,
                steps = steps,
                onStar = { scope.launch { model.toggleStar(key) } },
            )
            // The text in a column of its own, as wide as the layout lets it be, centred.
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            Column(
                Modifier
                    .graphicsLayer {
                        alpha = arrived.value
                        translationY = (1f - arrived.value) * from.toPx()
                    }
                    .then(layout.maxWidth?.let { Modifier.widthIn(max = it) } ?: Modifier)
                    .fillMaxWidth()
                    .padding(horizontal = layout.margin)
                    .padding(
                        top = layout.top,
                        bottom = 24.dp + when {
                            layout.hasActionBar -> TabBarMeasures.height + TabBarMeasures.bottomGap
                            column?.bottom != null -> QuickReplyMeasures.height
                            else -> 0.dp
                        },
                    )
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(ThreadLayout.spacing),
            ) {
                if (row == null) return@Column
                if (asked != null && onAnswer != null) GatekeeperQuestion(asked.waitingName, onAnswer)
                // Beside the list, or under Gatekeeper's question, the subject leads the page (iOS: SubjectTitle).
                if (subjectLeads) {
                    Text(subject, style = NimbraTextStyle.Subject.style, color = colors.textPrimary, modifier = Modifier.semantics { heading() })
                }
                val labels = state.labelNames(row, key.accountId)
                if (labels.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (name in labels) LabelPill(name, dot = engineColor(state.labelColor(name, key.accountId)) ?: colors.accent)
                    }
                }
                val thread = (opened ?: OpenedThread(row)).let { if (showingAside) it.withAside else it }
                val mine = state.ownAddresses.map { it.lowercase() }.toSet()
                Participants(
                    thread.participants, maxOf(row.messageCount.toInt(), thread.messages.size), mine,
                    authenticity = thread::senderAuthenticity, ownCopy = thread::wroteOwnCopy,
                )
                AsideLine(opened, state.bin(openedIn = key), showingAside) { showingAside = !showingAside }
                Messages(
                    model = model, state = state, key = key, thread = thread,
                    expanded = expanded, latestFolded = latestFolded, downloading = downloading,
                    revealedMiddle = revealedMiddle, revealMiddle = { revealedMiddle = true },
                    setOpen = { message, open ->
                        if (message.id == thread.latest?.id) latestFolded = !open
                        else expanded = if (open) expanded + message.id else expanded - message.id
                    },
                    follow = ::follow,
                    openFile = { attachment -> file(attachment) { openFile(context, it, attachment.mime) } },
                    shareFile = { attachment -> file(attachment) { shareFile(context, it, attachment.mime) } },
                    // A calendar invitation: its event in Add to Calendar first, then the calendar
                    // app's new event, filled from it; a file with no event in it opens as any other.
                    addToCalendar = { attachment ->
                        file(attachment) { written ->
                            scope.launch {
                                val invite = withContext(Dispatchers.IO) { CalendarInvite.read(written) }
                                if (invite == null) openFile(context, written, attachment.mime)
                                else adding = PendingInvite(invite, written, attachment.mime)
                            }
                        }
                    },
                )
            }
            }
        }
        if (row != null && column != null) {
            column.bottom?.let { bottom -> Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) { bottom() } }
        }
        if (row != null && layout.hasActionBar) {
            val choices = state.replyChoices(key)
            ThreadActionBar(
                actions = listOfNotNull(
                    BarAction(NimbraIcon.Done, stringResource(R.string.done)) { handle { model.markDoneFromThread(key) != null } },
                    BarAction(NimbraIcon.Clock, stringResource(R.string.snooze)) { snoozing.value = true }.takeIf { state.canSnooze(key) },
                    BarAction(
                        NimbraIcon.Trash, stringResource(if (inTrash) R.string.delete_forever else R.string.move_to_trash),
                        name = stringResource(R.string.mailbox_trash), run = ::trashOrDelete,
                    ),
                    // The bar's main action. To several people it asks: only the one who wrote, or everyone.
                    if (choices == null) {
                        BarAction(NimbraIcon.Reply, stringResource(R.string.reply), isMain = true) { model.startAnswer(Answer.Reply, key) }
                    } else {
                        BarAction(
                            NimbraIcon.ReplyAll, stringResource(R.string.reply_options), name = stringResource(R.string.reply), isMain = true,
                            menu = { close -> ReplyMenu(choices, close) { model.startAnswer(it, key) } },
                        )
                    },
                    BarAction(NimbraIcon.More, stringResource(R.string.more), menu = more),
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = TabBarMeasures.bottomGap),
            )
        }
    }

    if (snoozing.value) {
        SnoozeSheet(subject = subject, functions = model.functions, onDismiss = { snoozing.value = false }) { untilMs, onlyIfNoReply ->
            handle { model.snooze(key, untilMs, onlyIfNoReply) != null }
        }
    }
    link?.let { confirmation ->
        LinkDialog(
            confirmation,
            open = { browse(context, confirmation.url) },
            copyLink = { copy(context, confirmation.url) },
            fullLink = { fullLink = confirmation.url },
            dismiss = { link = null },
        )
    }
    phone?.let { number -> PhoneSheet(number) { phone = null } }
    adding?.let { pending ->
        AddToCalendarSheet(
            pending.invite,
            add = { if (!addToCalendar(context, pending.invite)) openFile(context, pending.file, pending.mime) },
            onDismiss = { adding = null },
        )
    }
    fullLink?.let { url ->
        FullLinkSheet(url, open = { browse(context, url) }, copyLink = { copy(context, url) }, onDismiss = { fullLink = null })
    }
    unsubscribePage?.let { url ->
        UnsubscribeDialog(MailNavigation.shownHost(url), open = { browse(context, url) }, dismiss = { unsubscribePage = null })
    }
    if (deleting) {
        DeleteForeverDialog(
            confirm = {
                handle {
                    val outcome = model.deleteForever(key)
                    if (outcome == DeleteOutcome.NeedsFullAccess) needsAccess = true
                    outcome == DeleteOutcome.Deleted
                }
            },
            dismiss = { deleting = false },
        )
    }
    if (sortingSender) SenderCategoryDialog(model, key) { sortingSender = false }
    labelling?.let { request ->
        LabelsSheet(
            model = model,
            state = state,
            request = request,
            onDismiss = { labelling = null },
            onMoveToInbox = { scope.launch { model.moveToInbox(key) } },
        )
    }
    if (needsAccess) FullAccessDialog(grant = { model.grantFullAccessThenDelete(key) { needsAccess = true } }, dismiss = { needsAccess = false })
}

/**
 * Back (or [leading] in its place), the subject on one line, the arrows to the conversations
 * around it ([steps]) and Star: the header row. More is in the bar of actions.
 */
@Composable
private fun Header(
    subject: String,
    starred: Boolean,
    onBack: () -> Unit,
    leading: (@Composable () -> Unit)?,
    steps: ThreadSteps?,
    onStar: () -> Unit,
) {
    val colors = NimbraTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = FloatingChrome.margin, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(FloatingChrome.itemGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) leading() else GlassIconButton(NimbraIcon.Back, stringResource(R.string.back), onBack)
        Text(
            subject,
            style = NimbraTextStyle.Headline.style,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (steps != null) StepArrows(steps)
        GlassIconButton(
            NimbraIcon.Star,
            stringResource(if (starred) R.string.unstar else R.string.star),
            onStar,
            tint = if (starred) colors.accentAmber else colors.textPrimary,
            selected = starred,
        )
    }
}

/** What Reply asks of a message that went to several people: who and how many each answer writes to. */
@Composable
private fun ReplyMenu(choices: ReplyChoices, close: () -> Unit, answer: (Answer) -> Unit) {
    val colors = NimbraTheme.colors
    @Composable
    fun item(title: String, icon: NimbraIcon, choice: Answer) = DropdownMenuItem(
        text = { Text(title, style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
        leadingIcon = { Icon(icon, size = 18.dp, tint = colors.textPrimary) },
        onClick = {
            close()
            answer(choice)
        },
    )
    item(choices.name?.let { stringResource(R.string.reply_to, it) } ?: stringResource(R.string.reply), NimbraIcon.Reply, Answer.Reply)
    item(stringResource(R.string.reply_all_count, choices.count), NimbraIcon.ReplyAll, Answer.ReplyAll)
}

/** The More menu, as the iOS app's: answers, Mark as unread, the view, Unsubscribe, then where it goes. */
@Composable
private fun More(
    model: AppModel,
    state: AppState,
    key: ThreadKey,
    thread: OpenedThread?,
    close: () -> Unit,
    unsubscribe: (String) -> Unit,
    openInBrowser: (String) -> Unit,
    delete: () -> Unit,
    trash: () -> Unit,
    reportSpam: () -> Unit,
    label: (LabelRequest.Mode) -> Unit,
    sortSender: () -> Unit,
    blockSender: () -> Unit,
) {
    val colors = NimbraTheme.colors
    val scope = rememberCoroutineScope()
    @Composable
    fun item(title: Int, icon: NimbraIcon, destructive: Boolean = false, run: () -> Unit) {
        val tint = if (destructive) colors.accentRose else colors.textPrimary
        DropdownMenuItem(
            text = { Text(stringResource(title), style = NimbraTextStyle.Body.style, color = tint) },
            leadingIcon = { Icon(icon, size = 18.dp, tint = tint) },
            onClick = {
                close()
                run()
            },
        )
    }
    val hasActionBar = LocalThreadLayout.current.hasActionBar
    // Until the latest message is read: then Reply offers it when it reaches anyone else (the
    // column's bar has its own button).
    if (state.replyAllReachesOthers(key) == null) {
        item(R.string.reply_all, NimbraIcon.ReplyAll) { model.startAnswer(Answer.ReplyAll, key) }
    }
    if (hasActionBar) item(R.string.forward, NimbraIcon.Forward) { model.startAnswer(Answer.Forward, key) }
    // The latest message as it arrived, an .eml.
    item(R.string.forward_as_attachment, NimbraIcon.Clip) { model.startAnswer(Answer.ForwardAsAttachment, key) }
    item(R.string.mark_as_unread, NimbraIcon.Mail) { model.keepUnread(key) }
    // Mailboxes: Label (where labels are not folders), Move to, Star, Block sender.
    if (state.account(key.accountId)?.kind?.hasLabels != false) {
        item(R.string.label_action, NimbraIcon.Tag) { label(LabelRequest.Mode.Label) }
    }
    item(R.string.move_to, NimbraIcon.Folder) { label(LabelRequest.Mode.Move) }
    if (state.sortsSender(key)) item(R.string.always_show_in, NimbraIcon.Inbox, run = sortSender)
    if (state.filterSource(key) != null) item(R.string.filters_like_this, NimbraIcon.Sort) { model.newFilterLike(key) }
    // The phone's header has Star, and its bar Trash.
    if (!hasActionBar) {
        val starred = state.thread(key)?.starred == true
        item(if (starred) R.string.remove_star else R.string.star, NimbraIcon.Star) { scope.launch { model.toggleStar(key) } }
    }
    HorizontalDivider(color = colors.borderSubtle)
    if (state.isBlocked(key)) {
        item(R.string.unblock_sender, NimbraIcon.Ban) { model.unblockSenderOf(key) }
    } else {
        item(R.string.block_sender, NimbraIcon.Ban, destructive = true, run = blockSender)
    }
    val latest = thread?.latest
    if (latest?.html != null) {
        if (state.showsOriginal(latest)) {
            item(R.string.switch_to_reader, NimbraIcon.List) { model.switchView(latest) }
        } else {
            item(R.string.switch_to_original, NimbraIcon.News) { model.switchView(latest) }
        }
    }
    thread?.messages?.lastOrNull { it.unsubscribe != null }?.unsubscribe?.let { link ->
        item(R.string.unsubscribe, NimbraIcon.Ban) { unsubscribe(link) }
    }
    // Find related: the thread's subject (a person's are in the message's details).
    val subject = state.thread(key)?.subject.orEmpty()
    if (RelatedMail.Subject.query(null, subject) != null) {
        HorizontalDivider(color = colors.borderSubtle)
        item(RelatedMail.Subject.title, RelatedMail.Subject.icon) { model.findRelated(RelatedMail.Subject, key) }
    }
    HorizontalDivider(color = colors.borderSubtle)
    val outside = state.outsideInbox(key)
    if (outside != null) item(R.string.move_to_inbox, NimbraIcon.Inbox) { scope.launch { model.moveToInbox(key) } }
    val context = LocalContext.current
    item(R.string.copy_nimbra_link, NimbraIcon.Copy) { scope.launch { model.messageLink(key)?.let { copyLink(context, model, it) } } }
    state.gmailUrl(key)?.let { url -> item(R.string.open_in_gmail, NimbraIcon.Link) { openInBrowser(url) } }
    if (hasActionBar) {
        // In the bar.
    } else if (outside == Mailbox.Trash) {
        item(R.string.delete_forever, NimbraIcon.Trash, destructive = true, run = delete)
    } else {
        item(R.string.move_to_trash, NimbraIcon.Trash, destructive = true, run = trash)
    }
    if (state.canReportSpam(key)) item(R.string.report_spam, NimbraIcon.Ban, destructive = true, run = reportSpam)
}

/**
 * The conversation: each message one view, folded to a line or open, between hairlines. A long
 * conversation's middle is one line until it is tapped ([HiddenMessages]).
 */
@Composable
private fun Messages(
    model: AppModel,
    state: AppState,
    key: ThreadKey,
    thread: OpenedThread,
    expanded: Set<String>,
    latestFolded: Boolean,
    downloading: Set<String>,
    revealedMiddle: Boolean,
    revealMiddle: () -> Unit,
    setOpen: (MailMessage, Boolean) -> Unit,
    follow: (String) -> Unit,
    openFile: (AttachmentInfo) -> Unit,
    shareFile: (AttachmentInfo) -> Unit,
    addToCalendar: (AttachmentInfo) -> Unit,
) {
    val colors = NimbraTheme.colors
    if (thread.latest == null) {
        if (key in state.unreadable) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.could_not_load_message), style = NimbraTextStyle.Reading.style, color = colors.textSecondary)
                state.unreadableReasons[key]?.let { reason ->
                    // The engine's words, made to be shown: what to do about it.
                    SelectionContainer {
                        Text(reason.text(), style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
                    }
                }
                val scope = rememberCoroutineScope()
                OutlinedButton(
                    onClick = { scope.launch { model.loadMessages(key) } },
                    border = BorderStroke(1.dp, colors.borderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent),
                ) {
                    Text(stringResource(R.string.try_again), style = NimbraTextStyle.SubheadMedium.style)
                }
            }
        } else {
            // The messages are coming: a few lines in their place.
            LoadingLines(stringResource(R.string.loading_message))
        }
        return
    }
    val words = SenderWords(
        me = stringResource(R.string.sender_me),
        draft = stringResource(R.string.draft),
        unknownSender = stringResource(R.string.unknown_sender),
    )
    val functions = model.functions
    val context = LocalContext.current
    var coloring by remember(key) { mutableStateOf<MailMessage?>(null) }
    coloring?.let { message ->
        AvatarColorSheet(
            model, message, avatarColorAddress(
                message.from.address, vouched = message.ownCopy || message.authenticity == Authenticity.PASS, own = state.ownAddressesByAccount,
            ),
        ) { coloring = null }
    }
    var explained by remember(key) { mutableStateOf<MessageSecurity?>(null) }
    explained?.let { security -> SecuritySheet(model, security) { explained = null } }
    // A key attached: Add key is offered to an account that writes encrypted itself, until it is added.
    val holdsKeyFile = thread.messages.any { message -> message.attachments.any { functions.isOpenpgpKeyFile(it.mime) } }
    LaunchedEffect(key.accountId, holdsKeyFile) { if (holdsKeyFile) model.loadKeys(key.accountId) }
    val canAddKeys = state.accountKeys[key.accountId]?.security?.hasOpenpgpKey == true
    val addedKeys = remember(key) { mutableStateListOf<String>() }
    var addingKey by remember(key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val actions = remember(model, key, canAddKeys) {
        MessageActions(
            showSecurity = { explained = it.security },
            compareKey = { model.openSettings(SettingsOpening.Key(it)) },
            openAccountSecurity = { model.openSettings(SettingsOpening.Security(key.accountId)) },
            isKey = { functions.isOpenpgpKeyFile(it.mime) },
            offersKey = {
                canAddKeys && functions.isOpenpgpKeyFile(it.mime) && it.size <= KEY_FILE_LIMIT.toULong() && "${it.messageId}/${it.attachmentId}" !in addedKeys
            },
            addKey = { file ->
                if (!addingKey) {
                    addingKey = true
                    scope.launch {
                        try {
                            if (model.addAttachedKey(file, key.accountId)) addedKeys += "${file.messageId}/${file.attachmentId}"
                        } finally {
                            addingKey = false
                        }
                    }
                }
            },
            fetch = { model.remoteImage(it) },
            open = follow,
            loadImages = { model.allowImages(it) },
            alwaysLoad = { source, message -> model.alwaysLoadImages(source, message, key) },
            openFile = openFile,
            shareFile = shareFile,
            addToCalendar = addToCalendar,
            isOwn = { model.state.value.isOwnAddress(it) },
            findRelated = { related, person -> model.findRelated(related, key, person) },
            avatarColor = { message ->
                if (!message.hasAvatarColor || model.pictures.isShown(message.from.address, message.authenticity, message.ownCopy)) null else ({ coloring = message })
            },
            copyLink = { message -> functions.messageLink(message.messageId)?.let { { copyLink(context, model, it) } } },
            flipReaderImages = { model.flipReaderImages(key) },
        )
    }
    val open = Folding.open(thread.messages, expanded, latestFolded)
    val hidden = thread.messages.slice(Folding.hidden(thread.messages, open, revealedMiddle))
    val shown = Folding.ordered(thread.messages, state.readingOptions.newestFirst)
    val entries = entries(shown, hidden)
    val drafts = state.isInDrafts(key)
    fun isOpen(entry: Entry) = entry is Entry.Message && entry.message.id in open
    Column {
        entries.forEachIndexed { index, entry ->
            val entryOpen = isOpen(entry)
            val afterOpen = index > 0 && isOpen(entries[index - 1])
            val beforeLine = index + 1 < entries.size && !isOpen(entries[index + 1])
            if (index > 0 && (entryOpen || afterOpen)) Spacer(Modifier.height(18.dp))
            if (!entryOpen) HorizontalDivider(color = colors.borderSubtle)
            when (entry) {
                is Entry.Hidden -> HiddenMessages(entry.messages, revealMiddle)
                is Entry.Message -> {
                    val message = entry.message
                    MessageView(
                        message = message,
                        sender = shownFrom(message.from, state.ownAddresses, drafts, words),
                        reading = MessageReading(
                            showsOriginal = state.showsOriginal(message),
                            loadsImages = state.loadsImages(message, key, functions),
                            imageChoices = state.alwaysLoadChoices(message, key, functions),
                            textScale = state.readingOptions.textScale,
                            darkEmails = state.readingOptions.darkEmails,
                            readerShowsImages = state.readerImagesShown(key),
                            readerLoadsImages = state.readerLoadsImages(message, key, functions),
                            readerImagesSetting = state.readingOptions.readerImages,
                            attachmentsAbove = state.readingOptions.attachmentsAbove,
                        ),
                        actions = actions,
                        downloading = downloading,
                        isOpen = entryOpen,
                        toggle = if (Folding.folds(thread.messages)) ({ setOpen(message, !entryOpen) }) else null,
                        // A short conversation's folded messages are laid out ahead, so they
                        // open at once; a long one's as they are opened.
                        preloads = thread.messages.size <= PRELOADED_MESSAGES,
                    )
                }
            }
            // The line after the last of a run closes it.
            if (!entryOpen && !beforeLine) HorizontalDivider(color = colors.borderSubtle)
        }
    }
}

/** A place in the conversation: a message, or the line its hidden middle folds into. */
private sealed interface Entry {
    data class Message(val message: MailMessage) : Entry
    data class Hidden(val messages: List<MailMessage>) : Entry
}

/** The messages as shown, the hidden ones as one line where the first of them would be. */
private fun entries(shown: List<MailMessage>, hidden: List<MailMessage>): List<Entry> {
    val ids = hidden.map { it.id }.toSet()
    val entries = mutableListOf<Entry>()
    for (message in shown) {
        if (message.id !in ids) entries.add(Entry.Message(message))
        else if (entries.none { it is Entry.Hidden }) entries.add(Entry.Hidden(hidden))
    }
    return entries
}

/** How long after one took another's place a tap is still the last one's: the second of a double tap. */
private const val DOUBLE_TAP_MS = 400L

/** A conversation reached from the one above or below, coming in. */
private const val ARRIVAL_MS = 250
private val ArrivalDistance = 48.dp

/** The most messages a conversation lays out while folded (each mail view is a web view). */
private const val PRELOADED_MESSAGES = 8

/**
 * What the thread sets aside here, in a line with Show (or Hide), as Gmail does: "1 deleted
 * message", "2 messages in Spam", or in Trash "1 message not in Trash".
 */
@Composable
private fun AsideLine(thread: OpenedThread?, bin: MessageBin?, showing: Boolean, toggle: () -> Unit) {
    val aside = thread?.aside.orEmpty()
    if (aside.isEmpty()) return
    val colors = NimbraTheme.colors
    val count = aside.size
    val text = when {
        bin == MessageBin.TRASH -> pluralStringResource(R.plurals.aside_not_in_trash, count, count)
        bin == MessageBin.SPAM -> pluralStringResource(R.plurals.aside_not_in_spam, count, count)
        aside.all { it.bin == MessageBin.TRASH } -> pluralStringResource(R.plurals.aside_deleted, count, count)
        aside.all { it.bin == MessageBin.SPAM } -> pluralStringResource(R.plurals.aside_in_spam, count, count)
        else -> pluralStringResource(R.plurals.aside_in_trash_or_spam, count, count)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (bin == null) NimbraIcon.Trash else NimbraIcon.Inbox, tint = colors.textSecondary)
        Text(text, style = NimbraTextStyle.Subhead.style, color = colors.textSecondary, modifier = Modifier.weight(1f))
        OutlinedButton(
            onClick = toggle,
            border = BorderStroke(1.dp, colors.borderStrong),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent),
        ) {
            Text(stringResource(if (showing) R.string.hide else R.string.show), style = NimbraTextStyle.SubheadMedium.style)
        }
    }
}

/**
 * A tapped web link: its real host and address first (iOS's link confirmation), front-trimmed
 * when long, then opening it outside Nimbra, the clipboard, or Full Link for the exact address.
 */
@Composable
private fun LinkDialog(confirmation: LinkConfirmation, open: () -> Unit, copyLink: () -> Unit, fullLink: () -> Unit, dismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = colors.surfaceRaised,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(confirmation.title, style = NimbraTextStyle.Headline.style) },
        text = { Text(confirmation.preview, style = NimbraTextStyle.Footnote.style, maxLines = 6, overflow = TextOverflow.Ellipsis) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { dismiss(); open() }) {
                    Text(stringResource(R.string.open_link), style = NimbraTextStyle.BodyMedium.style, color = colors.accent)
                }
                TextButton(onClick = { dismiss(); copyLink() }) {
                    Text(stringResource(R.string.copy_link), style = NimbraTextStyle.Body.style, color = colors.accent)
                }
                if (confirmation.isShortened) {
                    TextButton(onClick = { dismiss(); fullLink() }) {
                        Text(stringResource(R.string.full_link), style = NimbraTextStyle.Body.style, color = colors.accent)
                    }
                }
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.cancel), style = NimbraTextStyle.Body.style, color = colors.accent)
                }
            }
        },
    )
}

/** A calendar invitation read from its downloaded [file], waiting in Add to Calendar. */
private class PendingInvite(val invite: CalendarInvite, val file: HandedFile, val mime: String)

/** The text size from which the link's dialog shortens more (iOS's accessibility sizes). */
private const val ACCESSIBILITY_FONT_SCALE = 1.5f

/** A list's unsubscribe page: it opens in the browser after the person confirms (the page asks again). */
@Composable
private fun UnsubscribeDialog(host: String, open: () -> Unit, dismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = colors.surfaceRaised,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(stringResource(R.string.unsubscribe), style = NimbraTextStyle.Headline.style) },
        text = { Text(stringResource(R.string.opens_host_to_unsubscribe, host), style = NimbraTextStyle.Subhead.style) },
        confirmButton = {
            TextButton(onClick = { dismiss(); open() }) {
                Text(stringResource(R.string.open_host, host), style = NimbraTextStyle.BodyMedium.style, color = colors.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel), style = NimbraTextStyle.Body.style, color = colors.accent)
            }
        },
    )
}

/**
 * Unsubscribe: the list's page waits for the person to confirm; a mail one prepares the exact
 * message the list asks for; an address that is not valid says so.
 */
private fun unsubscribe(link: String, model: AppModel, key: ThreadKey, follow: (String) -> Unit, page: (String) -> Unit) {
    when (val action = model.functions.unsubscribeAction(link)) {
        is Unsubscribe.Web -> if (MailNavigation.leavesApp(action.url) && !action.url.startsWith("mailto:", true)) page(action.url)
        is Unsubscribe.Mail -> model.startUnsubscribe(action.to, action.subject, action.body, key.accountId)
        null -> model.showAlert(MailError.Worded(R.string.invalid_unsubscribe))
    }
}

/** Opens a web link in the browser: only http and https ones, checked again. */
private fun browse(context: Context, url: String) {
    if (!MailNavigation.leavesApp(url) || url.startsWith("mailto:", ignoreCase = true)) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        context.startActivity(intent)
    } catch (none: ActivityNotFoundException) {
        // No browser on this phone: nothing to open it in.
    }
}

/** An attachment's address, from the FileProvider or from memory: readable only by the app it is handed to. */
private fun shared(context: Context, file: HandedFile): Uri = when (file) {
    is HandedFile.OnDisk -> FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.attachments", file.file)
    is HandedFile.InMemory -> SealedAttachments.uri(file)
}

/** Opens a downloaded attachment in the app the phone has for it. */
private fun openFile(context: Context, file: HandedFile, mime: String) {
    val uri = shared(context, file)
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, safeMime(mime))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(intent, file.name))
    } catch (none: ActivityNotFoundException) {
        android.widget.Toast.makeText(context, R.string.no_app_for_file, android.widget.Toast.LENGTH_SHORT).show()
    }
}

/**
 * Add to Calendar: the calendar app's new event, filled from a calendar invitation
 * ([CalendarInvite]). The person picks the calendar and saves it, or cancels; the screen is the
 * calendar app's own, so Nimbra asks for no access to the calendars. False when no app takes it.
 */
private fun addToCalendar(context: Context, invite: CalendarInvite): Boolean {
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, invite.startMs)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, invite.endMs)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, invite.isAllDay)
        .putExtra(CalendarContract.Events.TITLE, invite.title)
    invite.location?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
    // The event's link goes under its notes: Android's events have no field of their own for one.
    listOfNotNull(invite.notes, invite.url).takeIf { it.isNotEmpty() }?.let {
        intent.putExtra(CalendarContract.Events.DESCRIPTION, it.joinToString("\n\n"))
    }
    return try {
        context.startActivity(intent)
        true
    } catch (none: ActivityNotFoundException) {
        false
    }
}

/** Shares a downloaded attachment through the system's share sheet. */
private fun shareFile(context: Context, file: HandedFile, mime: String) {
    val uri = shared(context, file)
    val intent = Intent(Intent.ACTION_SEND)
        .setType(safeMime(mime))
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri(file.name, uri)
    context.startActivity(Intent.createChooser(intent, file.name))
}

/** A file's type as the mail said it, when it is one; else plain bytes. */
private fun safeMime(mime: String): String =
    mime.lowercase().takeIf { Regex("^[a-z0-9.+-]+/[a-z0-9.+-]+$").matches(it) } ?: "application/octet-stream"
