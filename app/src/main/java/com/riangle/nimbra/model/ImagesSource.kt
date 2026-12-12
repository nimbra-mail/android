package com.riangle.nimbra.model

/**
 * A choice of "Always from": a sender's address, or their whole domain, as the engine keeps
 * it in `Preferences.imagesFrom` (iOS: ImagesSource.swift).
 */
data class ImagesSource(
    /** The address in lower case, or the domain. */
    val entry: String,
    val wholeDomain: Boolean,
)
