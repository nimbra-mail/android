package com.riangle.nimbra.model

import com.riangle.nimbra.core.OutgoingSend
import java.util.concurrent.atomic.AtomicLong

/**
 * A message sent from the composer, on its way: held for the undo time, then handed to the
 * server. It keeps the composer, so Undo send brings back what was written. (iOS: OutboxItem.swift.)
 */
data class OutboxItem(
    val send: OutgoingSend,
    val composer: Composer,
    val stage: Stage = Stage.Held,
    val id: Long = ids.incrementAndGet(),
) {
    enum class Stage {
        /** In its undo time: Undo takes it back. */
        Held,

        /** Handed to the server. */
        Delivering,
    }

    val accountId: String get() = composer.from

    private companion object {
        val ids = AtomicLong()
    }
}
