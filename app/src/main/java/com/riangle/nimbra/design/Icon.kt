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
    Alert(R.drawable.ic_alert),
    Archive(R.drawable.ic_archive),
    Back(R.drawable.ic_back),
    Ban(R.drawable.ic_ban),
    Bell(R.drawable.ic_bell),
    BellOff(R.drawable.ic_bell_off),
    Bold(R.drawable.ic_bold),
    BookOpen(R.drawable.ic_book_open),
    Briefcase(R.drawable.ic_briefcase),
    Brush(R.drawable.ic_brush),
    Bullets(R.drawable.ic_bullets),
    Calendar(R.drawable.ic_calendar),
    Check(R.drawable.ic_check),
    Clip(R.drawable.ic_clip),
    Clipboard(R.drawable.ic_clipboard),
    Clock(R.drawable.ic_clock),
    ClockArrowUp(R.drawable.ic_clock_arrow_up),
    Code(R.drawable.ic_code),
    Compose(R.drawable.ic_compose),
    Copy(R.drawable.ic_copy),
    Crescent(R.drawable.ic_crescent),
    Done(R.drawable.ic_done),
    Down(R.drawable.ic_down),
    Download(R.drawable.ic_download),
    Draft(R.drawable.ic_draft),
    Eye(R.drawable.ic_eye),
    EyeOff(R.drawable.ic_eye_off),
    File(R.drawable.ic_file),
    FilePlus(R.drawable.ic_file_plus),
    FileText(R.drawable.ic_file_text),
    Folder(R.drawable.ic_folder),
    Forward(R.drawable.ic_forward),
    Heart(R.drawable.ic_heart),
    House(R.drawable.ic_house),
    Image(R.drawable.ic_image),
    Inbox(R.drawable.ic_inbox),
    Italic(R.drawable.ic_italic),
    Info(R.drawable.ic_info),
    Key(R.drawable.ic_key),
    Layers(R.drawable.ic_layers),
    Link(R.drawable.ic_link),
    List(R.drawable.ic_list),
    Loader(R.drawable.ic_loader),
    Lock(R.drawable.ic_lock),
    LockOpen(R.drawable.ic_lock_open),
    Mail(R.drawable.ic_mail),
    MailDot(R.drawable.ic_mail_dot),
    MailOpen(R.drawable.ic_mail_open),
    Moon(R.drawable.ic_moon),
    More(R.drawable.ic_more),
    News(R.drawable.ic_news),
    Palette(R.drawable.ic_palette),
    Next(R.drawable.ic_next),
    Pen(R.drawable.ic_pen),
    Pencil(R.drawable.ic_pencil),
    Phone(R.drawable.ic_phone),
    Plus(R.drawable.ic_plus),
    Quote(R.drawable.ic_quote),
    Reload(R.drawable.ic_reload),
    Reply(R.drawable.ic_reply),
    ReplyAll(R.drawable.ic_reply_all),
    Rocket(R.drawable.ic_rocket),
    Search(R.drawable.ic_search),
    Power(R.drawable.ic_power),
    Send(R.drawable.ic_send),
    Settings(R.drawable.ic_settings),
    Shield(R.drawable.ic_shield),
    ShieldAlert(R.drawable.ic_shield_alert),
    ShieldCheck(R.drawable.ic_shield_check),
    ShieldX(R.drawable.ic_shield_x),
    Sidebar(R.drawable.ic_sidebar),
    Sort(R.drawable.ic_sort),
    Sparkles(R.drawable.ic_sparkles),
    Star(R.drawable.ic_star),
    StarMinus(R.drawable.ic_star_minus),
    Sun(R.drawable.ic_sun),
    Tag(R.drawable.ic_tag),
    Trash(R.drawable.ic_trash),
    Underline(R.drawable.ic_underline),
    Type(R.drawable.ic_type),
    Undo(R.drawable.ic_undo),
    Up(R.drawable.ic_up),
    UpDown(R.drawable.ic_updown),
    Upload(R.drawable.ic_upload),
    User(R.drawable.ic_user),
    Users(R.drawable.ic_users),
    Zap(R.drawable.ic_zap),
    WifiOff(R.drawable.ic_wifi_off),
    X(R.drawable.ic_x),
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
