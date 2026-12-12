package com.riangle.nimbra.model

import java.security.MessageDigest

/**
 * The labels folded in Mailboxes (the labels inside them hidden), kept over a relaunch as one
 * string (iOS: `@AppStorage("FoldedLabels")`): a line for each, its account and its name.
 * The name is kept as its SHA-256, so no label name is written outside the engine's
 * encrypted store; a rename is followed with the account's names at hand.
 */
object LabelFolds {
    const val KEY = "FoldedLabels"

    fun isFolded(name: String, accountId: String, stored: String): Boolean = line(name, accountId) in lines(stored)

    /** Folded, or open again. */
    fun toggled(name: String, accountId: String, stored: String): String {
        val all = lines(stored).toMutableList()
        val line = line(name, accountId)
        if (!all.remove(line)) all += line
        return all.joinToString("\n")
    }

    /** The folds of [old] and the labels inside it (among [names], the account's labels before), under their new names. */
    fun renamed(old: String, new: String, accountId: String, names: Collection<String>, stored: String): String {
        val moves = names.mapNotNull { name -> LabelTree.renamed(name, old, new)?.let { line(name, accountId) to line(it, accountId) } }.toMap()
        return lines(stored).joinToString("\n") { moves[it] ?: it }
    }

    /** Whether a label is hidden: a label it is inside is folded. */
    fun isHidden(node: LabelTree.Node, accountId: String, names: Set<String>, stored: String): Boolean {
        val folded = lines(stored).toSet()
        var parent = node.parent
        while (parent != null) {
            if (line(parent, accountId) in folded) return true
            parent = LabelTree.parent(parent, names)
        }
        return false
    }

    private fun line(name: String, accountId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(name.toByteArray())
        return accountId + "\u0001" + digest.joinToString("") { "%02x".format(it) }
    }

    private fun lines(stored: String): List<String> = stored.split('\n').filter { it.isNotEmpty() }
}
