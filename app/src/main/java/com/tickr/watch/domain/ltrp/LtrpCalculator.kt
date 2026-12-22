package com.tickr.watch.domain.ltrp

import com.tickr.watch.domain.model.DailyClose
import com.tickr.watch.domain.model.LtrpGrant
import com.tickr.watch.domain.model.LtrpGrantValue
import com.tickr.watch.domain.model.LtrpPoint
import com.tickr.watch.domain.model.LtrpSnapshot

/**
 * LTRP bond valuation. Pure Kotlin: no Android, no I/O, no clock — the caller supplies
 * the current year and the MELI history, which keeps every rule testable in isolation.
 *
 * For each grant year `Y` with amount `A_Y` and grant price `P_Y`:
 *
 * ```
 * shares_Y           = 0.5 × A_Y / P_Y              # equity half converted at grant
 * accrued_Y          = clamp(currentYear − Y, 0, 6)  # first payment in Y+1, one per year
 *
 * installment_Y(avg) = 0.65 × [ 0.5 × (A_Y / 6)          # nominal half, 1:1 in USD
 *                             + (shares_Y / 6) × avg ]     # equity half, indexed to MELI
 *
 * total              = Σ_Y accrued_Y × installment_Y(avg60)
 * ```
 *
 * The `×0.65` (taxes) applies to the result of an installment, i.e. to both halves.
 * Only accrued installments count: future ones never enter the total.
 */
object LtrpCalculator {

    /** Number of annual installments per grant. */
    const val INSTALLMENTS = 6

    /** Tax factor applied to each installment. */
    const val TAX_FACTOR = 0.65

    /** Share of the grant converted into MELI equity at grant time. */
    const val EQUITY_FRACTION = 0.5

    /** Sessions in the moving average behind `avg60`. */
    const val WINDOW = 60

    /** Closes required for the first chart point to already have a full 60-session average. */
    const val MIN_HISTORY = 2 * WINDOW - 1

    /** MELI shares acquired with the equity half of [grant]. */
    fun shares(grant: LtrpGrant): Double = EQUITY_FRACTION * grant.amount / grant.grantPrice

    /** Installments already accrued: payments start the year after the grant, six total. */
    fun installments(grant: LtrpGrant, currentYear: Int): Int =
        (currentYear - grant.year).coerceIn(0, INSTALLMENTS)

    /** Value of a single installment of [grant] at a given 60-session average. */
    fun installmentValue(grant: LtrpGrant, avg60: Double): Double {
        val nominal = EQUITY_FRACTION * grant.amount / INSTALLMENTS
        val equity = shares(grant) / INSTALLMENTS * avg60
        return TAX_FACTOR * (nominal + equity)
    }

    /** Accumulated value of every accrued installment across all [grants]. */
    fun accumulated(grants: List<LtrpGrant>, currentYear: Int, avg60: Double): Double =
        grants.sumOf { grant ->
            installments(grant, currentYear) * installmentValue(grant, avg60)
        }

    /** Average of the last [WINDOW] closes, or null when history is not long enough. */
    fun average60(closes: List<DailyClose>): Double? {
        if (closes.size < WINDOW) return null
        return closes.subList(closes.size - WINDOW, closes.size).map { it.close }.average()
    }

    /**
     * Value of the bond at each of the last [WINDOW] closes, using the 60-session average
     * running up to that close. Empty when there is nothing to value or history is short.
     */
    fun evolution(
        grants: List<LtrpGrant>,
        currentYear: Int,
        closes: List<DailyClose>,
    ): List<LtrpPoint> {
        if (grants.isEmpty() || closes.size < WINDOW) return emptyList()
        // Only the last WINDOW closes are charted, and each needs a full trailing window.
        val first = (closes.size - WINDOW).coerceAtLeast(WINDOW - 1)
        return (first until closes.size).map { index ->
            val window = closes.subList(index - WINDOW + 1, index + 1).map { it.close }
            LtrpPoint(closes[index].epochSeconds, accumulated(grants, currentYear, window.average()))
        }
    }

    /**
     * Full card state, or null when there is nothing to show (no grants configured, or
     * not enough MELI history to form the 60-session average).
     */
    fun snapshot(
        grants: List<LtrpGrant>,
        currentYear: Int,
        history: List<DailyClose>,
        stale: Boolean = false,
        fetchedAt: Long = 0L,
    ): LtrpSnapshot? {
        if (grants.isEmpty()) return null
        val avg60 = average60(history) ?: return null
        return LtrpSnapshot(
            total = accumulated(grants, currentYear, avg60),
            avg60 = avg60,
            grants = grants.map { grant ->
                val accrued = installments(grant, currentYear)
                LtrpGrantValue(grant, accrued, accrued * installmentValue(grant, avg60))
            },
            evolution = evolution(grants, currentYear, history),
            stale = stale,
            fetchedAt = fetchedAt,
        )
    }
}
