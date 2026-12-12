package com.riangle.nimbra.engine

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The process's one engine. The engine keeps its folders for the process's life, so the app,
 * a background refresh and a notification's answer all go through the same [EngineHost],
 * opened by whichever comes first.
 */
object SharedEngine {
    private val lock = Mutex()
    @Volatile private var host: EngineHost? = null

    /** The engine, opened off the main thread the first time. Disk and Keystore. */
    suspend fun host(context: Context): EngineHost = host ?: lock.withLock {
        host ?: withContext(EngineHost.engineThreads) { EngineHost.live(context.applicationContext) }.also { host = it }
    }
}
