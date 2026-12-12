package com.riangle.nimbra.features.thread.web

/**
 * Remote images in the mail view, fetched by the engine rather than the web view: the document
 * points an `<img>` at `nimbra-image:https://…` ([MailDocument.withImages]), and the view's
 * request handler answers it with `AppModel.remoteImage` (https on a public host only, checked
 * at every redirect, size-capped). The web view itself never reaches the network: every other
 * request is refused. (iOS: RemoteImageScheme.swift.)
 */
object RemoteImageScheme {
    const val NAME = "nimbra-image"

    /** The https address an image URL stands for, or null when it is not one. */
    fun remoteUrl(url: String): String? {
        val prefix = "$NAME:"
        if (!url.startsWith(prefix, ignoreCase = true)) return null
        val remote = url.substring(prefix.length)
        if (!remote.startsWith("https://", ignoreCase = true) || !MailNavigation.leavesApp(remote)) return null
        return remote
    }

    /** What the view answers a request with: an image, or a refusal. */
    sealed interface Answer {
        data class Image(val mime: String, val data: ByteArray) : Answer
        data object Refused : Answer
    }

    /**
     * Answers one request of the mail view: a `nimbra-image:` one, once images are [allowed],
     * with what [fetch] brings; anything else, never.
     */
    suspend fun answer(url: String, allowed: Boolean, fetch: suspend (String) -> ByteArray?): Answer {
        if (!allowed) return Answer.Refused
        val remote = remoteUrl(url) ?: return Answer.Refused
        val data = fetch(remote) ?: return Answer.Refused
        return Answer.Image(mimeType(data), data)
    }

    /** The image type its first bytes say, for the response. */
    fun mimeType(data: ByteArray): String {
        fun starts(bytes: IntArray, offset: Int = 0) =
            data.size >= offset + bytes.size && bytes.indices.all { data[offset + it] == bytes[it].toByte() }
        if (starts(intArrayOf(0x89, 0x50, 0x4E, 0x47))) return "image/png"
        if (starts(intArrayOf(0xFF, 0xD8, 0xFF))) return "image/jpeg"
        if (starts(intArrayOf(0x47, 0x49, 0x46, 0x38))) return "image/gif"
        if (starts(intArrayOf(0x52, 0x49, 0x46, 0x46)) && starts(intArrayOf(0x57, 0x45, 0x42, 0x50), 8)) return "image/webp"
        if (starts(intArrayOf(0x66, 0x74, 0x79, 0x70), 4)) return "image/heic"
        val text = String(data.copyOf(minOf(data.size, 256)), Charsets.UTF_8).trim().lowercase()
        if (text.startsWith("<svg") || (text.startsWith("<?xml") && text.contains("<svg"))) return "image/svg+xml"
        return "application/octet-stream"
    }
}
