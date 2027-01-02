package com.riangle.nimbra.features.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.ChipLabel
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.RecentSearch
import com.riangle.nimbra.model.SearchFilters
import com.riangle.nimbra.model.searchedAccount

/**
 * The filters under Search's field, in one row that scrolls (iOS: SearchChips): From, Date, Has
 * file and Unread, then the account (with more than one) and Trash and Spam. One that is on is
 * in the accent's tint, and a tap takes it off. [pickSender] opens the people, to choose who
 * the mail is from.
 */
@Composable
internal fun SearchChips(
    state: AppState,
    filters: SearchFilters,
    onFilters: (SearchFilters) -> Unit,
    onAccount: (String?) -> Unit,
    pickSender: () -> Unit,
) {
    ChipRow {
        val who = filters.who
        val remove = stringResource(R.string.search_remove_filter)
        SearchChip(
            title = who?.title() ?: stringResource(R.string.detail_from), icon = NimbraIcon.User, isSelected = who != null,
            trailing = if (who == null) null else NimbraIcon.X,
            modifier = Modifier.semantics {
                selected = who != null
                if (who != null) onClick(label = remove, action = null)
            },
        ) { if (who != null) onFilters(filters.copy(who = null)) else pickSender() }
        MenuChip(
            name = stringResource(R.string.detail_date), icon = NimbraIcon.Calendar,
            chosen = filters.age?.title(), none = stringResource(R.string.search_any_time),
            choices = listOf<SearchFilters.Age?>(null) + SearchFilters.Age.entries,
            isChosen = { it == filters.age },
            title = { it?.title() ?: stringResource(R.string.search_any_time) },
        ) { onFilters(filters.copy(age = it)) }
        SwitchChip(stringResource(R.string.search_has_file), NimbraIcon.Clip, filters.hasFile) { onFilters(filters.copy(hasFile = it)) }
        SwitchChip(stringResource(R.string.unread), NimbraIcon.MailDot, filters.isUnread) { onFilters(filters.copy(isUnread = it)) }
        if (state.spaceAccounts.size > 1) {
            val every = stringResource(R.string.all_accounts)
            val only = state.searchedAccount
            MenuChip(
                name = stringResource(R.string.search_account), icon = NimbraIcon.Mail,
                chosen = only?.let(state::account)?.email, none = every, shown = every,
                choices = listOf<String?>(null) + state.spaceAccounts.map { it.id },
                isChosen = { it == only },
                title = { id -> id?.let(state::account)?.email ?: every },
                pick = onAccount,
            )
        }
        SwitchChip(
            stringResource(R.string.trash_and_spam), NimbraIcon.Trash, filters.anywhere,
            hint = stringResource(R.string.search_trash_and_spam_too),
        ) { onFilters(filters.copy(anywhere = it)) }
    }
}

/**
 * The last searches made on this phone, in a row under the field while it is ready to type in
 * and empty (iOS: SearchRecents). Each has a button that removes it; Clear, last, removes them all.
 */
@Composable
internal fun SearchRecents(searches: List<RecentSearch>, run: (RecentSearch) -> Unit, remove: (RecentSearch) -> Unit, clear: () -> Unit) {
    val colors = NimbraTheme.colors
    val fill = colors.surfaceHover
    val edge = colors.borderSubtle
    ChipRow {
        for (search in searches) {
            val title = search.title()
            val removes = stringResource(R.string.remove)
            Row(
                Modifier
                    // As tall as the filters' chips, 48 dp to the finger.
                    .drawBehind {
                        val inset = 5.dp.toPx()
                        val line = 1.dp.toPx()
                        val capsule = Size(size.width, size.height - inset * 2)
                        val corner = CornerRadius(capsule.height / 2)
                        drawRoundRect(fill, Offset(0f, inset), capsule, corner)
                        drawRoundRect(
                            edge, Offset(line / 2, inset + line / 2), Size(capsule.width - line, capsule.height - line), corner, style = Stroke(line),
                        )
                    }
                    .clip(CircleShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .clickable(role = Role.Button) { run(search) }
                        .heightIn(min = 48.dp)
                        .padding(start = 14.dp, end = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NimbraIcon.Clock, size = 14.dp, tint = colors.textTertiary)
                    Text(
                        title,
                        style = NimbraTextStyle.SubheadMedium.style,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 200.dp),
                    )
                }
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { remove(search) }
                        .semantics { contentDescription = "$removes, $title" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(NimbraIcon.X, size = 14.dp, tint = colors.textTertiary)
                }
            }
        }
        val label = stringResource(R.string.search_clear_recents)
        Box(
            Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = clear).heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.search_clear), Modifier.semantics { contentDescription = label }, style = NimbraTextStyle.SubheadMedium.style, color = colors.accent)
        }
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** The kit's chip, 48 dp to the finger, its ripple in the capsule. */
@Composable
private fun SearchChip(
    title: String,
    icon: NimbraIcon,
    isSelected: Boolean,
    trailing: NimbraIcon?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val touches = remember { MutableInteractionSource() }
    Box(
        modifier
            .clickable(interactionSource = touches, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        ChipLabel(title, isSelected, Modifier.indication(touches, ripple()), icon = icon, trailing = trailing)
    }
}

@Composable
private fun SwitchChip(title: String, icon: NimbraIcon, isOn: Boolean, hint: String? = null, set: (Boolean) -> Unit) {
    SearchChip(
        title, icon, isOn, trailing = if (isOn) NimbraIcon.X else null,
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(isOn)
            if (hint != null) onClick(label = hint, action = null)
        },
    ) { set(!isOn) }
}

/** A chip whose short menu picks one of [choices]; it wears the one [chosen], else [shown]. */
@Composable
private fun <T> MenuChip(
    name: String,
    icon: NimbraIcon,
    chosen: String?,
    none: String,
    choices: List<T>,
    isChosen: (T) -> Boolean,
    title: @Composable (T) -> String,
    shown: String = name,
    pick: (T) -> Unit,
) {
    val colors = NimbraTheme.colors
    var isOpen by remember { mutableStateOf(false) }
    Box {
        SearchChip(
            chosen ?: shown, icon, isSelected = chosen != null, trailing = NimbraIcon.Down,
            modifier = Modifier.semantics {
                contentDescription = name
                stateDescription = chosen ?: none
                role = Role.DropdownList
            },
        ) { isOpen = true }
        DropdownMenu(isOpen, onDismissRequest = { isOpen = false }, containerColor = colors.surfaceRaised) {
            for (choice in choices) {
                val isOn = isChosen(choice)
                DropdownMenuItem(
                    text = { Text(title(choice), style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                    trailingIcon = if (isOn) ({ Icon(NimbraIcon.Check, size = 18.dp, tint = colors.accent) }) else null,
                    onClick = {
                        isOpen = false
                        pick(choice)
                    },
                    modifier = Modifier.semantics { selected = isOn },
                )
            }
        }
    }
}

// Words

@Composable
internal fun SearchFilters.Age.title(): String = stringResource(
    when (this) {
        SearchFilters.Age.Week -> R.string.search_last_7_days
        SearchFilters.Age.Month -> R.string.search_last_30_days
        SearchFilters.Age.Year -> R.string.search_last_12_months
    },
)

/** "From Ana", or the name alone for the mail in both directions. */
@Composable
internal fun SearchFilters.Who.title(): String = if (isAnyDirection) shown else stringResource(R.string.search_from, shown)

/** A search as one line: "invoice, From Ana, Has file". */
@Composable
internal fun RecentSearch.title(): String = listOfNotNull(
    words.trim().ifEmpty { null },
    filters.who?.title(),
    filters.age?.title(),
    if (filters.hasFile) stringResource(R.string.search_has_file) else null,
    if (filters.isUnread) stringResource(R.string.unread) else null,
    if (filters.anywhere) stringResource(R.string.trash_and_spam) else null,
).joinToString(", ")
