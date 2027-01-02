package com.riangle.nimbra.model

import android.content.Context
import com.riangle.nimbra.core.SecretException
import com.riangle.nimbra.core.SecretStore
import com.riangle.nimbra.engine.AppSecrets
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * A short list Search keeps on this phone: the recent searches, the mail read last (iOS:
 * KeptList.swift). They say who and what someone looks for, so one file each in the app's
 * no-backup storage, sealed with AES-256-GCM under a key of its own among the app's secrets
 * (itself sealed by the Android Keystore), gone with its key once the list is empty. Nothing
 * here logs.
 */
class KeptList<T>(
    private val name: String,
    item: KSerializer<T>,
    private val folder: () -> File,
    private val secrets: () -> SecretStore,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val list = ListSerializer(item)
    private val file get() = File(folder(), "$name.list")
    private val part get() = File(folder(), "$name.part")

    /** What was kept, newest first; none when it cannot be read. Disk, Keystore. */
    suspend fun load(): List<T> = withContext(dispatcher) {
        try {
            val sealed = file.takeIf { it.exists() }?.readBytes() ?: return@withContext emptyList()
            val cipher = cipher(Cipher.DECRYPT_MODE, secrets().get(SERVICE, name), GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
            json.decodeFromString(list, String(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)))
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Writes [items] over what was kept; none removes the file and its key. When it cannot be
     * written nothing is kept: what was there may name an account just removed. Disk, Keystore.
     */
    suspend fun save(items: List<T>): Unit = withContext(dispatcher) {
        if (items.isEmpty()) {
            part.delete()
            if (!file.exists()) return@withContext
            file.delete()
            try {
                secrets().delete(SERVICE, name)
            } catch (_: SecretException) {
                // There was none, or it opens nothing any more.
            }
            return@withContext
        }
        try {
            val iv = ByteArray(IV_BYTES).also(SecureRandom()::nextBytes)
            val sealed = cipher(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv)).doFinal(json.encodeToString(list, items).toByteArray())
            file.parentFile?.mkdirs()
            part.writeBytes(iv + sealed)
            check(part.renameTo(file))
        } catch (_: Exception) {
            // Not kept: a convenience, never worth an alert.
            part.delete()
            file.delete()
        }
    }

    private fun cipher(mode: Int, key: ByteArray, spec: GCMParameterSpec): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), spec)
        updateAAD(name.toByteArray())
    }

    private fun key(): ByteArray = try {
        secrets().get(SERVICE, name)
    } catch (_: SecretException.NotFound) {
        ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes).also { secrets().set(SERVICE, name, it) }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val SERVICE = "nimbra-search"
        const val KEY_BYTES = 32
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/** Search's two lists. */
class SearchLists(val searches: KeptList<RecentSearch>, val read: KeptList<ReadMail>) {
    companion object {
        /** The app's. Disk only once they are used. */
        fun live(context: Context): SearchLists {
            val app = context.applicationContext
            return of({ File(app.noBackupFilesDir, "search") }, { AppSecrets.of(app) })
        }

        internal fun of(folder: () -> File, secrets: () -> SecretStore, dispatcher: CoroutineDispatcher = Dispatchers.IO) = SearchLists(
            KeptList("searches", RecentSearch.serializer(), folder, secrets, dispatcher),
            KeptList("read", ReadMail.serializer(), folder, secrets, dispatcher),
        )
    }
}
