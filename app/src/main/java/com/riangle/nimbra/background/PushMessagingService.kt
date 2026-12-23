package com.riangle.nimbra.background

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.riangle.nimbra.R
import com.riangle.nimbra.model.renewPushFor
import com.riangle.nimbra.model.runBackgroundRefresh
import com.riangle.nimbra.model.syncPush
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What a push from Nimbra's relay says (the APNs payload's `n`, as FCM data): which kind, and
 * the account's opaque hint. Never mail: the app fetches that itself.
 */
data class PushPayload(val kind: Kind, val hint: String) {
    enum class Kind(val code: String) {
        /** A new message in a Microsoft inbox. */
        GraphMessage("m"),
        /** Something changed in a Gmail mailbox. */
        GmailChange("g"),
        /** New mail somewhere in a Microsoft mailbox pushed for every folder. */
        FolderChange("f"),
        /** Microsoft asks for the subscription to be renewed. */
        Renew("r"),
    }

    /** Whether it asks to check for new mail (else to renew the account's push). */
    val checks: Boolean get() = kind != Kind.Renew

    companion object {
        private val HINT = Regex("^[\\x21-\\x3f\\x41-\\x7e]{1,128}$")

        /** The payload in FCM's data, or null when it is not one of version 1. */
        fun of(data: Map<String, String>): PushPayload? {
            if (data["v"] != "1") return null
            val kind = Kind.entries.firstOrNull { it.code == data["p"] } ?: return null
            val hint = data["a"]?.takeIf { HINT.matches(it) } ?: return null
            return PushPayload(kind, hint)
        }
    }
}

/**
 * FCM's messages (iOS: the AppDelegate's remote notifications). Every one is data only: it
 * wakes the app, which checks for new mail and notifies as its background refresh does
 * (per-account switches, muted Spaces, blocked senders), or renews the account's push. The
 * work runs in [PushWorker], as Android asks: a message's handler has seconds, a check more.
 */
class PushMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val push = PushUpkeep.live(applicationContext) ?: return
        push.store.token = token
        PushWorker.sync(applicationContext)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        PushUpkeep.live(applicationContext) ?: return
        val payload = PushPayload.of(message.data) ?: return
        PushWorker.handle(applicationContext, payload)
    }
}

/** A push's work, with a network: a check for new mail, a renew, or bringing push in line. */
class PushWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val model = withContext(Dispatchers.Main) { BackgroundModel.of(applicationContext) }
        when (inputData.getString(KIND)) {
            CHECK -> {
                // A push that came while this check ran may name mail it missed: once more for it.
                var rounds = 0
                do {
                    val started = System.currentTimeMillis()
                    withContext(Dispatchers.Main) { model.runBackgroundRefresh() }
                    rounds += 1
                } while (lastCheckAsked.get() >= started && rounds < 3)
            }
            RENEW -> {
                val hint = inputData.getString(HINT) ?: return Result.success()
                withContext(Dispatchers.Main) { model.renewPushFor(hint) }
            }
            SYNC -> withContext(Dispatchers.Main) { model.syncPush() }
        }
        return Result.success()
    }

    /** Android 10 and 11 run expedited work as a foreground service: a quiet notification while it does. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        val name = applicationContext.getString(R.string.push_checking)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_MIN))
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_mail)
            .setContentTitle(name)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .build()
        return ForegroundInfo(FOREGROUND_ID, notification)
    }

    companion object {
        private const val KIND = "kind"
        private const val HINT = "hint"
        private const val CHECK = "check"
        private const val RENEW = "renew"
        private const val SYNC = "sync"
        private const val CHANNEL = "push_checking"
        private const val FOREGROUND_ID = 0x6e70

        /** When a check was last asked for, in this process. */
        private val lastCheckAsked = AtomicLong(0)

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** A push came: a check (one at a time; one asked for meanwhile runs it again), or a renew. */
        fun handle(context: Context, payload: PushPayload) {
            if (payload.checks) {
                lastCheckAsked.set(System.currentTimeMillis())
                enqueue(context, "push-check", workDataOf(KIND to CHECK), ExistingWorkPolicy.KEEP)
            } else {
                enqueue(context, "push-renew-${payload.hint}", workDataOf(KIND to RENEW, HINT to payload.hint), ExistingWorkPolicy.KEEP)
            }
        }

        /** The FCM token changed: register it and bring every account in line. */
        fun sync(context: Context) = enqueue(context, "push-sync", workDataOf(KIND to SYNC), ExistingWorkPolicy.REPLACE)

        private fun enqueue(context: Context, name: String, data: androidx.work.Data, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<PushWorker>()
                .setInputData(data)
                .setConstraints(online)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(name, policy, request)
        }
    }
}
