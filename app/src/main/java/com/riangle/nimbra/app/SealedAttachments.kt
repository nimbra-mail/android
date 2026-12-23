package com.riangle.nimbra.app

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import android.webkit.MimeTypeMap
import com.riangle.nimbra.BuildConfig
import com.riangle.nimbra.model.HandedFile
import com.riangle.nimbra.model.SealedFiles
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Serves an encrypted message's attachment to the app it is opened in or shared with, from
 * memory ([SealedFiles]): read only, and only to an app granted that one address, as the
 * FileProvider does for the others. It is not exported, and nothing is written anywhere.
 */
class SealedAttachments : ContentProvider() {
    override fun onCreate(): Boolean = true

    private fun file(uri: Uri): HandedFile.InMemory? = uri.pathSegments.firstOrNull()?.let(SealedFiles::of)

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only.")
        val bytes = file(uri)?.bytes ?: throw FileNotFoundException("No longer kept.")
        val storage = context?.getSystemService(StorageManager::class.java) ?: throw FileNotFoundException("No storage.")
        return try {
            storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, Reader(bytes), handler)
        } catch (_: IOException) {
            throw FileNotFoundException("Could not be opened.")
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val columns = (projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            .filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        val cursor = MatrixCursor(columns.toTypedArray(), 1)
        file(uri)?.let { file -> cursor.addRow(columns.map { if (it == OpenableColumns.SIZE) file.bytes.size.toLong() else file.name }) }
        return cursor
    }

    override fun getType(uri: Uri): String {
        val ending = file(uri)?.name?.substringAfterLast('.', "").orEmpty().lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ending) ?: "application/octet-stream"
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    /** The file as the other app reads it, from wherever it likes in it. */
    private class Reader(private val bytes: ByteArray) : ProxyFileDescriptorCallback() {
        override fun onGetSize(): Long = bytes.size.toLong()

        override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
            if (offset < 0) throw ErrnoException("read", OsConstants.EINVAL)
            if (offset >= bytes.size) return 0
            val count = minOf(size, bytes.size - offset.toInt())
            bytes.copyInto(data, 0, offset.toInt(), offset.toInt() + count)
            return count
        }

        override fun onRelease() = Unit
    }

    companion object {
        private val handler: Handler by lazy { Handler(HandlerThread("sealed-attachments").apply { start() }.looper) }

        fun uri(file: HandedFile.InMemory): Uri =
            Uri.Builder().scheme("content").authority("${BuildConfig.APPLICATION_ID}.sealed").appendPath(file.id).appendPath(file.name).build()
    }
}
