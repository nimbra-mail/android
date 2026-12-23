package com.riangle.nimbra.features.settings

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import com.riangle.nimbra.model.KEY_FILE_LIMIT
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A key or certificate picked to import: its name and what it holds, in memory only and wiped
 * once it is done with ([wipe]). Not a data class, so nothing prints what it holds.
 */
internal class PickedKeyFile(val name: String, val bytes: ByteArray) {
    fun wipe() = bytes.fill(0)
}

/** The stream's bytes, or null past [limit]: a file this large is no key, and is not read to its end. */
internal fun readKeyFile(input: InputStream, limit: Int = KEY_FILE_LIMIT): ByteArray? {
    val buffer = ByteArray(limit + 1)
    var size = 0
    try {
        while (size < buffer.size) {
            val read = input.read(buffer, size, buffer.size - size)
            if (read < 0) break
            size += read
        }
        return if (size > limit) null else buffer.copyOf(size)
    } finally {
        buffer.fill(0)
    }
}

/** Reads the document the person picked; null when it cannot be, or is too large. */
internal suspend fun pickedKeyFile(context: Context, uri: Uri): PickedKeyFile? = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    try {
        val bytes = resolver.openInputStream(uri)?.use(::readKeyFile) ?: return@withContext null
        PickedKeyFile(resolver.displayName(uri) ?: uri.lastPathSegment.orEmpty(), bytes)
    } catch (_: Exception) {
        null
    }
}

/** An OpenPGP key on the clipboard, read only as Paste is tapped; null when there is none. The clipboard is left as it is. */
internal fun keyOnClipboard(context: Context, name: String): PickedKeyFile? {
    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip ?: return null
    val text = if (clip.itemCount > 0) clip.getItemAt(0).text ?: return null else return null
    return if (isArmoredKey(text)) PickedKeyFile(name, text.toString().toByteArray()) else null
}

/** Whether pasted text holds an OpenPGP key, and no more than one file's worth. */
internal fun isArmoredKey(text: CharSequence): Boolean =
    text.length <= KEY_FILE_LIMIT && (text.contains("-----BEGIN PGP PRIVATE KEY BLOCK-----") || text.contains("-----BEGIN PGP PUBLIC KEY BLOCK-----"))
