package com.riangle.nimbra.features.blocking

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Avatar
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider

/**
 * A blocked sender (the kit's Account Row, iOS: BlockedSenderRow): their avatar and address,
 * and Unblock. The engine keeps the address only, so the address is the row's name.
 */
@Composable
fun BlockedSenderRow(address: String, divider: Boolean, unblock: () -> Unit) {
    val colors = NimbraTheme.colors
    val label = stringResource(R.string.unblock_address, address)
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 63.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Avatar(name = "", address = address, size = 28.dp)
            Text(
                address,
                style = NimbraTextStyle.Body.style,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.unblock),
                style = NimbraTextStyle.Subhead.style,
                color = colors.accent,
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClick = unblock)
                    .semantics { contentDescription = label }
                    .padding(vertical = 12.dp),
            )
        }
        if (divider) RowDivider()
    }
}
