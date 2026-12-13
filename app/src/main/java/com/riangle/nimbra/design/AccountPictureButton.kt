package com.riangle.nimbra.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind

/**
 * 08 · Settings · Account's picture: the account's round avatar (64 dp), which opens the photo
 * picker to choose a picture (kept on this phone, never sent anywhere), with a 24 dp badge at
 * its corner, its 2 dp ring the sheet's own color: × to remove a chosen picture, else the
 * provider's logo. The system's photo picker asks for no access to the photos.
 */
@Composable
fun AccountPictureButton(account: Account, isChosen: Boolean, enabled: Boolean, onChoose: () -> Unit, onRemove: () -> Unit) {
    val colors = NimbraTheme.colors
    val choose = stringResource(R.string.choose_a_picture)
    Box {
        AccountAvatar(
            account,
            Modifier
                .clip(CircleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onChoose)
                .semantics { contentDescription = choose },
            size = 64.dp,
        )
        val badge = Modifier
            .align(Alignment.BottomEnd)
            .offset(4.dp, 4.dp)
            .size(24.dp)
            .background(colors.surfaceRaised, CircleShape)
            .background(colors.surfaceHover, CircleShape)
            .border(2.dp, colors.surfaceRaised, CircleShape)
        when {
            isChosen -> {
                val remove = stringResource(R.string.remove_picture)
                Box(
                    badge
                        .clip(CircleShape)
                        .clickable(enabled = enabled, role = Role.Button, onClick = onRemove)
                        .semantics { contentDescription = remove },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(NimbraIcon.X, size = 12.dp)
                }
            }
            account.kind == AccountKind.GMAIL -> Box(badge.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(14.dp))
            }
            account.kind == AccountKind.MICROSOFT -> Box(badge.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                MicrosoftLogo(14.dp)
            }
        }
    }
}
