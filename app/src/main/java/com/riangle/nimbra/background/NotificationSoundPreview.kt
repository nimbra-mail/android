package com.riangle.nimbra.background

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager

/**
 * Plays a notification sound once, as Settings picks it (iOS: `NotificationSoundPreview`), at
 * the notification volume. A sound picked while another plays stops that one first.
 */
object NotificationSoundPreview {
    /** The one playing: kept, so it is not freed before it ends, and stopped by the next. */
    private var playing: Ringtone? = null

    fun play(context: Context, sound: NotificationSound) {
        playing?.stop()
        playing = RingtoneManager.getRingtone(context.applicationContext, sound.uri(context))?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            play()
        }
    }
}
