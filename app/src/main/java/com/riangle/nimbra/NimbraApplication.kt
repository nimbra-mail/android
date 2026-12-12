package com.riangle.nimbra

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.riangle.nimbra.background.BackgroundRefresh
import com.riangle.nimbra.background.SystemNotifier
import com.riangle.nimbra.background.UsageCounts
import kotlinx.coroutines.launch

/**
 * The app: counts each time it comes to the front (`UsageCounts`), and sets up the new mail
 * channel and the background refresh, which checks for mail while Nimbra is not in front.
 */
class NimbraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SystemNotifier.makeChannel(this)
        BackgroundRefresh.keepPeriodic(this)
        val usage = UsageCounts.live(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    owner.lifecycleScope.launch { usage.opened() }
                }
            },
        )
    }
}
