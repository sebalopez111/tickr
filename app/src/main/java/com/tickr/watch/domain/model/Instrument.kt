package com.tickr.watch.domain.model

import kotlinx.serialization.Serializable

/** An instrument the user follows: Yahoo symbol plus the display name chosen locally. */
@Serializable
data class Instrument(
    val symbol: String,
    val displayName: String,
)
