package com.riangle.nimbra.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.MailHeld
import com.riangle.nimbra.core.SenderPictureRequest
import kotlin.math.ceil
import kotlin.math.max

/**
 * Whose picture to show and at what size: the address, how far its mail was vouched for,
 * whether it is the account's own copy of what the user wrote, and the pixels it is drawn at.
 * The same address with another authenticity is another picture, so a forged message never
 * shows the face of the real sender's mail.
 */
data class SenderPictureKey(
    val address: String,
    val authenticity: Authenticity,
    val pixels: UInt,
    /** Sent, Drafts, or a message whose `ownCopy` is true: the user's own picture with no check. */
    val ownCopy: Boolean = false,
) {
    /** How the mail is held, as `ownPicture` asks. */
    val held: MailHeld get() = if (ownCopy) MailHeld.OwnCopy else MailHeld.Received(authenticity)

    val request: SenderPictureRequest get() = SenderPictureRequest(address, authenticity, pixels)

    companion object {
        /** The sizes the engine keeps pictures at. */
        val buckets: List<UInt> = listOf(32u, 64u, 128u, 256u, 512u)

        /** Null for someone with no address. [points] at [scale] (the screen's density). */
        fun of(address: String, authenticity: Authenticity, ownCopy: Boolean = false, points: Float, scale: Float): SenderPictureKey? {
            val trimmed = address.trim().lowercase()
            if ('@' !in trimmed) return null
            return SenderPictureKey(trimmed, authenticity, pixels(points, scale), ownCopy)
        }

        /** The smallest kept size that covers [points] on a screen of [scale], at most the largest. */
        fun pixels(points: Float, scale: Float): UInt {
            val needed = ceil(points * max(scale, 1f))
            return buckets.firstOrNull { it.toFloat() >= needed } ?: buckets.last()
        }
    }
}

/**
 * One avatar's picture, as [SenderPictures] finds it. Each `SenderAvatar` owns one and reads
 * only it, so a picture arriving redraws the avatars that show it and no other.
 */
class SenderPictureSlot {
    /** The picture, decoded at its size; null while there is none (the initials show). */
    var image: ImageBitmap? by mutableStateOf(null)
}
