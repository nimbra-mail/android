package com.riangle.nimbra.model

import com.riangle.nimbra.core.SystemContact

/**
 * The demo's contacts ([systemContacts]): the demo and previews never read the phone's. Asking,
 * when never asked, allows them all (iOS: `SampleContactSource.swift`).
 */
class SampleContactSource(demo: Demo = Demo.Off) : ContactSource {
    /** What the demo shows in Settings › Privacy & Security (`--es contacts on|denied|failed`). */
    enum class Demo {
        /** Never turned on, never asked: as for everyone at first. */
        Off,
        /** On and allowed. */
        On,
        /** Refused in the system's settings. */
        Denied,
        /** On, but the cards could not be read. */
        Failed;

        /** The switch as the demo starts it. */
        val isOn: Boolean get() = this == On || this == Failed

        val access: ContactsAccess
            get() = when (this) {
                Off -> ContactsAccess.NotDetermined
                On, Failed -> ContactsAccess.Authorized
                Denied -> ContactsAccess.Denied
            }

        companion object {
            fun of(name: String?): Demo = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Off
        }
    }

    @Volatile private var access = demo.access
    private val failsReading = demo == Demo.Failed

    override fun status(): ContactsAccess = access

    override suspend fun requestAccess(): Boolean {
        if (access == ContactsAccess.NotDetermined) access = ContactsAccess.Authorized
        return access.canRead
    }

    override suspend fun cards(myAddresses: Set<String>): List<SystemContact> {
        if (failsReading) throw IllegalStateException("The demo's contacts could not be read.")
        return if (access.canRead) SampleData.systemContacts(myAddresses) else emptyList()
    }
}
