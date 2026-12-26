package com.riangle.nimbra.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R

/** What a sheet's leading button does: back a step, or close the sheet. */
enum class SheetLeading(val icon: NimbraIcon) {
    Back(NimbraIcon.Back),
    Close(NimbraIcon.X),
}

/**
 * The kit's Nav Bar for a sheet: a glass button on the leading side (back or close), the
 * title centered in Headline ([subtitle] under it, the account say), and room on the trailing
 * side so it stays centered.
 */
@Composable
fun SheetNavBar(title: String, leading: SheetLeading, onLeading: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = stringResource(if (leading == SheetLeading.Back) R.string.back else R.string.close)
        GlassIconButton(leading.icon, label, onLeading)
        if (subtitle != null) NavTitle(title, Modifier.weight(1f), subtitle) else Text(
            title,
            style = NimbraTextStyle.Headline.style,
            color = NimbraTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Spacer(Modifier.size(44.dp))
    }
}
