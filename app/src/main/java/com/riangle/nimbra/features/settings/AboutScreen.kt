package com.riangle.nimbra.features.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.BuildConfig
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.color
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.coreVersion
import java.io.File

/** 08 · Settings · Backup and About (iOS: AboutView): the app and engine versions, the website, privacy and terms, then the settings backup. */
@Composable
fun AboutScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val engine = remember(model) { model.coreVersion() }
    val open: (String) -> Unit = { address ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }
    val scroll = rememberScrollState()
    // Debug builds can start at the end, for screenshots of Backup (`--es settingsAt bottom`).
    LaunchedEffect(scroll.maxValue) { if (SettingsPage.startsAtBottom && scroll.maxValue > 0) scroll.scrollTo(scroll.maxValue) }
    SettingsScreen(stringResource(R.string.settings_backup_and_about), SheetLeading.Back, onBack, scroll) {
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp).semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painterResource(R.mipmap.ic_launcher),
                contentDescription = null,
                modifier = Modifier.padding(bottom = 4.dp).size(88.dp).clip(RoundedCornerShape(19.766.dp)),
            )
            Text(stringResource(R.string.app_name), style = NimbraTextStyle.Title.style, color = colors.textPrimary)
            Text(
                stringResource(R.string.version_and_engine, BuildConfig.VERSION_NAME, engine),
                style = NimbraTextStyle.Footnote.style,
                color = colors.textTertiary,
            )
        }
        GroupCard {
            LinkRow(stringResource(R.string.visit_website), NimbraIcon.Link, "https://nimbra.me", open, value = "nimbra.me", divider = false)
            LinkRow(stringResource(R.string.privacy), NimbraIcon.Lock, "https://nimbra.me/privacy", open)
            LinkRow(stringResource(R.string.terms), NimbraIcon.File, "https://nimbra.me/terms", open)
        }
        BackupGroup(model, state)
        GroupFootnote(stringResource(R.string.settings_footnote))
    }
}

/**
 * A row that opens [address] in the browser, as iOS's `Link`: TalkBack reads it as a link
 * (its title carries the address), then the [value] it shows, if any.
 */
@Composable
private fun LinkRow(title: String, icon: NimbraIcon, address: String, open: (String) -> Unit, value: String? = null, divider: Boolean = true) {
    ListRow(
        title,
        icon = icon,
        divider = divider,
        onClick = { open(address) },
        modifier = Modifier.clearAndSetSemantics {
            text = buildAnnotatedString {
                withLink(LinkAnnotation.Url(address)) { append(title) }
                if (value != null) append(", $value")
            }
            onClick {
                open(address)
                true
            }
        },
    ) {
        if (value != null) ListRowValue(value)
        ListRowChevron()
    }
}
