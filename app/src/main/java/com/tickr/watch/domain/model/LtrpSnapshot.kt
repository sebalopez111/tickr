package com.tickr.watch.domain.model

/** One point of the LTRP evolution chart: next-year payments valued at a past MELI close. */
data class LtrpPoint(val epochSeconds: Long, val value: Double)

/** How much a single grant contributes to the total. */
data class LtrpGrantValue(
    val grant: LtrpGrant,
    /** Installments due next calendar year for this grant (0 or 1). */
    val installments: Int,
    /** [installments] × value of one installment at the current average. */
    val value: Double,
)

/**
 * Everything the LTRP card shows, derived from the configured grants and the MELI
 * price history. Computed locally — there is no backend.
 *
 * @property total value of installments due next calendar year across all grants.
 * @property avg60 average of the last 60 daily MELI closes used for [total].
 * @property evolution next-year value recomputed with a running 60-close average,
 *   oldest first — one point per close over the last 60 sessions.
 * @property stale true when the history came from the local cache instead of the network.
 */
data class LtrpSnapshot(
    val total: Double,
    val avg60: Double,
    val grants: List<LtrpGrantValue>,
    val evolution: List<LtrpPoint>,
    val stale: Boolean = false,
    val fetchedAt: Long = 0L,
) {
    val grantCount: Int get() = grants.size

    /** Total installments due next calendar year across every grant. */
    val installments: Int get() = grants.sumOf { it.installments }
}
