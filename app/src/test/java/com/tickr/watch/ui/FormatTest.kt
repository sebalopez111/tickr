package com.tickr.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatTest {

    @Test
    fun `USD parser accepts decimal dot and comma`() {
        assertEquals(1_700.5, parseUsd("1700.50")!!, 0.0)
        assertEquals(1_700.5, parseUsd("1700,50")!!, 0.0)
    }

    @Test
    fun `USD parser keeps comma grouping and period decimals`() {
        assertEquals(1_200.5, parseUsd("1,200.50")!!, 0.0)
        assertEquals(120_000.0, parseUsd("120,000")!!, 0.0)
    }

    @Test
    fun `USD parser rejects invalid values`() {
        assertNull(parseUsd(""))
        assertNull(parseUsd("not a number"))
    }
}
