package com.riangle.nimbra.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SwipeAction
import com.riangle.nimbra.design.SwipeActionsRow
import com.riangle.nimbra.design.SwipeRole
import com.riangle.nimbra.design.ThreadRowView
import com.riangle.nimbra.design.color
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.SwipeChoice
import com.riangle.nimbra.model.Swipes
import java.time.LocalDate
import java.time.ZoneId

/**
 * Settings › Lists and swipes: two sample rows, drawn and swiped as a list's own, one open to
 * the right and one to the left (iOS: SwipePreview). A tap on an action changes it; swiping a
 * row tries it, on the sample alone. TalkBack leaves it out: the rows under it say and set the
 * same.
 */
@Composable
internal fun SwipePreview(state: AppState, onChange: (Swipes) -> Unit) {
    val colors = NimbraTheme.colors
    val swipes = state.swipes
    /** What the last action tried does, in place of how to use the preview. */
    var said by remember(swipes) { mutableStateOf<Int?>(null) }
    /** The samples whose unread dot or star was changed by trying it. */
    var unread by remember { mutableStateOf(setOf(0)) }
    var starred by remember { mutableStateOf(emptySet<Int>()) }

    fun tried(choice: SwipeChoice, index: Int) {
        said = when (choice) {
            SwipeChoice.None -> null
            SwipeChoice.Done -> R.string.swipe_preview_done
            SwipeChoice.Snooze -> R.string.swipe_preview_snooze
            SwipeChoice.Trash -> R.string.swipe_preview_trash
            SwipeChoice.Read -> R.string.swipe_preview_read
            SwipeChoice.Star -> R.string.swipe_preview_star
        }
        if (choice == SwipeChoice.Read) unread = if (index in unread) unread - index else unread + index
        if (choice == SwipeChoice.Star) starred = if (index in starred) starred - index else starred + index
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.clearAndSetSemantics { }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.bgList)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)),
        ) {
            for (index in 0..1) {
                PreviewRow(state, index, index in unread, index in starred, opensRight = index == 0, onChange) { tried(it, index) }
            }
        }
        // Two lines from the start, so what is said never moves the choices under it.
        Text(
            stringResource(said ?: R.string.swipe_preview_hint),
            style = NimbraTextStyle.Footnote.style,
            color = colors.textSecondary,
            minLines = 2,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun PreviewRow(
    state: AppState,
    index: Int,
    isUnread: Boolean,
    isStarred: Boolean,
    opensRight: Boolean,
    onChange: (Swipes) -> Unit,
    tried: (SwipeChoice) -> Unit,
) {
    val swipes = state.swipes
    val openRow = remember { mutableStateOf<String?>(null) }
    /** The place whose action is being changed. */
    var changing by remember { mutableStateOf<Place?>(null) }

    @Composable
    fun action(choice: SwipeChoice): SwipeAction {
        val run = { tried(choice) }
        return when (choice) {
            SwipeChoice.None, SwipeChoice.Done -> SwipeAction(choice.key, NimbraIcon.Done, stringResource(R.string.swipe_done), role = SwipeRole.Done, run = run)
            SwipeChoice.Snooze -> SwipeAction(choice.key, NimbraIcon.Clock, stringResource(R.string.swipe_snooze), role = SwipeRole.Snooze, run = run)
            SwipeChoice.Trash -> SwipeAction(choice.key, NimbraIcon.Trash, stringResource(R.string.swipe_trash), role = SwipeRole.Destructive, run = run)
            SwipeChoice.Read ->
                SwipeAction(
                    choice.key, if (isUnread) NimbraIcon.MailOpen else NimbraIcon.MailDot,
                    stringResource(if (isUnread) R.string.swipe_read else R.string.swipe_unread), role = SwipeRole.Read, run = run,
                )
            SwipeChoice.Star ->
                SwipeAction(
                    choice.key, if (isStarred) NimbraIcon.StarMinus else NimbraIcon.Star,
                    stringResource(if (isStarred) R.string.swipe_unstar else R.string.swipe_star), role = SwipeRole.Star, run = run,
                )
        }
    }
    val leading = swipes.rightChoices.map { action(it) }
    val trailing = swipes.leftChoices.map { action(it) }

    Box {
        SwipeActionsRow(
            id = "$index",
            openRow = openRow,
            leading = leading,
            trailing = trailing,
            fullSwipeLeading = true,
            fullSwipeTrailing = true,
            announcesActions = false,
            rest = if (opensRight) 1 else -1,
            onTap = { action ->
                changing = when {
                    // The one at the edge to the left is the full swipe's, alone when both are the same.
                    action in leading -> Place.Right
                    action == trailing.lastOrNull() && swipes.leftFull != SwipeChoice.None -> Place.LeftFull
                    else -> Place.Left
                }
            },
        ) {
            ThreadRowView(sample(state, index, isUnread, isStarred), onClick = null)
        }
        Box(Modifier.align(if (changing == Place.Right) Alignment.BottomStart else Alignment.BottomEnd)) {
            val place = changing
            val picked = when (place) {
                Place.Right -> swipes.right
                Place.LeftFull -> swipes.leftFull
                else -> swipes.left
            }
            SwipeChoiceMenu(
                isOpen = place != null,
                selection = picked,
                onSelect = { choice ->
                    onChange(
                        when (place) {
                            Place.Right -> swipes.copy(right = choice)
                            Place.LeftFull -> swipes.copy(leftFull = choice)
                            else -> swipes.copy(left = choice)
                        },
                    )
                },
            ) { changing = null }
        }
    }
}

private enum class Place { Right, Left, LeftFull }

/** A sample email. Its sender has no address: no picture is looked up. */
@Composable
private fun sample(state: AppState, index: Int, isUnread: Boolean, isStarred: Boolean): ThreadRow {
    val first = index == 0
    val sender = if (first) "Ana Petrović" else "Jonah Reed"
    val time = remember(first) {
        LocalDate.now().atTime(if (first) 9 else 8, if (first) 41 else 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    return ThreadRow(
        id = "swipe-preview-$index",
        accountId = state.accounts.getOrNull(index % state.accounts.size.coerceAtLeast(1))?.id,
        sender = sender,
        senderAddress = "",
        subject = stringResource(if (first) R.string.swipe_preview_subject_1 else R.string.swipe_preview_subject_2),
        snippet = stringResource(if (first) R.string.swipe_preview_text_1 else R.string.swipe_preview_text_2),
        timestampMs = time,
        messageCount = if (state.preferences?.conversations != false) (3 - index).toUInt() else 1u,
        unread = isUnread,
        starred = isStarred,
        labels = emptyList(),
        participants = "",
        loaded = true,
        brandDomain = null,
        authenticity = Authenticity.UNKNOWN,
        hasAttachments = false,
        senders = emptyList(),
        recipients = emptyList(),
    )
}
