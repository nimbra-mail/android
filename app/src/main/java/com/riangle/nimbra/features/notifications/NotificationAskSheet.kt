package com.riangle.nimbra.features.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Brand
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import kotlinx.coroutines.launch

/**
 * 16 · Notifications · Ask (iOS: `NotificationAskSheet`): shown at the first new mail, before
 * the system's prompt. The bell in the brand gradient, "Know when mail arrives", what the
 * notifications are, Turn on notifications and Not now; a sheet from the bottom as tall as
 * what it says. Dismissing it is Not now.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationAskSheet(onTurnOn: () -> Unit, onNotNow: () -> Unit) {
    val colors = NimbraTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: (() -> Unit) -> Unit = { then -> scope.launch { sheet.hide() }.invokeOnCompletion { then() } }
    ModalBottomSheet(
        onDismissRequest = onNotNow,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textFaint) },
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.padding(bottom = 2.dp).size(64.dp).clip(CircleShape).background(Brand.button),
                contentAlignment = Alignment.Center,
            ) {
                Icon(NimbraIcon.Bell, contentDescription = null, size = 28.dp, tint = colors.onAccent)
            }
            val title = stringResource(R.string.notifications_ask_title)
            val words = stringResource(R.string.notifications_ask_title_words)
            Text(
                text = buildAnnotatedString {
                    val at = title.indexOf(words)
                    if (at < 0) {
                        append(title)
                    } else {
                        append(title.substring(0, at))
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(words) }
                        append(title.substring(at + words.length))
                    }
                },
                style = NimbraTextStyle.Title.style,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.notifications_ask_body),
                style = NimbraTextStyle.Subhead.style,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            PrimaryButton(stringResource(R.string.turn_on_notifications), onClick = { close(onTurnOn) })
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button) { close(onNotNow) },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.not_now), style = NimbraTextStyle.BodyMedium.style, color = colors.textSecondary)
            }
        }
    }
}
