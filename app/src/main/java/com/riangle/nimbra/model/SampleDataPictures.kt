package com.riangle.nimbra.model

import com.riangle.nimbra.core.AvatarSource
import com.riangle.nimbra.core.AvatarSourceId
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.ContactEmail
import com.riangle.nimbra.core.SystemContact
import com.riangle.nimbra.model.SamplePicture.Mark

// The demo senders' pictures and contacts (iOS: SampleData+Pictures.swift and
// SampleData+SystemContacts.swift), so the demo shows pictures beside initials: logos for the
// companies whose mail passed its checks, photos for two people, icons for websites (off until
// Website Icons is turned on), and the photos on two contacts' cards.

/** Companies' logos, by address. */
val SampleData.businessLogos: Map<String, SamplePicture>
    get() = mapOf(
        stripe.address to SamplePicture(0x4F46E5, Mark.Dot),
        linear.address to SamplePicture(0x3B3F6B, Mark.Dot),
        tap.address to SamplePicture(0x0F766E, Mark.Dot),
        airbnb.address to SamplePicture(0xBE185D, Mark.Dot),
    )

/** People's Gravatars, by address. */
val SampleData.gravatars: Map<String, SamplePicture>
    get() = mapOf(
        mira.address to SamplePicture(0x7C6FD6, Mark.Person),
        jonah.address to SamplePicture(0x2F9E77, Mark.Person),
    )

/** Websites' icons, by domain. */
val SampleData.websiteIcons: Map<String, SamplePicture>
    get() = mapOf(
        "northwind.studio" to SamplePicture(0x1F2937, Mark.Square),
        "pike.dev" to SamplePicture(0xB45309, Mark.Square),
    )

/** The photos on the contacts' cards, by address. */
val SampleData.systemContactPhotos: Map<String, SamplePicture>
    get() = mapOf(
        elena.address to SamplePicture(0xBE123C, Mark.Person),
        ana.address to SamplePicture(0xB45309, Mark.Person),
    )

/** The engine's defaults: Contacts and Business Logos on, Gravatar, Website Icons and Google Icons off. */
val SampleData.avatarSources: List<AvatarSource>
    get() = listOf(
        AvatarSource(AvatarSourceId.APPLE, true),
        AvatarSource(AvatarSourceId.BUSINESS, true),
        AvatarSource(AvatarSourceId.GRAVATAR, false),
        AvatarSource(AvatarSourceId.WEBSITE, false),
        AvatarSource(AvatarSourceId.GOOGLE, false),
    )

/**
 * The picture the engine would find for [address] in [sources]' order, as the engine decides:
 * none for mail that failed its checks, logos only for mail that passed. [systemAddresses]: the
 * addresses on the cards the engine keeps.
 */
fun SampleData.picture(
    address: String,
    authenticity: Authenticity,
    sources: List<AvatarSource>,
    systemAddresses: Set<String> = emptySet(),
): Pair<SamplePicture, AvatarSourceId>? {
    if (authenticity == Authenticity.FAIL) return null
    val lower = address.lowercase()
    val domain = lower.substringAfterLast('@')
    for (source in sources) {
        if (!source.enabled) continue
        val found = when (source.id) {
            // Only the cards handed over, so nothing until Contacts is on.
            AvatarSourceId.APPLE -> if (lower in systemAddresses) systemContactPhotos[lower] else null
            AvatarSourceId.BUSINESS -> if (authenticity == Authenticity.PASS) businessLogos[lower] else null
            AvatarSourceId.GRAVATAR -> gravatars[lower]
            AvatarSourceId.WEBSITE, AvatarSourceId.GOOGLE -> websiteIcons[domain]
        }
        if (found != null) return found to source.id
    }
    return null
}

/** The provider's photo of a sample account: the Gmail one has one, the other none. */
fun SampleData.providerPhoto(accountId: String): ByteArray? =
    if (accountId == work.id) SamplePicture(0x6B5BD6, Mark.Person).png(192) else null

/** The demo's contacts: the user's own card, and cards for people the demo writes with, two of them with a photo. */
fun SampleData.systemContacts(myAddresses: Set<String>): List<SystemContact> {
    fun card(
        identifier: String,
        given: String,
        family: String,
        emails: List<Pair<String, String>>,
        nickname: String = "",
        organization: String = "",
    ) = SystemContacts.card(
        identifier = identifier, name = "$given $family", given = given, family = family, nickname = nickname,
        organization = organization, emails = emails.map { ContactEmail(it.first, it.second) },
        thumbnail = emails.firstNotNullOfOrNull { systemContactPhotos[it.first] }?.png(128),
        myAddresses = myAddresses,
    )
    return listOfNotNull(
        card("sample-card-luan", "Luan", "Gjokaj", listOf(work.email to "Work", personal.email to "Home")),
        card("sample-card-elena", "Elena", "Brooks", listOf(elena.address to "Work"), organization = "Northwind Studio"),
        card("sample-card-ana", "Ana", "Petrović", listOf(ana.address to "Work"), organization = "Northwind Studio"),
        card("sample-card-jordan", "Jordan", "Pike", listOf(jordan.address to "Work"), nickname = "Jo"),
        card("sample-card-joana", "Joana", "Silva", listOf(joana.address to "Work"), organization = "Riangle"),
    )
}
