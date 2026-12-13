package com.riangle.nimbra.engine

import com.riangle.nimbra.core.DnsException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsMessageTest {
    /** A response to one question with [answers] (type, data), the question named example.com. */
    private fun response(rcode: Int = 0, answers: List<Pair<Int, ByteArray>>): ByteArray {
        val out = mutableListOf<Byte>()
        fun u16(v: Int) { out += (v shr 8).toByte(); out += v.toByte() }
        u16(0x1234); out += 0x81.toByte(); out += (0x80 or rcode).toByte()
        u16(1); u16(answers.size); u16(0); u16(0)
        // Question at offset 12: example.com IN MX.
        for (label in listOf("example", "com")) { out += label.length.toByte(); out += label.toByteArray().toList() }
        out += 0; u16(15); u16(1)
        for ((type, data) in answers) {
            u16(0xC00C) // the name: a pointer to the question's
            u16(type); u16(1); u16(0); u16(300); u16(data.size)
            out += data.toList()
        }
        return out.toByteArray()
    }

    private fun mxData(preference: Int, vararg labels: String): ByteArray {
        val out = mutableListOf((preference shr 8).toByte(), preference.toByte())
        for (label in labels) { out += label.length.toByte(); out += label.toByteArray().toList() }
        out += 0
        return out.toByteArray()
    }

    @Test fun readsMxRecords() {
        val answer = response(answers = listOf(15 to mxData(10, "mx1", "example", "com"), 15 to mxData(20, "mx2", "example", "com")))
        assertEquals(listOf(10 to "mx1.example.com", 20 to "mx2.example.com"), DnsMessage.mx(answer))
    }

    @Test fun followsCompressionInMxHosts() {
        // "mail" then a pointer to example.com at offset 12.
        val data = byteArrayOf(0, 5, 4, 'm'.code.toByte(), 'a'.code.toByte(), 'i'.code.toByte(), 'l'.code.toByte(), 0xC0.toByte(), 12)
        assertEquals(listOf(5 to "mail.example.com"), DnsMessage.mx(response(answers = listOf(15 to data))))
    }

    @Test fun joinsTxtStrings() {
        val data = byteArrayOf(3, 'v'.code.toByte(), '=', 'a'.code.toByte(), 2, 'b'.code.toByte(), 'c'.code.toByte())
        assertEquals(listOf("v=abc"), DnsMessage.txt(response(answers = listOf(16 to data))))
    }

    @Test fun readsACharacterSplitAcrossTxtStrings() {
        // "café": the é's two UTF-8 bytes (C3 A9) fall in two strings of the record.
        val data = byteArrayOf(4, 'c'.code.toByte(), 'a'.code.toByte(), 'f'.code.toByte(), 0xC3.toByte(), 1, 0xA9.toByte())
        assertEquals(listOf("café"), DnsMessage.txt(response(answers = listOf(16 to data))))
    }

    @Test fun skipsOtherTypes() {
        val answer = response(answers = listOf(5 to mxData(0, "alias", "com"), 15 to mxData(1, "mx", "com")))
        assertEquals(listOf(1 to "mx.com"), DnsMessage.mx(answer))
    }

    @Test fun nxdomainHasNone() {
        assertTrue(DnsMessage.mx(response(rcode = 3, answers = emptyList())).isEmpty())
    }

    @Test(expected = DnsException.Failed::class) fun refusesATruncatedAnswer() {
        val answer = response(answers = listOf(15 to mxData(10, "mx1", "example", "com")))
        DnsMessage.mx(answer.copyOf(answer.size - 4))
    }

    @Test(expected = DnsException.Failed::class) fun refusesAPointerLoop() {
        DnsMessage.mx(response(answers = listOf(15 to byteArrayOf(0, 1, 0xC0.toByte(), 12 + 17 + 12 + 2))))
    }
}

private fun byteArrayOf(vararg values: Any): ByteArray = values.map {
    when (it) {
        is Byte -> it
        is Int -> it.toByte()
        is Char -> it.code.toByte()
        else -> error("not a byte")
    }
}.toByteArray()
