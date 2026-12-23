package com.riangle.nimbra.features.snooze

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.SnoozeKind
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupRow
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.model.SnoozeChoice
import com.riangle.nimbra.model.SnoozeTimeText
import kotlinx.coroutines.launch

/**
 * 05 · Snooze, as a bottom sheet: "Snooze until" over the subject, the engine's quick times
 * with when each comes back, any day and time, and "Only if nobody replies" (a reminder). The
 * switch and the time typed are kept for next time, as the Mac keeps them. (iOS: SnoozeSheet.)
 * [snooze] gets when, and whether only if nobody replies.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnoozeSheet(subject: String, functions: EngineFunctions, onDismiss: () -> Unit, snooze: (untilMs: Long, onlyIfNoReply: Boolean) -> Unit) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val kept = remember { SnoozeKept(context) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val choices = remember { SnoozeChoice.quickTimes(functions.snoozeTimes()) }
    var onlyIfNoReply by remember { mutableStateOf(kept.onlyIfNoReply) }
    var picksDate by remember { mutableStateOf(false) }

    fun pick(untilMs: Long) {
        snooze(untilMs, onlyIfNoReply)
        scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Title(subject)
            TypedTimeCard(functions, ::pick)
            GroupCard {
                choices.forEachIndexed { index, choice ->
                    GroupRow(
                        icon = choice.kind.icon,
                        iconColor = colors.accent,
                        title = stringResource(choice.kind.title),
                        divider = index > 0,
                        onClick = { pick(choice.untilMs) },
                    ) {
                        Text(SnoozeTimeText.hint(choice.untilMs), style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
                    }
                }
            }
            GroupCard {
                val shownWord = stringResource(if (picksDate) R.string.shown else R.string.hidden)
                GroupRow(
                    icon = NimbraIcon.Calendar,
                    iconColor = colors.textSecondary,
                    title = stringResource(R.string.pick_date_and_time),
                    divider = false,
                    onClick = { picksDate = !picksDate },
                    modifier = Modifier.semantics { stateDescription = shownWord },
                )
                AnimatedVisibility(picksDate) {
                    Column {
                        HorizontalDivider(color = colors.borderSubtle)
                        SnoozeDatePicker(functions = functions, kept = kept, snooze = ::pick)
                    }
                }
                HorizontalDivider(color = colors.borderSubtle)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = onlyIfNoReply, role = Role.Switch) {
                            onlyIfNoReply = it
                            kept.onlyIfNoReply = it
                        }
                        .semantics { toggleableState = ToggleableState(onlyIfNoReply) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NimbraIcon.Bell, tint = colors.textSecondary)
                    Text(stringResource(R.string.only_if_nobody_replies), style = NimbraTextStyle.Body.style, color = colors.textPrimary, modifier = Modifier.weight(1f))
                    Switch(
                        checked = onlyIfNoReply,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = colors.accent,
                            checkedThumbColor = colors.onAccent,
                            uncheckedTrackColor = colors.surfaceHover,
                            uncheckedBorderColor = colors.borderStrong,
                            uncheckedThumbColor = colors.textTertiary,
                        ),
                    )
                }
            }
        }
    }
}

/** The bar's title: Headline, the subject in Overline under it. */
@Composable
private fun Title(subject: String) {
    val colors = NimbraTheme.colors
    Column(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 4.dp).semantics(mergeDescendants = true) { heading() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.snooze_until), style = NimbraTextStyle.Headline.style, color = colors.textPrimary)
        Text(subject.uppercase(), style = NimbraTextStyle.Overline.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val SnoozeKind.title: Int
    get() = when (this) {
        SnoozeKind.LATER_TODAY -> R.string.snooze_later_today
        SnoozeKind.IN_THREE_HOURS -> R.string.snooze_in_three_hours
        SnoozeKind.TOMORROW -> R.string.snooze_tomorrow
        SnoozeKind.TOMORROW_EVENING -> R.string.snooze_tomorrow_evening
        SnoozeKind.THIS_WEEKEND -> R.string.snooze_this_weekend
        SnoozeKind.NEXT_WEEK -> R.string.snooze_next_week
        SnoozeKind.NO_REPLY_IN_THREE_DAYS -> R.string.snooze_in_three_days
        SnoozeKind.NO_REPLY_IN_A_WEEK -> R.string.snooze_in_a_week
    }

private val SnoozeKind.icon: NimbraIcon
    get() = when (this) {
        SnoozeKind.LATER_TODAY, SnoozeKind.IN_THREE_HOURS -> NimbraIcon.Clock
        SnoozeKind.TOMORROW -> NimbraIcon.Sun
        SnoozeKind.TOMORROW_EVENING -> NimbraIcon.Moon
        SnoozeKind.THIS_WEEKEND, SnoozeKind.NO_REPLY_IN_THREE_DAYS, SnoozeKind.NO_REPLY_IN_A_WEEK -> NimbraIcon.Calendar
        SnoozeKind.NEXT_WEEK -> NimbraIcon.Next
    }

/**
 * What Snooze keeps for next time, as the Mac and iOS keep them: "Only if nobody replies", and
 * the time last picked (minutes after midnight, 9:00 AM at first). Not mail: a choice in the
 * app's own preferences file, which no backup takes.
 */
class SnoozeKept(context: Context) {
    private val store = context.getSharedPreferences("snooze", Context.MODE_PRIVATE)

    var onlyIfNoReply: Boolean
        get() = store.getBoolean("onlyIfNoReply", false)
        set(value) = store.edit().putBoolean("onlyIfNoReply", value).apply()

    var minutes: Int
        get() = store.getInt("time", 9 * 60).coerceIn(0, 24 * 60 - 1)
        set(value) = store.edit().putInt("time", value).apply()
}
