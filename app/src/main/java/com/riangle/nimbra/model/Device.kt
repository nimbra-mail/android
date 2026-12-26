package com.riangle.nimbra.model

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.riangle.nimbra.engine.DeviceContacts
import androidx.compose.ui.graphics.ImageBitmap
import com.riangle.nimbra.core.AvatarSource
import com.riangle.nimbra.core.BackupReview

/**
 * What the model takes from the phone itself: what Settings keeps on it, its contacts, and
 * its image decoders. In memory, with no contacts and nothing decoded, for tests and
 * previews.
 */
class Device(
    val settings: DeviceSettings = DeviceSettings(),
    val contacts: ContactSource = ContactSource.None,
    val images: Images = Images.None,
    /** What the person calls this phone: the computer that sent it settings says it by this name. */
    val name: String = "Android",
) {
    companion object {
        /** The phone's; the demo's contacts are its own cards ([SampleContactSource]). */
        fun live(context: Context, demo: Boolean = false) = Device(
            settings = DeviceSettings.live(context, demo),
            contacts = if (demo) SampleContactSource() else DeviceContacts.live(context),
            images = AvatarImage.Live,
            name = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.ifBlank { null } ?: Build.MODEL,
        )
    }
}

/** Settings' own state: the sources of senders' pictures, Anonymous usage counts, and Clear under way. */
data class SettingsState(
    /** Where senders' pictures come from, in the order they are tried (Profile Pictures); empty until read. */
    val avatarSources: List<AvatarSource> = emptyList(),
    /** Settings › Privacy & Security › Anonymous usage counts. */
    val usageCounts: Boolean = true,
    /** Clear mail kept on this phone is under way. */
    val isClearingKeptMail: Boolean = false,
    /** What each account takes on this phone, in bytes (Settings › an account › Storage). */
    val accountStorage: Map<String, ULong> = emptyMap(),
    /** Accounts whose kept mail is being cleared. */
    val clearingAccounts: Set<String> = emptySet(),
    /** A settings backup is being made, read or imported (Settings › Backup). */
    val isBackingUp: Boolean = false,
    /** What the last import from a computer did, for Settings › Backup to say; null once said. */
    val broughtIn: BackupReview? = null,
)

/** The accounts' pictures (iOS: `accountPhotos`, `chosenPictures`, `photosNotAllowed`, `isChangingPicture`). */
data class AccountPictures(
    /** Each account's picture as the engine keeps it, decoded once. */
    val photos: Map<String, ImageBitmap> = emptyMap(),
    /** The accounts whose picture the user chose (× removes it). */
    val chosen: Set<String> = emptySet(),
    /** Microsoft accounts signed in before Nimbra asked for the photo: signing in again shares it. */
    val notAllowed: Set<String> = emptySet(),
    /** A picture is being chosen or removed. */
    val isChanging: Boolean = false,
)
