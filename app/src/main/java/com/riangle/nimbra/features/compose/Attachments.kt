package com.riangle.nimbra.features.compose

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.riangle.nimbra.model.ATTACHMENT_LIMIT
import com.riangle.nimbra.model.Composer
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Files picked for a message, read off the main thread: photos from the system's photo picker
 * (HEIC as JPEG, so anyone can open them) and files from the system's document picker. Only what
 * the person picked is read, by the grant the picker gave. (iOS: Attachments.swift.)
 *
 * A file is read up to just past the 25 MB the message can carry, so one too large is refused
 * by the composer without filling the memory.
 */
object Attachments {
    suspend fun photos(resolver: ContentResolver, uris: List<Uri>, photo: String): List<Composer.File> = withContext(Dispatchers.IO) {
        uris.mapIndexedNotNull { index, uri ->
            runCatching {
                var mime = resolver.getType(uri)?.lowercase()
                var bytes = read(resolver, uri) ?: return@runCatching null
                val extension = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                if (mime == null || mime == "image/heic" || mime == "image/heif" || extension == null) {
                    bytes = jpeg(resolver, uri) ?: return@runCatching null
                    mime = "image/jpeg"
                }
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg"
                val name = if (uris.size == 1) "$photo.$ext" else "$photo-${index + 1}.$ext"
                Composer.File(name, mime, bytes)
            }.getOrNull()
        }
    }

    suspend fun files(resolver: ContentResolver, uris: List<Uri>): List<Composer.File> = withContext(Dispatchers.IO) {
        uris.mapNotNull { uri ->
            runCatching {
                val name = displayName(resolver, uri) ?: uri.lastPathSegment ?: return@runCatching null
                val bytes = read(resolver, uri) ?: return@runCatching null
                val mime = resolver.getType(uri)
                    ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                    ?: "application/octet-stream"
                Composer.File(name, mime, bytes)
            }.getOrNull()
        }
    }

    private fun displayName(resolver: ContentResolver, uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    /** The file's bytes, at most one past the limit. */
    private fun read(resolver: ContentResolver, uri: Uri): ByteArray? =
        resolver.openInputStream(uri)?.use { readUpTo(it, ATTACHMENT_LIMIT + 1) }

    private fun readUpTo(input: InputStream, limit: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (total < limit) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), limit - total).toInt())
            if (read < 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    /** A picture as JPEG, for one in a format not everyone can open. */
    private fun jpeg(resolver: ContentResolver, uri: Uri): ByteArray? {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri))
        return ByteArrayOutputStream().use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) return null
            out.toByteArray()
        }
    }
}
