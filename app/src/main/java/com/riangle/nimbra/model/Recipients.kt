package com.riangle.nimbra.model

/**
 * Addresses as the To, Cc and Bcc fields take them, as the Mac does: a comma or a semicolon
 * ends one, "Name <address>" keeps the address, and each is a chip once. (iOS: Recipients.swift.)
 * [isAddress] is the engine's address check (`EngineFunctions.isEmailAddress`).
 */
object Recipients {
    /** Finished addresses as chips, and what is left to type. */
    data class Found(val chips: List<String>, val rest: String)

    /**
     * Takes the finished addresses out of what is typed. [all] finishes the last one too
     * (leaving the field, Return); otherwise what follows the last separator is still being
     * typed. What is not an address stays in the text, to be fixed.
     */
    fun chipify(text: String, into: List<String>, all: Boolean, isAddress: (String) -> Boolean): Found {
        val parts = text.split(',', ';').toMutableList()
        val last = if (all) "" else parts.removeAt(parts.lastIndex)
        val chips = into.toMutableList()
        val kept = mutableListOf<String>()
        for (raw in parts) {
            val part = raw.trim()
            if (part.isEmpty()) continue
            val address = address(part)
            if (isAddress(address)) {
                if (chips.none { it.equals(address, ignoreCase = true) }) chips += address
            } else {
                kept += part
            }
        }
        var rest = kept.joinToString(", ")
        val typing = last.trimStart()
        if (typing.isNotEmpty()) {
            if (rest.isNotEmpty()) rest += ", "
            rest += typing
        }
        return Found(chips, rest)
    }

    /** The bare address of "Name <address>", or the text itself. */
    fun address(text: String): String {
        val trimmed = text.trim()
        val open = trimmed.lastIndexOf('<')
        val close = trimmed.lastIndexOf('>')
        if (open >= 0 && close > open) return trimmed.substring(open + 1, close).trim()
        return trimmed
    }

    /** A field as the engine takes it. */
    fun field(chips: List<String>, typing: String = ""): String {
        val typed = typing.trim()
        return (chips + listOfNotNull(typed.takeIf { it.isNotEmpty() })).joinToString(", ")
    }

    /** A saved field ("a@x.com, Ben <b@y.com>") as chips. */
    fun chips(field: String, isAddress: (String) -> Boolean): List<String> {
        val found = chipify(field, emptyList(), all = true, isAddress = isAddress)
        return if (found.rest.isEmpty()) found.chips else found.chips + found.rest
    }
}
