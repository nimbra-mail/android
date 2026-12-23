package com.riangle.nimbra.background

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.Settings
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.core.net.toUri
import com.riangle.nimbra.R

/**
 * The sounds a notification can play (Settings › Notifications › Notification sound, iOS:
 * `NotificationSoundOption`), each the file in `res/raw` it plays, converted from the iOS
 * app's. Android fixes a channel's sound once it is made, so each sound has a channel of its
 * own ([channel]): Nimbra's chime keeps the channel new mail always had, so its settings stay.
 */
enum class NotificationSound(
    /** As kept on this phone and in the backup: a file format, so never renamed. */
    val saved: String,
    @StringRes val label: Int,
    /** The file it plays; null for the system's notification sound. */
    @RawRes val file: Int?,
    /** Its new mail channel. */
    val channel: String,
) {
    /** Nimbra's chime, the Mac's (iOS's mail.caf). */
    NimbraChime("mail", R.string.sound_nimbra_chime, R.raw.mail, "new_mail"),
    Bell("bell", R.string.sound_classic_bell, R.raw.bell, "new_mail_bell"),
    Ping("ping", R.string.sound_gentle_ping, R.raw.ping, "new_mail_ping"),
    Chord("chord", R.string.sound_subtle_chord, R.raw.chord, "new_mail_chord"),
    /** The phone's own notification sound. */
    SystemDefault("default", R.string.sound_system, null, "new_mail_system"),
    ;

    /** What it plays, as the channel and the preview are given it. */
    fun uri(context: Context): Uri = file?.let { "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/$it".toUri() }
        ?: Settings.System.DEFAULT_NOTIFICATION_URI

    companion object {
        /** The sound kept as [saved]; Nimbra's chime when none is, or it is not one of them. */
        fun of(saved: String?): NotificationSound = entries.firstOrNull { it.saved == saved } ?: NimbraChime

        /** The sound saved as [saved], or null when it is none of them (a backup's unknown value). */
        fun known(saved: String?): NotificationSound? = entries.firstOrNull { it.saved == saved }
    }
}
