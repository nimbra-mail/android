package com.riangle.nimbra.features.settings

/** A row of Settings · Appearance · Star (iOS: StarSettingsRow). */
enum class StarSettingsRow {
    Type, Collapse, AutoStar, SenderList;

    companion object {
        /**
         * The group's rows, in order. Only Starred first has a section to cut, and the list of
         * senders is there while their switch is on, as on the Mac.
         */
        fun shown(starredFirst: Boolean, autoStar: Boolean): List<StarSettingsRow> =
            listOfNotNull(Type, Collapse.takeIf { starredFirst }, AutoStar, SenderList.takeIf { autoStar })
    }
}
