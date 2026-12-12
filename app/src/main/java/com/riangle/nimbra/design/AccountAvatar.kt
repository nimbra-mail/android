package com.riangle.nimbra.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.model.ownerName

/**
 * An account's avatar: the initials of whoever it belongs to on their tone (the profile
 * photo comes with account pictures). Decorative, as [Avatar].
 */
@Composable
fun AccountAvatar(account: Account?, modifier: Modifier = Modifier, size: Dp = 28.dp, initialsSize: Float? = null) {
    Avatar(
        name = account?.ownerName.orEmpty(),
        address = account?.email.orEmpty(),
        modifier = modifier,
        size = size,
        initialsSize = initialsSize,
    )
}
