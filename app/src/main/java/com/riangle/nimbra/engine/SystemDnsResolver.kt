package com.riangle.nimbra.engine

import android.net.DnsResolver as AndroidDnsResolver
import android.os.CancellationSignal
import com.riangle.nimbra.core.DnsException
import com.riangle.nimbra.core.DnsResolver
import com.riangle.nimbra.core.MxRecord
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * The engine's DNS lookups (discovery's MX records, brand logos' TXT records) through the
 * system's resolver, `android.net.DnsResolver`, so the question goes where any lookup on the
 * device goes (Private DNS included) and never to a third party. Five seconds at most.
 */
class SystemDnsResolver : DnsResolver {
    override fun mx(domain: String): List<MxRecord> =
        DnsMessage.mx(query(domain, DnsMessage.TYPE_MX)).map { (preference, host) ->
            MxRecord(preference.toUShort(), host)
        }

    override fun txt(name: String): List<String> = DnsMessage.txt(query(name, DnsMessage.TYPE_TXT))

    private fun query(name: String, type: Int): ByteArray {
        val answer = CompletableFuture<ByteArray>()
        val cancel = CancellationSignal()
        // getInstance is deprecated for DnsResolver(Context, Looper), which the oldest Android
        // the app runs on (10) doesn't have; it answers the same way.
        @Suppress("DEPRECATION")
        val resolver = AndroidDnsResolver.getInstance()
        resolver.rawQuery(
            null,
            name,
            AndroidDnsResolver.CLASS_IN,
            type,
            AndroidDnsResolver.FLAG_EMPTY,
            Runnable::run,
            cancel,
            object : AndroidDnsResolver.Callback<ByteArray> {
                override fun onAnswer(response: ByteArray, rcode: Int) {
                    answer.complete(response)
                }

                override fun onError(error: AndroidDnsResolver.DnsException) {
                    answer.completeExceptionally(error)
                }
            },
        )
        return try {
            answer.get(5, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            cancel.cancel()
            throw DnsException.Failed("The lookup timed out.")
        } catch (_: Exception) {
            throw DnsException.Failed("The lookup failed.")
        }
    }
}

/**
 * Reads the answers of a DNS response (RFC 1035): MX and TXT records. A response that says
 * the name doesn't exist has none; one that can't be read throws.
 */
object DnsMessage {
    const val TYPE_MX = 15
    const val TYPE_TXT = 16
    private const val RCODE_NXDOMAIN = 3

    fun mx(response: ByteArray): List<Pair<Int, String>> = answers(response, TYPE_MX).map { (start, length) ->
        if (length < 3) fail()
        val preference = response.u16(start)
        preference to name(response, start + 2).first
    }

    /**
     * Each TXT record's text: its strings joined as bytes, then read as UTF-8, so a character
     * split across two strings (a long record is cut every 255 bytes) reads whole.
     */
    fun txt(response: ByteArray): List<String> = answers(response, TYPE_TXT).map { (start, length) ->
        val bytes = java.io.ByteArrayOutputStream(length)
        var at = start
        while (at < start + length) {
            val size = response.u8(at)
            if (at + 1 + size > start + length) fail()
            bytes.write(response, at + 1, size)
            at += 1 + size
        }
        bytes.toString(Charsets.UTF_8.name())
    }

    /** Each answer of [type]: where its data starts and how long it is. */
    private fun answers(response: ByteArray, type: Int): List<Pair<Int, Int>> {
        if (response.size < 12) fail()
        val rcode = response.u8(3) and 0x0F
        if (rcode == RCODE_NXDOMAIN) return emptyList()
        if (rcode != 0) fail()
        val questions = response.u16(4)
        val answerCount = response.u16(6)
        var at = 12
        repeat(questions) { at = name(response, at).second + 4 }
        val found = mutableListOf<Pair<Int, Int>>()
        repeat(answerCount) {
            at = name(response, at).second
            if (at + 10 > response.size) fail()
            val recordType = response.u16(at)
            val length = response.u16(at + 8)
            val data = at + 10
            if (data + length > response.size) fail()
            if (recordType == type) found += data to length
            at = data + length
        }
        return found
    }

    /** The name at [start] (following compression pointers) and where the bytes after it start. */
    private fun name(response: ByteArray, start: Int): Pair<String, Int> {
        val labels = mutableListOf<String>()
        var at = start
        var end = -1
        var jumps = 0
        while (true) {
            val size = response.u8(at)
            when {
                size == 0 -> {
                    if (end < 0) end = at + 1
                    break
                }
                size and 0xC0 == 0xC0 -> {
                    if (++jumps > 32) fail()
                    if (end < 0) end = at + 2
                    at = ((size and 0x3F) shl 8) or response.u8(at + 1)
                }
                size and 0xC0 == 0 -> {
                    if (at + 1 + size > response.size) fail()
                    labels += String(response, at + 1, size, Charsets.US_ASCII)
                    at += 1 + size
                }
                else -> fail()
            }
        }
        return labels.joinToString(".") to end
    }

    private fun ByteArray.u8(at: Int): Int {
        if (at !in indices) fail()
        return this[at].toInt() and 0xFF
    }

    private fun ByteArray.u16(at: Int): Int = (u8(at) shl 8) or u8(at + 1)

    private fun fail(): Nothing = throw DnsException.Failed("The answer couldn't be read.")
}
