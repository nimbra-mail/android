package com.riangle.nimbra.model

/**
 * An account's labels as a tree, as the Mac's sidebar has it: a label's name is its path
 * ("Finance/Investing") on every kind of account, and a label is inside the nearest label
 * its name starts with, then "/".
 */
object LabelTree {
    /** A label in the tree. */
    data class Node(
        val label: MailLabel,
        /** How far in it is: 0 at the top. */
        val depth: Int,
        /** Its own part of the name ("Investing"), the whole name at the top. */
        val own: String,
        /** The label it is inside, by name. */
        val parent: String?,
        /** Labels are inside it. */
        val hasInside: Boolean,
        /** The place of the label at the top it is in, which picks its tint (a label shares its parent's). */
        val tintIndex: Int,
        /**
         * The colour of the label at the top it is in (`#rrggbb`), which it shares when it has
         * none of its own; null for none.
         */
        val topColor: String? = null,
    ) {
        val id: String get() = label.id
    }

    /**
     * The tree, a parent just before the labels inside it. Without [leaving] and the labels
     * inside it (the label being edited, which cannot go inside itself).
     */
    fun nodes(labels: List<MailLabel>, leaving: String? = null): List<Node> {
        val kept = labels.filter { label -> leaving == null || !isInside(label.name, leaving, orIs = true) }
        val names = kept.map { it.name }.toSet()
        val colors = kept.reversed().associate { it.name to it.color }
        // "/" before any other letter: "Finance/Taxes" right after "Finance", before "Finance Old".
        val sorted = kept.sortedBy { sortKey(it.name) }
        val tops = mutableMapOf<String, Int>()
        var topCount = 0
        return sorted.map { label ->
            val parent = parent(label.name, names)
            var depth = 0
            var top = label.name
            var path = label.name
            while (true) {
                val cut = path.lastIndexOf('/')
                if (cut < 0) break
                path = path.substring(0, cut)
                if (path in names) {
                    depth += 1
                    top = path
                }
            }
            if (depth == 0) tops[label.name] = topCount++
            val own = parent?.let { label.name.drop(it.length + 1) } ?: label.name
            val hasInside = names.any { it.startsWith(label.name + "/") }
            Node(label, depth, own, parent, hasInside, tops[top] ?: 0, colors[top])
        }
    }

    /** The label [name] is inside: the nearest of [names] its name starts with, then "/". */
    fun parent(name: String, names: Set<String>): String? {
        var path = name
        while (true) {
            val cut = path.lastIndexOf('/')
            if (cut < 0) return null
            path = path.substring(0, cut)
            if (path in names) return path
        }
    }

    /** [name] is inside [parent] (or, with [orIs], is it). */
    fun isInside(name: String, parent: String, orIs: Boolean = false): Boolean =
        (orIs && name == parent) || name.startsWith("$parent/")

    /** [name] once [old] is renamed to [new]: itself or a label inside it moved along; null for any other. */
    fun renamed(name: String, old: String, new: String): String? {
        if (name == old) return new
        if (!name.startsWith("$old/")) return null
        return new + name.drop(old.length)
    }

    /** A path as the sheet's subtitle shows it: "Finance / Investing". */
    fun shown(path: String): String = path.split('/').filter { it.isNotEmpty() }.joinToString(" / ")

    /** A label's own part of its name, inside [parent] (the whole name at the top). */
    fun own(name: String, parent: String?): String =
        if (parent != null && name.startsWith("$parent/")) name.drop(parent.length + 1) else name

    private fun sortKey(name: String) = name.lowercase().replace('/', '\u0000')
}
