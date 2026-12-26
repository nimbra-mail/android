package com.riangle.nimbra.engine

import android.content.Context
import com.riangle.nimbra.core.Engine
import com.riangle.nimbra.core.useDnsResolver
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Owns the mail engine for the app's lifetime and runs its calls, as the iOS app's
 * `EngineHost`.
 *
 * Every engine method blocks, some for as long as a server takes (a minute at most) and a
 * change watch for its whole interval. So calls run on threads of their own ([engineThreads]),
 * never the main thread or `Dispatchers.Default`, side by side: the engine guards its own
 * state, and a quick read of the store must not wait behind a slow refresh.
 */
class EngineHost(
    val engine: MailEngine,
    val oauth: OAuthConfig,
    private val dispatcher: CoroutineDispatcher = engineThreads,
    /** The engine's free functions: its own, the sample's (which never reach the web), or a test's. */
    val functions: EngineFunctions = EngineFunctions.Live,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
) {
    /**
     * The accounts whose due Send later messages went out, or were tried, in this process: what an
     * earlier one was cut short in the middle of is settled. Under the model's `sendLaterLock`.
     */
    internal val sendLaterChecked = mutableSetOf<String>()

    /**
     * Runs one or more engine calls on an engine thread. When the mail service asks to slow
     * down (`Busy`: nothing was changed), waits and tries again ([busyWaits]), as the Mac and
     * iOS apps do, and throws [MailError.Busy] only after the last wait.
     */
    suspend fun <T> call(work: (MailEngine) -> T): T {
        val waits = busyWaits.iterator()
        while (true) {
            val failure = try {
                return withContext(dispatcher) { work(engine) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                MailError.from(error)
            }
            if (failure != MailError.Busy || !waits.hasNext()) throw failure
            sleep(waits.next())
        }
    }

    companion object {
        /** The waits before each try again of a busy call: about a minute in all. */
        val busyWaits = listOf(2.seconds, 4.seconds, 8.seconds, 16.seconds, 30.seconds)

        private val threadCount = AtomicInteger()

        /** Engine threads: as many as there are calls, kept a minute after use. */
        val engineThreads: CoroutineDispatcher = Executors.newCachedThreadPool { work ->
            Thread(work, "nimbra-engine-${threadCount.incrementAndGet()}").apply { isDaemon = true }
        }.asCoroutineDispatcher()

        /**
         * The real engine over the app's folders and Keystore-backed secrets, with the
         * system's resolver for discovery's MX lookups. Once per process: the engine keeps its
         * folders for the process's life. Disk and Keystore, so call it off the main thread.
         */
        fun live(context: Context, oauth: OAuthConfig = OAuthConfig.bundled): EngineHost {
            try {
                val folders = EngineFolders.of(context)
                val engine = Engine(
                    config = oauth.engineConfig,
                    dataDir = folders.data.path,
                    cacheDir = folders.cache.path,
                    secrets = AppSecrets.of(context),
                )
                useDnsResolver(SystemDnsResolver())
                return EngineHost(engine, oauth)
            } catch (error: Throwable) {
                throw MailError.from(error)
            }
        }
    }
}
