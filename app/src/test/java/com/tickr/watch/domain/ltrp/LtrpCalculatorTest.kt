package com.tickr.watch.domain.ltrp

import com.tickr.watch.domain.model.DailyClose
import com.tickr.watch.domain.model.LtrpGrant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LTRP formula, straight from the spec. Numbers are chosen so the arithmetic is exact:
 *
 *   grant 2022, amount 120_000, grant price 1_000
 *     shares        = 0.5 × 120_000 / 1_000        = 60
 *     nominal half  = 0.5 × 120_000 / 6            = 10_000
 *     equity half   = 60 / 6 × avg60               = 10 × avg60
 *     installment   = 0.65 × (10_000 + 10 × avg60)
 *     at avg60 2_000 → 0.65 × 30_000 = 19_500
 */
class LtrpCalculatorTest {

    private val c = LtrpCalculator
    private val grant2022 = LtrpGrant(year = 2022, amount = 120_000.0, grantPrice = 1_000.0)
    private val grant2024 = LtrpGrant(year = 2024, amount = 60_000.0, grantPrice = 500.0)

    private fun history(size: Int, startPrice: Double = 1_000.0, step: Double = 0.0) =
        (1..size).map { i -> DailyClose(i.toLong(), startPrice + i * step) }

    // -- Equity half --------------------------------------------------------

    @Test
    fun `equity half converts to shares at the grant price`() {
        assertEquals(60.0, c.shares(grant2022), 1e-9)
        // 0.5 × 60_000 / 500 = 60
        assertEquals(60.0, c.shares(grant2024), 1e-9)
    }

    // -- Accrual ------------------------------------------------------------

    @Test
    fun `next year payment includes grants from the preceding seven grant years`() {
        assertEquals(0, c.installmentsDueNextYear(LtrpGrant(2019, 120_000.0, 1_000.0), 2026))
        assertEquals(1, c.installmentsDueNextYear(LtrpGrant(2020, 120_000.0, 1_000.0), 2026))
        assertEquals(1, c.installmentsDueNextYear(LtrpGrant(2026, 120_000.0, 1_000.0), 2026))
        assertEquals(0, c.installmentsDueNextYear(LtrpGrant(2027, 120_000.0, 1_000.0), 2026))
    }

    @Test
    fun `a grant from after next year is excluded`() {
        assertEquals(0, c.installmentsDueNextYear(LtrpGrant(2027, 100_000.0, 500.0), 2026))
        assertEquals(0, c.installmentsDueNextYear(LtrpGrant(2030, 100_000.0, 500.0), 2026))
    }

    // -- Installment value --------------------------------------------------

    @Test
    fun `installment is 65% of half nominal plus half indexed to meli`() {
        val value = c.installmentValue(grant2022, avg60 = 2_000.0)
        assertEquals(0.65 * (10_000.0 + 10 * 2_000.0), value, 1e-9)
        assertEquals(19_500.0, value, 1e-6)
    }

    @Test
    fun `the tax factor applies to both halves`() {
        // Dividing the taxed value by 0.65 must give back both components together,
        // which is only true if 0.65 multiplied the sum and not one part alone.
        val untaxed = c.installmentValue(grant2022, avg60 = 2_000.0) / c.TAX_FACTOR
        assertEquals(10_000.0 + 20_000.0, untaxed, 1e-6)
    }

    @Test
    fun `nominal half does not move with the meli average`() {
        val low = c.installmentValue(grant2022, avg60 = 1_000.0) / c.TAX_FACTOR
        val high = c.installmentValue(grant2022, avg60 = 5_000.0) / c.TAX_FACTOR
        // Both move by exactly the equity delta: 10 × (5_000 − 1_000) = 40_000.
        assertEquals(40_000.0, high - low, 1e-6)
        assertEquals(10_000.0, low - 10 * 1_000.0, 1e-6)
    }

    // -- Accumulated --------------------------------------------------------

    @Test
    fun `next year value includes one due installment and excludes prior installments`() {
        assertEquals(19_500.0, c.nextYearValue(listOf(grant2022), 2022, 2_000.0), 1e-6)
        assertEquals(19_500.0, c.nextYearValue(listOf(grant2022), 2026, 2_000.0), 1e-6)
        assertEquals(0.0, c.nextYearValue(listOf(grant2022), 2029, 2_000.0), 1e-9)
    }

    @Test
    fun `2027 payment includes one installment from every grant year 2020 through 2026`() {
        val grants = (2019..2027).map { LtrpGrant(it, 120_000.0, 1_000.0) }
        assertEquals(7 * 19_500.0, c.nextYearValue(grants, 2026, 2_000.0), 1e-6)
    }

    @Test
    fun `next year value sums one due installment from each eligible grant`() {
        // Each grant contributes one installment, not all payments accrued so far.
        val total = c.nextYearValue(listOf(grant2022, grant2024), 2026, 2_000.0)
        assertEquals(19_500.0 + 16_250.0, total, 1e-6)
    }

    @Test
    fun `an empty grant list is worth nothing`() {
        assertEquals(0.0, c.nextYearValue(emptyList(), 2026, 2_000.0), 1e-9)
    }

    // -- avg60 --------------------------------------------------------------

    @Test
    fun `average60 uses only the last sixty closes`() {
        // 40 old closes at 1_000, then 60 at 2_000 → the window is entirely the recent ones.
        val closes = (1..100).map { i ->
            DailyClose(i.toLong(), if (i <= 40) 1_000.0 else 2_000.0)
        }
        assertEquals(2_000.0, c.average60(closes)!!, 1e-9)
    }

    @Test
    fun `average60 needs a full window of history`() {
        assertNull(c.average60(emptyList()))
        assertNull(c.average60(history(59)))
        assertEquals(1_000.0, c.average60(history(60))!!, 1e-9)
    }

    // -- Evolution chart ----------------------------------------------------

    @Test
    fun `evolution charts the last sixty closes and needs a full trailing window`() {
        val closes = history(119, startPrice = 1_000.0, step = 1.0)
        val points = c.evolution(listOf(grant2022), 2026, closes)

        assertEquals(60, points.size)
        // First charted close is the 60th (index 59): the first one with a full window.
        assertEquals(closes[59].epochSeconds, points.first().epochSeconds)
        assertEquals(closes.last().epochSeconds, points.last().epochSeconds)
    }

    @Test
    fun `evolution is empty without grants or without enough history`() {
        assertTrue(c.evolution(emptyList(), 2026, history(119)).isEmpty())
        assertTrue(c.evolution(listOf(grant2022), 2026, history(30)).isEmpty())
        assertTrue(c.evolution(listOf(grant2022), 2026, emptyList()).isEmpty())
    }

    @Test
    fun `last evolution point equals the value reported today`() {
        val closes = history(128, startPrice = 1_000.0, step = 3.0)
        val grants = listOf(grant2022)
        val points = c.evolution(grants, 2026, closes)
        val avg60 = c.average60(closes)!!

        assertEquals(c.nextYearValue(grants, 2026, avg60), points.last().value, 1e-9)
    }

    @Test
    fun `evolution rises when the meli average rises`() {
        val closes = history(119, startPrice = 1_000.0, step = 10.0)
        val points = c.evolution(listOf(grant2022), 2026, closes)

        assertTrue(points.last().value > points.first().value)
    }

    @Test
    fun `evolution is flat when every close is the same`() {
        val points = c.evolution(listOf(grant2022), 2026, history(119))
        assertEquals(60, points.size)
        points.forEach { assertEquals(points.first().value, it.value, 1e-9) }
    }

    // -- Snapshot -----------------------------------------------------------

    @Test
    fun `snapshot without grants or without history is null`() {
        assertNull(c.snapshot(emptyList(), 2026, history(119)))
        assertNull(c.snapshot(listOf(grant2022), 2026, history(30)))
    }

    @Test
    fun `snapshot reports totals, per-grant breakdown and the average`() {
        // Flat history at 2_000 so avg60 is exactly 2_000 and the totals are known.
        val closes = history(119, startPrice = 2_000.0)
        val snapshot = c.snapshot(listOf(grant2022, grant2024), 2026, closes)!!

        assertEquals(2_000.0, snapshot.avg60, 1e-9)
        assertEquals(2, snapshot.grantCount)
        assertEquals(2, snapshot.installments)
        // One installment due next year for each grant.
        assertEquals(19_500.0 + 16_250.0, snapshot.total, 1e-6)
        assertEquals(snapshot.total, snapshot.grants.sumOf { it.value }, 1e-6)
        assertEquals(60, snapshot.evolution.size)
        assertFalse(snapshot.stale)
    }

    @Test
    fun `snapshot carries the stale flag through to the card state`() {
        val snapshot = c.snapshot(listOf(grant2022), 2026, history(119), stale = true, fetchedAt = 42L)!!
        assertTrue(snapshot.stale)
        assertEquals(42L, snapshot.fetchedAt)
    }
}
