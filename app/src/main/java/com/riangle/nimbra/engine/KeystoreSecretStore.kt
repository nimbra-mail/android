package com.riangle.nimbra.engine

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.riangle.nimbra.core.SecretException
import com.riangle.nimbra.core.SecretStore
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Where the engine keeps every secret (refresh tokens, passwords, the store's key), as the
 * iOS app's Keychain store. Each item is sealed with AES-256-GCM under a key that lives in
 * the Android Keystore and never leaves it (hardware-backed where the device has it), and is
 * written to its own file in [folder], named by a hash of its service and account, in the
 * app's no-backup storage. Usable after the first unlock, so background work can read it;
 * never synced or backed up.
 *
 * `NotFound` is the only answer that means there is none; anything else is `Unavailable`,
 * never "signed out". Errors carry no secret, and nothing here logs.
 */
class KeystoreSecretStore(private val folder: File) : SecretStore {
    private val lock = Any()

    override fun get(service: String, account: String): ByteArray = synchronized(lock) {
        val file = fileFor(service, account)
        if (!file.isFile) throw SecretException.NotFound()
        val sealed = attempt("read") { file.readBytes() }
        if (sealed.size <= IV_BYTES) throw SecretException.Unavailable("A kept secret is damaged.")
        attempt("open") {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
            cipher.updateAAD(aad(service, account))
            cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        }
    }

    override fun set(service: String, account: String, secret: ByteArray) = synchronized(lock) {
        val sealed = attempt("seal") {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            // The Keystore picks a fresh IV for every item.
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(aad(service, account))
            val body = cipher.doFinal(secret)
            cipher.iv + body
        }
        val file = fileFor(service, account)
        attempt("write") {
            val part = File(folder, file.name + ".part")
            part.writeBytes(sealed)
            if (!part.renameTo(file)) {
                part.delete()
                error("rename failed")
            }
        }
    }

    override fun delete(service: String, account: String) = synchronized(lock) {
        val file = fileFor(service, account)
        if (!file.exists()) throw SecretException.NotFound()
        if (!file.delete()) throw SecretException.Unavailable("A kept secret couldn't be removed.")
    }

    /** The item's file: a hash of its name, so no address shows in a file name. */
    private fun fileFor(service: String, account: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(aad(service, account))
        return File(folder, digest.joinToString("") { "%02x".format(it) })
    }

    /** The item's name, bound into its seal so one item's file can't stand for another's. */
    private fun aad(service: String, account: String) = "$service\u0000$account".toByteArray(Charsets.UTF_8)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    /** Runs [work], turning any failure into `Unavailable` that names only the step. */
    private inline fun <T> attempt(step: String, work: () -> T): T = try {
        work()
    } catch (error: SecretException) {
        throw error
    } catch (_: Exception) {
        throw SecretException.Unavailable("The secret store couldn't $step an item.")
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "com.riangle.nimbra.secrets"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/**
 * The app's one [KeystoreSecretStore]: the engine's and push's secrets go through the same
 * instance, so its lock covers them all and the Keystore key is only ever made once.
 */
object AppSecrets {
    @Volatile private var store: KeystoreSecretStore? = null

    /** Disk: call it off the main thread. */
    fun of(context: android.content.Context): KeystoreSecretStore = store ?: synchronized(this) {
        store ?: KeystoreSecretStore(EngineFolders.of(context.applicationContext).secrets).also { store = it }
    }
}
