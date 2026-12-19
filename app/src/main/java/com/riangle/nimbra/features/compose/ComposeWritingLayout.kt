package com.riangle.nimbra.features.compose

/**
 * How the room between the composer's header and its foot is shared (iOS:
 * ComposeWritingLayout): the address rows (From, To, Cc, Bcc, Subject, the files) take their
 * natural height, and scroll once that would leave the message too little room, as with the
 * keyboard up on a short screen (a phone in landscape). In dp.
 */
data class ComposeWritingLayout(val availableHeight: Float, val naturalFieldsHeight: Float = Float.POSITIVE_INFINITY) {
    /** The most the address rows may take; they scroll inside it. */
    val fieldsHeight: Float
        get() {
            val available = maxOf(0f, availableHeight)
            val message = minOf(MESSAGE_ROOM, available * MESSAGE_SHARE)
            return minOf(maxOf(0f, naturalFieldsHeight), available - message)
        }

    companion object {
        /** The most the message keeps for itself before the rows above it scroll. */
        const val MESSAGE_ROOM = 160f
        /** On a screen too short for [MESSAGE_ROOM], the share of it the message keeps. */
        const val MESSAGE_SHARE = 0.65f
    }
}
