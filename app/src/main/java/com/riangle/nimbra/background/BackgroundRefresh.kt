package com.riangle.nimbra.background

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.riangle.nimbra.model.runBackgroundRefresh
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Background refresh (iOS: `BackgroundRefresh.swift`): how snoozes come back, send later goes
 * out and new mail notifies while Nimbra is not in front. WorkManager runs [RefreshWorker]
 * every 15 minutes at most (its shortest), with a network, and once more at the soonest
 * deadline the engine knows of when that comes sooner ([SystemRefreshScheduler]).
 */
object BackgroundRefresh {
    private const val PERIODIC = "refresh"
    private const val NEXT = "refresh-next"

    /** The longest a refresh's work runs before what it changed is written (WorkManager allows ten minutes). */
    val budget: Duration = 1.minutes

    /**
     * The earliest a refresh should run: at the soonest deadline the engine knows of (a
     * snooze, a send later, a retry), and no later than the check interval from now; never
     * sooner than a minute from now. Android may run it later still.
     */
    fun earliest(nowMs: Long, deadlinesMs: List<Long>, checkIntervalMs: Long): Long {
        val soonest = minOf(deadlinesMs.minOrNull() ?: Long.MAX_VALUE, nowMs + checkIntervalMs)
        return maxOf(soonest, nowMs + 60_000)
    }

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** The periodic refresh, kept as it is when it is already there. At launch. */
    fun keepPeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** One refresh at [atMs], replacing the one asked for before. */
    internal fun scheduleNext(context: Context, atMs: Long, nowMs: Long) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setInitialDelay((atMs - nowMs).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setConstraints(online)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NEXT, ExistingWorkPolicy.REPLACE, request)
    }
}

/** Asks Android for the next background refresh. The tests use a fake. */
fun interface RefreshScheduler {
    fun schedule(atMs: Long)

    companion object {
        /** Nothing asked for: previews, the demo and tests. */
        val None = RefreshScheduler {}
    }
}

/** WorkManager's: a refresh at the time asked for, with a network. */
class SystemRefreshScheduler(private val context: Context) : RefreshScheduler {
    override fun schedule(atMs: Long) = BackgroundRefresh.scheduleNext(context, atMs, System.currentTimeMillis())
}

/** A background refresh: the model's `runBackgroundRefresh`, on the shared engine. */
class RefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        withContext(Dispatchers.Main) { BackgroundModel.of(applicationContext).runBackgroundRefresh() }
        return Result.success()
    }
}
