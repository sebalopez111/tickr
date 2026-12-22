package com.tickr.watch.domain.model

/** An instrument the user follows: Yahoo symbol plus the display name chosen locally. */
data class Instrument(
    val symbol: String,
    val displayName: String,
)
