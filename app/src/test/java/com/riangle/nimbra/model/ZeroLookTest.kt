package com.riangle.nimbra.model

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Settings › Appearance › Inbox Zero ([ZeroLook]), kept on the phone as the Mac keeps it (`list_look.rs`). */
class ZeroLookTest {
    @Test fun theSunAndTheMoonUntilClassicIsPicked() = runTest {
        assertEquals(ZeroLook.SunAndMoon, DeviceSettings().zeroLook)
        assertEquals(ZeroLook.SunAndMoon, settingsModel(FakeEngine(), this, settings = DeviceSettings()).state.value.zeroLook)
    }

    @Test fun classicIsKeptOnThePhone() = runTest {
        val settings = DeviceSettings()
        val app = settingsModel(FakeEngine(), this, settings = settings)
        app.setZeroLook(ZeroLook.Classic)
        assertEquals(ZeroLook.Classic, app.state.value.zeroLook)
        assertEquals(ZeroLook.Classic, settings.zeroLook)
        assertEquals(ZeroLook.Classic, settingsModel(FakeEngine(), this, settings = settings).state.value.zeroLook)
        app.setZeroLook(ZeroLook.SunAndMoon)
        assertEquals(ZeroLook.SunAndMoon, settingsModel(FakeEngine(), this, settings = settings).state.value.zeroLook)
    }

    @Test fun aLookThisVersionDoesNotKnowIsTheSunAndTheMoon() {
        assertEquals(ZeroLook.Classic, ZeroLook.of("classic"))
        assertEquals(ZeroLook.SunAndMoon, ZeroLook.of("daylight"))
        assertEquals(ZeroLook.SunAndMoon, ZeroLook.of(null))
        assertEquals(ZeroLook.SunAndMoon, ZeroLook.of("aurora"))
        assertEquals(ZeroLook.SunAndMoon, ZeroLook.of("Classic"))
    }
}
