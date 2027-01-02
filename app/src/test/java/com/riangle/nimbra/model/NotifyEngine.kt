package com.riangle.nimbra.model

import com.riangle.nimbra.background.DeliveredNotification
import com.riangle.nimbra.background.MailNotification
import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.background.NotificationStore
import com.riangle.nimbra.background.Notifier
import com.riangle.nimbra.background.RefreshScheduler
import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.ChangeWatch
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.NoHandle
import com.riangle.nimbra.core.PendingWork
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.ScheduledReport
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.SyncResult
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.core.WatchOutcome
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.NetworkPath
import com.riangle.nimbra.engine.OAuthConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * [FakeEngine] with what staying current and notifying ask, as iOS's FakeEngine answers
 * them: the changes each account's next check finds, its snoozes coming back, the badge, the
 * soonest deadline, a change watch, and the server's own rows; what is asked goes to the
 * base's `calls` ("check g1 -", "wakeDue g1", "apply a DONE", "summaries g1 a,b").
 */
class NotifyEngine(val base: FakeEngine) : MailEngine by base {
    /** What each account's next check finds; nothing new otherwise (its cursor "c-<account>"). */
    val changes = mutableMapOf<String, SyncResult>()
    var settings: Preferences = standardPreferences
    var badge = 0u
    /** The soonest deadline of each account, in ms since 1970. */
    val deadlines = mutableMapOf<String, Long>()
    /** The snoozes `wake_due` brings back, by account. */
    val waking = mutableMapOf<String, List<SnoozedThread>>()
    /** The snoozes `wake_due` drops without bringing them back (answered reminders), by account. */
    val dropping = mutableMapOf<String, List<String>>()
    /** The server's rows of threads the inbox does not list, by account. */
    val remote = mutableMapOf<String, Map<String, ThreadRow>>()
    /** How long a check takes, in ms (a slow server). */
    var checkDelay = 0L
    /** What `watch` hands out. */
    var watch = FakeWatch()

    private fun record(call: String, method: String) {
        base.calls += call
        base.failingOnce.remove(method)?.let { throw it }
        base.failing[method]?.let { throw it }
    }

    override fun preferences(): Preferences = settings

    override fun checkIntervalSeconds(): UInt = 60u

    override fun flush(): Boolean {
        base.calls += "flush"
        return true
    }

    override fun checkForChanges(accountId: String, cursor: String?): SyncResult {
        record("check $accountId ${cursor ?: "-"}", "checkForChanges")
        if (checkDelay > 0) Thread.sleep(checkDelay)
        return changes.remove(accountId) ?: SyncResult("c-$accountId", emptyList(), emptyList(), emptyList(), 0u, notify = true, expired = false)
    }

    override fun wakeDue(accountId: String): List<SnoozedThread> {
        record("wakeDue $accountId", "wakeDue")
        val back = waking.remove(accountId).orEmpty()
        val dropped = dropping.remove(accountId).orEmpty()
        base.snoozedThreads[accountId] = base.snoozedThreads[accountId].orEmpty()
            .filter { snoozed -> back.none { it.threadId == snoozed.threadId } && snoozed.threadId !in dropped }
        return back
    }

    override fun pendingWork(accountId: String) = PendingWork(0u, 0u, deadlines[accountId])

    override fun sendDueWithReport(accountId: String): List<ScheduledReport> {
        record("sendDue $accountId", "sendDue")
        return emptyList()
    }

    override fun badgeCount(): UInt = badge

    override fun threadSummaries(accountId: String, threadIds: List<String>): List<ThreadRow?> {
        record("summaries $accountId ${threadIds.joinToString(",")}", "threadSummaries")
        return threadIds.map { remote[accountId]?.get(it) }
    }

    override fun apply(accountId: String, threadId: String, action: ThreadAction): ActionOutcome {
        record("apply $threadId $action", "apply")
        return base.outcome
    }

    override fun readThread(accountId: String, threadId: String): MailThread {
        record("read $threadId", "readThread")
        return MailThread(threadId, SampleData.mail().first().thread.messages)
    }

    override fun watch(accountId: String): ChangeWatch {
        record("watch $accountId", "watch")
        return watch
    }

    /** A change watch whose waits answer [outcomes] in turn, then that it was cancelled. */
    class FakeWatch(val outcomes: MutableList<WatchOutcome> = mutableListOf()) : ChangeWatch(NoHandle) {
        var cancelled = false
        var waits = 0

        override fun cancel() {
            cancelled = true
        }

        override fun wait(seconds: UInt): WatchOutcome {
            waits += 1
            return if (cancelled) WatchOutcome.CANCELLED else outcomes.removeFirstOrNull() ?: WatchOutcome.CANCELLED
        }
    }

    companion object {
        fun news(named: List<String>, more: UInt = 0u, unread: List<String>? = null, notify: Boolean = true, cursor: String = "c2") = SyncResult(
            cursor = cursor, changedThreads = named, newUnreadInbox = unread ?: named,
            named = named.map { FakeEngine.row(it, unread = true).copy(sender = "Ben", subject = "Subject $it", snippet = "Snippet") },
            moreNew = more, notify = notify, expired = false,
        )

        fun snoozed(id: String, account: String, atMs: Long, reminder: Boolean = false) = SnoozedThread(
            threadId = id, accountId = account, untilMs = atMs, onlyIfNoReply = reminder, subject = "Subject $id", sender = "Ben", snippet = "",
        )
    }
}

/** A notification center that records what showed, what is still there, the badge, and the prompt. */
class FakeNotifier : Notifier {
    var status = NotificationPermission.NotAsked
    /** What the system's prompt answers. */
    var allows = true
    var requests = 0
    /** Shown, in order. */
    val shown = mutableListOf<MailNotification>()
    /** Still showing, by id. */
    val delivered = linkedSetOf<String>()
    /** Snoozes' returns among them. */
    val returns = mutableSetOf<String>()
    /** When each showed (long ago when not set). */
    val shownAt = mutableMapOf<String, Long>()
    /** Delivered notifications of mail filed outside the inbox. */
    val elsewhere = mutableSetOf<String>()
    var badge: Int? = null
    /** Called as one shows: a test looking at what was done before it. */
    var onPost: (() -> Unit)? = null

    override suspend fun permission() = status

    override suspend fun requestPermission(): Boolean {
        requests += 1
        status = if (allows) NotificationPermission.Allowed else NotificationPermission.Denied
        return allows
    }

    /** Scheduled for their time and not shown yet, by id. */
    val pending = linkedMapOf<String, MailNotification>()

    override suspend fun post(notification: MailNotification) {
        if (notification.fireAtMs != null) {
            pending[notification.id] = notification
            return
        }
        onPost?.invoke()
        shown += notification
        delivered += notification.id
        if (notification.isReturn) returns += notification.id
        if (notification.elsewhere) elsewhere += notification.id else elsewhere -= notification.id
    }

    override suspend fun pending() = pending.keys.toList()

    override fun cancel(pending: Collection<String>) {
        this.pending.keys.removeAll(pending.toSet())
    }

    override suspend fun delivered() = delivered.map { DeliveredNotification(it, shownAt[it] ?: 0L, it in returns, isElsewhere = it in elsewhere) }

    override fun withdraw(delivered: Collection<String>) {
        this.delivered.removeAll(delivered.toSet())
    }

    override suspend fun setBadge(count: Int) {
        badge = count
    }
}

/** A scheduler that records the times asked for. */
class FakeScheduler : RefreshScheduler {
    val asked = mutableListOf<Long>()
    override fun schedule(atMs: Long) {
        asked += atMs
    }
}

/** A model over [engine] with fake notifications, a fake scheduler and [now]; its waits are the test's virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
fun notifyingModel(
    engine: MailEngine,
    scope: TestScope,
    notifier: FakeNotifier = FakeNotifier(),
    scheduler: FakeScheduler = FakeScheduler(),
    now: () -> Long = { 1_800_000_000_000 },
    dispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    network: NetworkPath = NetworkPath.Always,
) = AppModel(
    open = { EngineHost(engine, OAuthConfig.make("", "", "x"), dispatcher, functions = AreaEngine.functions, sleep = {}) },
    scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
    upkeep = Upkeep(notifier, NotificationStore(), scheduler, now = now, sleep = { kotlinx.coroutines.delay(it) }, network = network),
)

/** A network that comes and goes as a test says ([available]); none at first when asked. */
class FakeNetwork(available: Boolean = true) : NetworkPath {
    val available = MutableStateFlow(available)
    override fun updates(): Flow<Boolean> = available
}

/** Makes the next [method] call throw [error] (a call [NotifyEngine] answers itself too). */
fun NotifyEngine.fail(method: String, error: NimbraException) = base.fail(method, error)
