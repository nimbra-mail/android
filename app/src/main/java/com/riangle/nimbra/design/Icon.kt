package com.riangle.nimbra.design

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R

/**
 * The Figma kit's Lucide glyphs (the `Icon` set), vector drawables made by
 * `scripts/import-icons.py` from the iOS app's SVGs. Never a Material icon in their place.
 */
enum class NimbraIcon(@DrawableRes val drawable: Int) {
    Activity(R.drawable.ic_activity),
    Archive(R.drawable.ic_archive),
    Back(R.drawable.ic_back),
    Ban(R.drawable.ic_ban),
    Bell(R.drawable.ic_bell),
    Check(R.drawable.ic_check),
    Clip(R.drawable.ic_clip),
    Clock(R.drawable.ic_clock),
    Compose(R.drawable.ic_compose),
    Done(R.drawable.ic_done),
    Draft(R.drawable.ic_draft),
    Forward(R.drawable.ic_forward),
    Inbox(R.drawable.ic_inbox),
    Mail(R.drawable.ic_mail),
    More(R.drawable.ic_more),
    News(R.drawable.ic_news),
    Plus(R.drawable.ic_plus),
    Reply(R.drawable.ic_reply),
    Search(R.drawable.ic_search),
    Send(R.drawable.ic_send),
    Settings(R.drawable.ic_settings),
    Sidebar(R.drawable.ic_sidebar),
    Star(R.drawable.ic_star),
    Sun(R.drawable.ic_sun),
    Tag(R.drawable.ic_tag),
    Trash(R.drawable.ic_trash),
    Users(R.drawable.ic_users),
}

/** A glyph in [tint] (the text color it stands beside), decorative unless labelled. */
@Composable
fun Icon(
    icon: NimbraIcon,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = NimbraTheme.colors.textPrimary,
    contentDescription: String? = null,
) {
    androidx.compose.material3.Icon(
        painter = painterResource(icon.drawable),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}
