package com.riangle.nimbra.model

import com.riangle.nimbra.core.DeletedTemplate
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.core.TemplateException

/**
 * The templates of the sample engine and of the tests', kept as the engine's settings keep them
 * (`nimbra_core::settings`): the same names, places and refusals. It cleans no HTML.
 */
class SampleTemplates(templates: List<MailTemplate> = emptyList(), private val most: Int = MOST_TEMPLATES) {
    private var list = templates
    private var nextId = 1

    fun all(): List<MailTemplate> = list

    fun named(name: String): MailTemplate? = kept(name).let { kept -> list.firstOrNull { it.name.equals(kept, ignoreCase = true) } }

    fun save(name: String, untitled: String, subject: String, html: String): MailTemplate {
        if (html.length > MOST_BYTES) throw TemplateException.TooLarge()
        if (TemplateText.isBlank(html)) throw TemplateException.Empty()
        val named = kept(name).ifEmpty { kept(untitled) }
        val replaced = named(named)
        checkRoom(html, list.filter { it.id != replaced?.id })
        if (replaced == null && list.size >= most) throw TemplateException.Full()
        val saved = MailTemplate(replaced?.id ?: "saved-${nextId++}", named, subject.trim(), html)
        list = if (replaced == null) list + saved else list.map { if (it.id == saved.id) saved else it }
        return saved
    }

    fun rename(id: String, name: String) {
        val kept = kept(name)
        if (kept.isEmpty()) return
        if (named(kept).let { it != null && it.id != id }) throw TemplateException.NameTaken()
        list = list.map { if (it.id == id) it.copy(name = kept) else it }
    }

    fun delete(id: String): DeletedTemplate? {
        val place = list.indexOfFirst { it.id == id }
        if (place < 0) return null
        val deleted = DeletedTemplate(place.toUInt(), list[place])
        list = list - deleted.template
        return deleted
    }

    fun restore(deleted: DeletedTemplate) {
        val template = deleted.template
        if (list.any { it.id == template.id } || named(template.name) != null) throw TemplateException.NameTaken()
        if (list.size >= most) throw TemplateException.Full()
        checkRoom(template.html, list)
        val place = deleted.place.toInt().coerceAtMost(list.size)
        list = list.take(place) + template + list.drop(place)
    }

    private fun checkRoom(html: String, others: List<MailTemplate>) {
        if (html.length + others.sumOf { it.html.length } > MOST_BYTES_TOGETHER) throw TemplateException.NoRoom()
    }

    private fun kept(name: String) = name.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(TemplateText.NAME_LENGTH).trimEnd()

    companion object {
        private const val MOST_BYTES = 1024 * 1024
        private const val MOST_BYTES_TOGETHER = 2 * 1024 * 1024

        /** The demo's five: one with a list, one without a subject and with a picture. */
        val sample: List<MailTemplate>
            get() = listOf(
                MailTemplate(
                    "template-thanks", "Thanks for the call", "Thank you for your time",
                    "<div>Thank you for your time today.</div><div>I’ll send the notes <b>before Friday</b>, with the two dates we talked about.</div>",
                ),
                MailTemplate(
                    "template-quote", "Quote follow-up", "Your quote",
                    "<div>I wanted to check that you received our quote.</div>" +
                        "<div>It stays valid until the end of the month. Tell me if you would like to change anything.</div>",
                ),
                MailTemplate(
                    "template-notes", "Meeting notes", "Notes from today",
                    "<div>Here is what we decided:</div><ul><li>Launch on December 9</li><li>One more round of tests</li></ul><div>Tell me if I missed something.</div>",
                ),
                MailTemplate(
                    "template-studio", "Way to the studio", "",
                    "<div>The studio is five minutes from the station.</div>" +
                        "<div><img src=\"data:image/png;base64,$MAP\" alt=\"Map\" width=\"210\" height=\"104\"></div><div>Ring the second bell and come up.</div>",
                ),
                MailTemplate(
                    "template-away", "Away this week", "Away until Monday",
                    "<div>I’m away until Monday and will answer when I’m back.</div>",
                ),
            )

        /** The way from the station, drawn for the demo. */
        private const val MAP =
            "iVBORw0KGgoAAAANSUhEUgAAAaQAAADQCAMAAAB/VuVkAAAAIGNIUk0AAHomAACAhAAA+gAAAIDoAAB1MAAA6mAAADqYAAAXcJy6UTwAAAAeUExUReXt5/7//ubu6KnP6Ked925c9tm3" +
            "4oZ39+mKsuRTkJ0AuB0AAAAHdElNRQfqDBoRHxE7US+VAAAAJXRFWHRkYXRlOmNyZWF0ZQAyMDI2LTEyLTI2VDE3OjMxOjE3KzAwOjAwd0Is5wAAACV0RVh0ZGF0ZTptb2RpZnkAMjAy" +
            "Ni0xMi0yNlQxNzozMToxNyswMDowMAYflFsAAAAodEVYdGRhdGU6dGltZXN0YW1wADIwMjYtMTItMjZUMTc6MzE6MTcrMDA6MDBRCrWEAAAHoklEQVR42u2c4ZryKgyEIUHU+7/hs+rn" +
            "sVqotSVhUpK/67MFXjKZprQhKEd8CwoG4n3IYYCI5qZM40Ei45BoQEjkkPD1jnzAXpTcNwxRlGhESNbkwyEZmPWIJcnc1hwTkrFpD6l2xiDRoJBMzdshGUglGrMk2dK76JDwJWRYSGQW" +
            "UgijphL5fnJIDungUx+2JFky4QNDCkYhhYEhRSspPxYkMglpLLUzo3cOyUAqxaEhkUVIIQydSuRbySE5pOPOf+ySZKTpMDqkYA9SGB1SdEhelNw3HFXvaPSSZEHvokMiY5CCQwLcqDi7" +
            "iFxN8CHd14do7EWwAOm5l8khYWb6h8dSzSpwvcOFpIkK3ITjjC4uhDQpbL0jG5DEkwpa74D6DXFliKCChhTtQRLJKmi9swqpdVIZghSMQWqICljv6AiQmqACNuEHgrSzVAHrHVKSx2ax" +
            "CRWu3h0T0ib9w9U7sIERxW6oYPUOc2DtUa3SP1S9A66WJIHKpN7Bn2/QREUOCR8V6kkHU4dQxF2FQ0JOKkIuSmYPr8qgmi0Hp9NfJAaCZO5cpID+TeNO6BHJfQMkqnx6CwaBFAxHc/1L" +
            "p49IDgktq/JpFp1y6aAvvTTIqnA6oVA69Esvu0ilEqTU5Qj08V96oY1ZdSqG+rnaMSBtzKpchpR7HIEe682kH5IqlSGlDkegh3xZdhWq02lJ71RJjfzlVdoK6dEoymqn1Yf/EkoVVR3S" +
            "UwjPWqfV/Y3mWlZVGJ0nf0nTlSO5pPI3mmtZVTUONIdE57KpaJNV/pGNalKlmgUvQDp/E0CHJFOpqQyJCnIXCndRlDOJnKslxzNZllS7TcoTYB/3veldLM+pRVK5b/gxle5cQrrrW4hV" +
            "SFS9992AytVuYV3yUlNoKkIvnGHmOl4/CynlsEX/HNJSGUiFHvhin+88t4bhw1yk3/xfvlz/4pIdUnX3Vh6fz1HRXQDPFKuZlBcFsILqTugRFy9JNYmh6UGUvL4BmN9bfW/YJmSXBTBf" +
            "3yI7pJrt/asktyRJH4i+oUqfRew0gxTmDz/eXMXlei1QckjVG0j6uat0S5PT+QXgXM+tXNS/fL2WKDmafTcni231NKtJhRZgTjcFfNj8ayGCQ1qAtH5tqqUqfTgJmvZs339yo3YpQbq4" +
            "2jVsmJVI3QQwpRDrmTT17ddiOKTmzRhaJ4B51gJMMZchZepPiY8F6UlqWQBTqbtUZvS8W+qIipkPo3frkircnELhNGYV0rXT9xoniA4MaY0BfAkgrYGkn1TMaJDknhDUSb0EcDUkRVQM" +
            "D6n5DUoZ1U3/bkbiR0gK+seMCEnjqXXVVFwWjYM+KmZMSHpPRAuoaha8z5c1mY1AEm/IvKGi39VOLKuYgSF1OaXzRHXZqHbts4qhIfU7AXK7AW6QSC1QMZuCpNyAzjsqUjP9Y4aH1PdU" +
            "4qWN2O1AxeyQfsylHJvGV1LMJiB1P5b4kUak+BFAZpuQejwV/Xek60KvXaKBitkOpO5H5ReuL4iK2RKk7nr3bZNIfFnuGyNwSBE0kwWSylBN6q13P730ooYquN7tu3p7V0GzGuWQmlxd" +
            "FhU4pNj16rva6g1RwUHqWpRaXFzgriq43m31DXquIrjeSW6QNqiC6514Fu8WwOB618w3iCWVQ9JL4oebpkNA6qd3klf+uDslh9Tf3C0h+h8V2YXUT++kLrzc4aYDQIq9LqxAaCWqgK93" +
            "1Om6aoS+ogJgMh/sQSDxtpibdRQuS5C0GsFN9wbvjOmWAUIzGeD7cmk9WmkIidvEv+wGw1NMJa3D0a00hhsHHJ6q3imMvQkkFgg0PI+gut7JTaCBb2CZwAP0pSjJTWJvv4HFAo7PuqIk" +
            "MY89voFFA4/Pr3rXbC5b1Y7FAxDQBr1rMp9NkFgjAAFt07vdU9rgG1gpIAmtNeFNp/UbJNYMREC79G7z1Fb7BlYPRECFVFKY3hpI3CcwCe0rStvm+EXtuGNgEtpqwndMtF6SuHtgEmpT" +
            "lH6a8BwSwwQkoNZ6t2IBtC4nC0l9ZLTPhPcxKj0hdRmZ7rJZh9RpaLoCZBpSv6FFTb0LuuLaElLfoWlubgL2DYxKSFuBokVICGPTXDjkksS4iNo3HY4ECWdseisH7RsYF5Gq3kH7BsYl" +
            "pGrC7UBitNDTO+iSxLiEVNfOBCRmA5DCAVJ2MySGDS0Tjm3uGBmR3g7H9g0MzUhN77DVDh2S0pM/h4Svd8Eh4esduG8wBklo/cB9AzwkFSUCVzt4SOyQzEEKDmnQpgO6b8CHpFCU0H0D" +
            "PiQFvYsOCd+Eo5ckA5Dk9c4h4asRvG+wB6n9IsL7BguQpE14dEj4RQm+JFmAJL3VHRK+3gWHhL+MAb4kmYAkq3fkkPBNOL7a2YAkqncOCX8hg0PCL0r4TSErkARNuAHfYASSoCYZUDsj" +
            "kAT1ziEZMOEOCV/vLPgGK5DE9M6CbzAKiYT+LzskRL1zSAasskPCL0omfIMdSDJNBxO+wQ4kmaIUHRK+3pkoSWYhkUMaRe9s+AZDkFgcUnBIiHoXHRK+CbdRkixBCg5pRBMeHJKw3lFr" +
            "SOSQEPXORlPIFqTmemdE7SxDIoc0gN4Fh4TfdLDiG0xD2jt2K76B/wM+L7P0yBrnhwAAAABJRU5ErkJggg=="
    }
}
