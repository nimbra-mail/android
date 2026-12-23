package com.riangle.nimbra.background

import android.content.Context
import android.content.SharedPreferences
import com.riangle.nimbra.BuildConfig
import com.riangle.nimbra.core.PushProvider
import com.riangle.nimbra.core.PushRegistration
import com.riangle.nimbra.core.PushServer
import com.riangle.nimbra.core.SecretException
import com.riangle.nimbra.core.SecretStore
import com.riangle.nimbra.engine.AppSecrets
import com.riangle.nimbra.engine.PushDeviceRegistration
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Push's settings for this build (iOS: `PushConfig`): Nimbra's push server, and Gmail's
 * Pub/Sub topic from local.properties (`nimbra.gmailTopic`, not a secret). Without a topic
 * Gmail accounts are not pushed and stay on the background check.
 */
object PushConfig {
    const val SERVER_URL = "https://push.nimbra.me"

    /** The device is registered again at least this often (the server allows 30 registrations a day, accounts included). */
    const val DEVICE_INTERVAL_MS = 24 * 3_600_000L

    /**
     * The registrations (the device's and the accounts') this phone asks for in a day, at most:
     * under the server's 30, so a run of failures never locks the phone out of the next ones.
     */
    const val DAILY_REGISTRATIONS = 24

    /** A registration the server or the provider refused is tried again after this long, not at every sync. */
    const val RETRY_MS = 3_600_000L

    /** An account's push is renewed once less than this is left of it (Gmail's watch and Graph's subscription last about a week). */
    const val RENEW_WINDOW_MS = 3 * 24 * 3_600_000L

    val gmailTopic: String? = BuildConfig.GMAIL_TOPIC.takeIf { it.isNotEmpty() }

    /**
     * Whether this build can push: Firebase is set up (local.properties or google-services.json).
     * Otherwise every account stays on the background check, as IMAP accounts always do, and
     * sign-in asks for nothing push needs.
     */
    val available: Boolean get() = PushTokens.isSetUp
}

/**
 * What push needs beside the model (iOS: AppModel's `pushStore` and `remoteRegistrar`): what
 * is kept, where the FCM token comes from, how the device is told to the server, and one sync
 * at a time in the process.
 */
class PushUpkeep(
    val store: PushStore,
    val tokens: PushTokens,
    val registrar: PushDeviceRegistrar = PushDeviceRegistrar.Engine,
    val gmailTopic: String? = PushConfig.gmailTopic,
) {
    val syncing = Mutex()

    /** Accounts signed in before Nimbra asked for push: on the background check until signed in again. */
    val consentNeeded: MutableSet<String> = ConcurrentHashMap.newKeySet()

    companion object {
        @Volatile private var live: PushUpkeep? = null

        /** The process's one, or null when this build has no push. */
        fun live(context: Context): PushUpkeep? {
            if (!PushConfig.available) return null
            return live ?: synchronized(this) {
                live ?: PushUpkeep(PushStore.live(context), FirebasePushTokens(context.applicationContext)).also { live = it }
            }
        }
    }
}

/** Tells the push server this phone's FCM token. The tests use a fake. */
fun interface PushDeviceRegistrar {
    fun register(engine: com.riangle.nimbra.engine.MailEngine, server: PushServer, fcmToken: String)

    companion object {
        val Engine = PushDeviceRegistrar(PushDeviceRegistration::register)
    }
}

/**
 * What the app keeps about push (iOS: `PushStore`): the device's id and secret (made once, in
 * the Keystore-sealed secrets), the FCM token and when it was last registered, and each
 * account's opaque hint and registration. No mail, and the hint is random, never the address.
 * [preferences] null keeps the rest in memory (tests); [secrets] is opened at first use (disk).
 */
class PushStore(private val preferences: SharedPreferences?, secrets: () -> SecretStore) {
    private val secrets by lazy(secrets)
    private val memory = mutableMapOf<String, String?>()
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * This device at the push server: its id (a UUID v4) and secret (32 random bytes,
     * base64url), made the first time. Null when the secrets cannot be kept.
     */
    fun server(): PushServer? = synchronized(memory) {
        val id = secret(DEVICE_ID)
        val secret = secret(DEVICE_SECRET)
        if (id != null && secret != null) return PushServer(PushConfig.SERVER_URL, id, secret)
        val made = random(32)
        val madeId = UUID.randomUUID().toString().lowercase()
        try {
            secrets.set(SERVICE, DEVICE_SECRET, made.toByteArray())
            secrets.set(SERVICE, DEVICE_ID, madeId.toByteArray())
        } catch (_: SecretException) {
            return null
        }
        device = null
        PushServer(PushConfig.SERVER_URL, madeId, made)
    }

    /** The server refused the device's key: a new id and secret at the next [server], registered again. */
    fun resetDevice() = synchronized(memory) {
        for (name in listOf(DEVICE_ID, DEVICE_SECRET)) {
            try {
                secrets.delete(SERVICE, name)
            } catch (_: SecretException) {
                // Gone already, or unreadable: a new one is made either way.
            }
        }
        device = null
        deviceFailure = null
    }

    /** The FCM token Firebase gave last (`onNewToken`), until it changes. */
    var token: String?
        get() = string(TOKEN)
        set(value) = put(TOKEN, value)

    /** The device's last registration at the server: the token and when. */
    @Serializable
    data class DeviceRecord(val token: String, val at: Long) {
        /** Registering again is needed when the token changed or a day has passed. */
        fun isCurrent(token: String, now: Long) = token == this.token && now >= at && now - at < PushConfig.DEVICE_INTERVAL_MS
    }

    var device: DeviceRecord?
        get() = decoded(DEVICE)
        set(value) = put(DEVICE, value?.let { json.encodeToString(DeviceRecord.serializer(), it) })

    /** The last time the server refused the device: the token and when. Cleared by one it takes. */
    var deviceFailure: DeviceRecord?
        get() = decoded(DEVICE_FAILURE)
        set(value) = put(DEVICE_FAILURE, value?.let { json.encodeToString(DeviceRecord.serializer(), it) })

    /**
     * Takes one registration out of the day's ([PushConfig.DAILY_REGISTRATIONS]). False when none
     * is left: the call waits for a sync once the oldest is a day old.
     */
    fun spendRegistration(now: Long): Boolean = synchronized(memory) {
        val spent = spentRegistrations(now)
        if (spent.size >= PushConfig.DAILY_REGISTRATIONS) return false
        put(SPENT, (spent + now).joinToString(","))
        true
    }

    /** One taken out that never reached the server (offline) counts for nothing. */
    fun refundRegistration(now: Long) = synchronized(memory) {
        val spent = spentRegistrations(now).toMutableList()
        spent.remove(now)
        put(SPENT, spent.joinToString(",").ifEmpty { null })
    }

    /** The times of the last day's registrations; a clock set back forgets those ahead of it. */
    private fun spentRegistrations(now: Long): List<Long> =
        string(SPENT)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty().filter { it <= now && now - it < 24 * 3_600_000L }

    /**
     * An account's push as kept: its hint, its registration while it is pushed, and when enabling
     * or renewing it was last refused ([failedAt]).
     */
    @Serializable
    data class AccountPush(val hint: String, val registration: Registration? = null, val failedAt: Long? = null) {
        /** Refused too lately to ask again. */
        fun isWaiting(now: Long) = failedAt != null && now >= failedAt && now - failedAt < PushConfig.RETRY_MS
    }

    /** `PushRegistration`, as kept. */
    @Serializable
    data class Registration(
        val graph: Boolean,
        val expiresAtMs: Long,
        val cursor: String? = null,
        val subscriptionId: String? = null,
        val allFolders: Boolean = false,
        val foldersSubscriptionId: String? = null,
    ) {
        val engine: PushRegistration
            get() = PushRegistration(
                provider = if (graph) PushProvider.GRAPH else PushProvider.GMAIL,
                expiresAtMs = expiresAtMs,
                cursor = cursor,
                subscriptionId = subscriptionId,
                allFolders = allFolders,
                foldersSubscriptionId = foldersSubscriptionId,
            )

        /** Renew it: less than the renew window is left. */
        fun isDue(now: Long) = expiresAtMs - now < PushConfig.RENEW_WINDOW_MS

        companion object {
            fun of(registration: PushRegistration) = Registration(
                graph = registration.provider == PushProvider.GRAPH,
                expiresAtMs = registration.expiresAtMs,
                cursor = registration.cursor,
                subscriptionId = registration.subscriptionId,
                allFolders = registration.allFolders,
                foldersSubscriptionId = registration.foldersSubscriptionId,
            )
        }
    }

    fun account(id: String): AccountPush? = decoded(ACCOUNT + id)

    fun setAccount(push: AccountPush?, id: String) = put(ACCOUNT + id, push?.let { json.encodeToString(AccountPush.serializer(), it) })

    /** The account's hint: random (16 bytes, base64url: never an `@`, never the address), made the first time. */
    fun hint(id: String): String = synchronized(memory) {
        account(id)?.hint ?: random(16).also { setAccount(AccountPush(it), id) }
    }

    /** The account a push's hint names, of those listed. */
    fun account(hint: String, among: List<String>): String? = among.firstOrNull { account(it)?.hint == hint }

    /** An account removed from the phone: nothing of its push stays. */
    fun forget(id: String) = setAccount(null, id)

    private fun secret(name: String): String? = try {
        String(secrets.get(SERVICE, name))
    } catch (_: SecretException) {
        null
    }

    private inline fun <reified T> decoded(key: String): T? = string(key)?.let {
        try {
            json.decodeFromString<T>(it)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun string(key: String): String? = synchronized(memory) {
        if (preferences != null) preferences.getString(key, null) else memory[key]
    }

    private fun put(key: String, value: String?) = synchronized(memory) {
        if (preferences != null) {
            preferences.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
        } else {
            memory[key] = value
        }
    }

    companion object {
        private const val SERVICE = "nimbra-push"
        private const val DEVICE_ID = "device-id"
        private const val DEVICE_SECRET = "device-secret"
        private const val TOKEN = "token"
        private const val DEVICE = "device"
        private const val DEVICE_FAILURE = "deviceFailure"
        private const val SPENT = "registrations"
        private const val ACCOUNT = "account."
        private val randomness = SecureRandom()

        /** [count] random bytes in base64url, without padding. */
        fun random(count: Int): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(count).also(randomness::nextBytes))

        fun live(context: Context) = PushStore(
            context.getSharedPreferences("push", Context.MODE_PRIVATE),
            { AppSecrets.of(context) },
        )
    }
}
