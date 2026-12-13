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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.BuildConfig
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.coreVersion

/** 08 · Settings · About (iOS: AboutView): the app and engine versions, the website, privacy and terms. */
@Composable
fun AboutScreen(model: AppModel, onBack: () -> Unit) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val engine = remember(model) { model.coreVersion() }
    val open: (String) -> Unit = { address ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }
    SettingsScreen(stringResource(R.string.about), SheetLeading.Back, onBack) {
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
            ListRow(stringResource(R.string.visit_website), icon = NimbraIcon.Link, divider = false, role = Role.Button, onClick = { open("https://nimbra.me") }) {
                ListRowValue("nimbra.me")
                ListRowChevron()
            }
            ListRow(stringResource(R.string.privacy), icon = NimbraIcon.Lock, onClick = { open("https://nimbra.me/privacy") }) { ListRowChevron() }
            ListRow(stringResource(R.string.terms), icon = NimbraIcon.File, onClick = { open("https://nimbra.me/terms") }) { ListRowChevron() }
        }
    }
}
