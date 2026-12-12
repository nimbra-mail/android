package com.riangle.nimbra.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.features.inbox.ChromeRow

/** Search's place, until it has its own screen: Back, the title, and what is coming. */
@Composable
fun SearchScreen(onBack: () -> Unit) {
    val colors = NimbraTheme.colors
    Column(Modifier.fillMaxSize().background(colors.bgList).statusBarsPadding()) {
        ChromeRow(
            modifier = Modifier.padding(top = 6.dp),
            leading = { GlassIconButton(NimbraIcon.Back, stringResource(R.string.back), onBack) },
            title = { NavTitle(stringResource(R.string.search)) },
        )
        Text(
            stringResource(R.string.search_coming),
            style = NimbraTextStyle.Subhead.style,
            color = colors.textTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 120.dp),
        )
    }
}
