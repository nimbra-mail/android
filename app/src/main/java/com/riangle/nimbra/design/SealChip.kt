package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.model.SealTone

/** The tone's glyph: a check only ever on what is verified. */
val SealTone.icon: NimbraIcon
    get() = when (this) {
        SealTone.Verified -> NimbraIcon.ShieldCheck
        SealTone.Encrypted, SealTone.Accent -> NimbraIcon.Lock
        SealTone.Warning -> NimbraIcon.ShieldAlert
        SealTone.Danger -> NimbraIcon.ShieldX
        SealTone.Neutral -> NimbraIcon.Shield
    }

val SealTone.color: Color
    @Composable @ReadOnlyComposable
    get() = with(NimbraTheme.colors) {
        when (this@color) {
            SealTone.Verified -> accentMint
            SealTone.Encrypted -> accentSky
            SealTone.Warning -> accentAmber
            SealTone.Danger -> accentRose
            SealTone.Accent -> accent
            SealTone.Neutral -> textSecondary
        }
    }

/** The tone behind the glyph and words. */
val SealTone.fill: Color
    @Composable @ReadOnlyComposable
    get() = color.copy(alpha = if (this == SealTone.Neutral) 0.10f else 0.14f)

/**
 * The kit's iOS/Seal: what a message's protection came to, a key's trust, or what a message
 * being written asks for. Its words always say it, never the colour alone. With [onClick] it is
 * a button ([hint] says what it does).
 */
@Composable
fun SealChip(text: String, tone: SealTone, modifier: Modifier = Modifier, icon: NimbraIcon = tone.icon, hint: String? = null, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(12.dp)
    val color = tone.color
    Row(
        modifier
            .clip(shape)
            .background(tone.fill, shape)
            .then(
                if (onClick == null) {
                    Modifier
                } else {
                    Modifier.clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) {
                        if (hint != null) onClick(label = hint) { onClick(); true }
                    }
                },
            )
            .padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 14.dp, tint = color)
        Text(text, style = NimbraTextStyle.Caption.style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
