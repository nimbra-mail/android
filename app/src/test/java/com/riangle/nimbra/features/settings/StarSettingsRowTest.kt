package com.riangle.nimbra.features.settings

import com.riangle.nimbra.features.settings.StarSettingsRow.AutoStar
import com.riangle.nimbra.features.settings.StarSettingsRow.Collapse
import com.riangle.nimbra.features.settings.StarSettingsRow.SenderList
import com.riangle.nimbra.features.settings.StarSettingsRow.Type
import org.junit.Assert.assertEquals
import org.junit.Test

/** Settings · Appearance · Star: everything about the star, in one group. */
class StarSettingsRowTest {
    @Test fun theStarGroupHasEveryRowAboutTheStarInOrder() {
        assertEquals(listOf(Type, Collapse, AutoStar, SenderList), StarSettingsRow.shown(starredFirst = true, autoStar = true))
    }

    @Test fun collapseIsThereOnlyWithStarredFirst() {
        assertEquals(listOf(Type, AutoStar, SenderList), StarSettingsRow.shown(starredFirst = false, autoStar = true))
    }

    @Test fun theSenderListIsThereOnlyWithItsSwitchOn() {
        assertEquals(listOf(Type, Collapse, AutoStar), StarSettingsRow.shown(starredFirst = true, autoStar = false))
    }

    @Test fun withBothOffTheInboxTypeAndTheSwitchStay() {
        assertEquals(listOf(Type, AutoStar), StarSettingsRow.shown(starredFirst = false, autoStar = false))
    }
}
