package com.riangle.nimbra.features.thread

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The phone numbers a mail may link to ([PhoneLink]; iOS: PhoneLinkTests). */
class PhoneLinkTest {
    @Test fun aNumberIsShownDecodedAndCalledAsShown() {
        for ((link, number, dialled) in listOf(
            Triple("tel:+33123456789", "+33123456789", "+33123456789"),
            Triple("TEL:+33%201%2023%2045%2067%2089", "+33 1 23 45 67 89", "+33123456789"),
            Triple("tel:%2B1-(201)-555.0123", "+1-(201)-555.0123", "+12015550123"),
            Triple("tel://0123456789", "0123456789", "0123456789"),
            Triple("tel:%200123456789%20", "0123456789", "0123456789"),
            Triple("tel:+1-201-555-0123;ext=12", "+1-201-555-0123", "+12015550123"),
            Triple("tel:+12015550123,,4567", "+12015550123,,4567", "+12015550123,,4567"),
            Triple("tel:112", "112", "112"),
        )) {
            assertEquals(link, PhoneLink(PhoneLink.Action.Call, number, dialled), PhoneLink.of(link))
        }
    }

    @Test fun aTextGoesToTheNumberWithoutTheMailsWords() {
        for (link in listOf("sms:+33612345678", "sms:+33612345678?body=YES", "sms:+33612345678&body=YES", "sms://+33612345678")) {
            assertEquals(link, PhoneLink(PhoneLink.Action.Message, "+33612345678", "+33612345678"), PhoneLink.of(link))
        }
    }

    @Test fun anythingButAPlainNumberIsRefused() {
        for (link in listOf(
            // Codes that act on the phone, plain, encoded or after a number.
            "tel:*21*0123456789%23", "tel:%2A21%2A0123456789%23", "tel:*%2306%23", "tel:0123456789#", "tel:**21*0123456789%23",
            "tel:0123456789,%2321", "sms:*100%23",
            // Encoded twice or wrongly, letters, other digits, a direction mark, a plus in the middle.
            "tel:%252A21", "tel:012345%", "tel:1-800-FLOWERS", "tel:%D9%A1%D9%A2%D9%A3%D9%A4", "tel:0123%E2%80%AE456789", "tel:012+3456",
            // Two people, nobody, and too long to show.
            "sms:+33612345678,+33612345679", "tel:", "tel:12", "tel:,,,", "tel:+3312345678901234567890123456789012345678901",
            "https://example.com/0123456789", "telprompt:0123456789", "facetime:0123456789", "0123456789",
        )) {
            assertNull(link, PhoneLink.of(link))
        }
    }
}
