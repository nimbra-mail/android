package com.riangle.nimbra.model

import com.riangle.nimbra.core.NoHandle
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.OutgoingSend
import com.riangle.nimbra.core.SendOutcome
import com.riangle.nimbra.core.SendStage
import com.riangle.nimbra.core.SentCopy
import java.util.UUID

/**
 * A message on its way on [SampleEngine] (and in the tests): held until it is delivered or
 * taken back, with the outcome it was given. Nothing leaves the device. (iOS: SampleSend.swift.)
 */
class SampleSend(
    private val account: String,
    private val outgoing: OutgoingMessage,
    private val at: Long,
    private val outcome: () -> SendOutcome,
) : OutgoingSend(NoHandle) {
    private val lock = Any()
    private var stage = SendStage.HELD
    private var delivered = 0

    /** How often it was handed over. */
    val deliveries: Int get() = synchronized(lock) { delivered }

    /** What became of its copy in Sent once it was sent; none on the sample (a test sets one). */
    @Volatile var copy: SentCopy? = null

    override fun accountId(): String = account
    override fun deliverAtMs(): Long = at
    override fun isKept(): Boolean = true
    override fun message(): OutgoingMessage = outgoing
    override fun subject(): String = outgoing.subject
    override fun stage(): SendStage = synchronized(lock) { stage }
    override fun sentCopy(): SentCopy? = copy

    override fun deliver(): SendOutcome {
        val waiting = synchronized(lock) {
            if (stage != SendStage.HELD) return@synchronized false
            stage = SendStage.OUT
            delivered += 1
            true
        }
        if (!waiting) return SendOutcome.NotWaiting
        val result = outcome()
        synchronized(lock) {
            stage = when (result) {
                SendOutcome.WaitingForConnection -> SendStage.HELD
                is SendOutcome.Refused -> SendStage.REFUSED
                is SendOutcome.MaybeSent -> SendStage.UNSURE
                else -> SendStage.OVER
            }
        }
        return result
    }

    override fun undo(): Boolean = synchronized(lock) {
        if (stage != SendStage.HELD && stage != SendStage.REFUSED) return@synchronized false
        stage = SendStage.OVER
        true
    }

    override fun saveToDrafts(): String {
        synchronized(lock) { stage = SendStage.OVER }
        return "draft-${UUID.randomUUID()}"
    }

    override fun discard(): Boolean {
        synchronized(lock) { stage = SendStage.OVER }
        return true
    }

    /** It has no engine object to free. */
    override fun destroy() {}
}
