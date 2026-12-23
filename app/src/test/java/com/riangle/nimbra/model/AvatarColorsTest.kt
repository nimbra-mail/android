package com.riangle.nimbra.model

import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.MailEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The colours picked behind people's initials. */
@OptIn(ExperimentalCoroutinesApi::class)
class AvatarColorsTest {
    private class Colors(base: FakeEngine = FakeEngine()) : MailEngine by base {
        val picked = mutableMapOf<String, String>()
        val asked = mutableListOf<String>()
        var refuses = false

        override fun avatarColor(address: String): String? {
            asked += address
            return picked[address.lowercase()]
        }

        override fun setAvatarColor(address: String, color: String?) {
            if (refuses) throw NimbraException.Invalid("No.")
            if (color == null) picked.remove(address.lowercase()) else picked[address.lowercase()] = color
        }
    }

    @Test fun aColourIsReadOnceForAnAddressInAnyCase() = runTest {
        val engine = Colors().apply { picked["ana@x.test"] = "#4a86e8" }
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        model.avatarColors.show("Ana@x.test")
        model.avatarColors.show("ana@x.test ")
        model.avatarColors.show("no address")
        advanceUntilIdle()
        assertEquals(listOf("ana@x.test"), engine.asked)
        assertEquals("#4a86e8", model.avatarColors.of("ANA@x.test"))
        // A backup brought other colours: read again.
        engine.picked.clear()
        model.avatarColors.readAgain()
        advanceUntilIdle()
        assertNull(model.avatarColors.of("ana@x.test"))
    }

    @Test fun aColourPickedShowsAtOnceAndGoesBackWhenRefused() = runTest {
        val engine = Colors()
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        model.setAvatarColor("ana@x.test", "#4a86e8")
        assertEquals("#4a86e8", model.avatarColors.of("ana@x.test"))
        engine.refuses = true
        model.setAvatarColor("ana@x.test", null)
        assertEquals("#4a86e8", model.avatarColors.of("ana@x.test"))
    }

    @Test fun theUsersAliasesWearTheirAccountsColourOnlyOnVouchedMail() {
        val own = mapOf("g1" to listOf("ana@gmail.com", "hello@ana.test"))
        assertEquals("ana@gmail.com", avatarColorAddress("Hello@ana.test", vouched = true, own))
        assertEquals("Hello@ana.test", avatarColorAddress("Hello@ana.test", vouched = false, own))
        assertEquals("ben@x.test", avatarColorAddress("ben@x.test", vouched = true, own))
    }
}
