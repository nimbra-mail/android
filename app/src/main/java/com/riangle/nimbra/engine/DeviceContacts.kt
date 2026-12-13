package com.riangle.nimbra.engine

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import androidx.core.content.ContextCompat
import com.riangle.nimbra.core.ContactEmail
import com.riangle.nimbra.core.SystemContact
import com.riangle.nimbra.model.ContactSource
import com.riangle.nimbra.model.ContactThumbnail
import com.riangle.nimbra.model.ContactsAccess
import com.riangle.nimbra.model.SystemContacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The phone's contacts (iOS: `DeviceContacts.swift`), read through `ContactsContract`. Access
 * is asked only when the person turns Contacts on in Settings: the system's prompt, shown by
 * the activity ([prompt]). Read off the main thread, every card with an address, its name,
 * organization and photo; nothing is written to the phone's contacts.
 */
class DeviceContacts private constructor(private val context: Context) : ContactSource {
    /** The system's prompt, while an activity is there to show it: `MainActivity` sets it. */
    @Volatile var prompt: (suspend () -> Boolean)? = null

    private val asked = context.getSharedPreferences("contacts", Context.MODE_PRIVATE)

    override fun status(): ContactsAccess = when {
        context.packageManager.resolveContentProvider(ContactsContract.AUTHORITY, 0) == null -> ContactsAccess.Unavailable
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED ->
            ContactsAccess.Authorized
        asked.getBoolean(PROMPTED, false) -> ContactsAccess.Denied
        else -> ContactsAccess.NotDetermined
    }

    override suspend fun requestAccess(): Boolean {
        val ask = prompt ?: return false
        asked.edit().putBoolean(PROMPTED, true).apply()
        return ask()
    }

    override suspend fun cards(myAddresses: Set<String>): List<SystemContact> = withContext(Dispatchers.IO) { read(myAddresses) }

    override fun watch(changed: () -> Unit): () -> Unit {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = changed()
        }
        val resolver = context.contentResolver
        return try {
            resolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
            ({ resolver.unregisterContentObserver(observer) })
        } catch (_: SecurityException) {
            {}
        }
    }

    /** What one card has gathered while its rows are read. */
    private class Gathered {
        var name = ""
        var given = ""
        var family = ""
        var nickname = ""
        var organization = ""
        val emails = mutableListOf<ContactEmail>()
    }

    /** Reads every card with an address, in one pass over the data rows, then their photos. */
    private fun read(myAddresses: Set<String>): List<SystemContact> {
        val resolver = context.contentResolver
        val resources = context.resources
        val gathered = LinkedHashMap<Long, Gathered>()
        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DISPLAY_NAME_PRIMARY,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA2,
            ContactsContract.Data.DATA3,
        )
        val kinds = listOf(Email.CONTENT_ITEM_TYPE, StructuredName.CONTENT_ITEM_TYPE, Nickname.CONTENT_ITEM_TYPE, Organization.CONTENT_ITEM_TYPE)
        val selection = "${ContactsContract.Data.MIMETYPE} IN (${kinds.joinToString(",") { "?" }})"
        val cursor = resolver.query(
            ContactsContract.Data.CONTENT_URI, projection, selection, kinds.toTypedArray(),
            "${ContactsContract.Data.CONTACT_ID}, ${ContactsContract.Data.IS_PRIMARY} DESC",
        ) ?: throw IllegalStateException("The contacts could not be read.")
        cursor.use {
            while (it.moveToNext()) {
                val id = it.getLong(0)
                val card = gathered.getOrPut(id) { Gathered() }
                card.name = it.getString(2).orEmpty()
                when (it.getString(1)) {
                    Email.CONTENT_ITEM_TYPE -> {
                        val address = it.getString(3) ?: continue
                        val type = if (it.isNull(4)) Email.TYPE_OTHER else it.getInt(4)
                        val label = Email.getTypeLabel(resources, type, it.getString(5)).toString()
                        card.emails += ContactEmail(address, label)
                    }
                    StructuredName.CONTENT_ITEM_TYPE -> {
                        // DATA2 is the given name and DATA3 the family name.
                        card.given = it.getString(4).orEmpty()
                        card.family = it.getString(5).orEmpty()
                    }
                    Nickname.CONTENT_ITEM_TYPE -> if (card.nickname.isEmpty()) card.nickname = it.getString(3).orEmpty()
                    Organization.CONTENT_ITEM_TYPE -> if (card.organization.isEmpty()) card.organization = it.getString(3).orEmpty()
                }
            }
        }
        val cards = mutableListOf<SystemContact>()
        var thumbnailBytes = 0
        for ((id, card) in gathered) {
            if (card.emails.isEmpty()) continue
            var thumbnail = photo(id)?.let(ContactThumbnail::prepared)
            if (thumbnail != null) {
                if (thumbnailBytes + thumbnail.size <= SystemContacts.MOST_THUMBNAIL_BYTES) thumbnailBytes += thumbnail.size else thumbnail = null
            }
            SystemContacts.card(
                identifier = id.toString(), name = card.name, given = card.given, family = card.family, nickname = card.nickname,
                organization = card.organization, emails = card.emails, thumbnail = thumbnail, myAddresses = myAddresses,
            )?.let { cards += it }
            if (cards.size >= SystemContacts.MOST_CARDS) break
        }
        return cards
    }

    /** A card's thumbnail photo, as the phone keeps it; null for none. */
    private fun photo(id: Long): ByteArray? = try {
        val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id)
        ContactsContract.Contacts.openContactPhotoInputStream(context.contentResolver, uri, false)?.use { it.readBytes() }
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val PROMPTED = "prompted"

        @Volatile private var live: DeviceContacts? = null

        /** The process's one, so the activity can give it the prompt. */
        fun live(context: Context): DeviceContacts = live ?: synchronized(this) {
            live ?: DeviceContacts(context.applicationContext).also { live = it }
        }
    }
}
