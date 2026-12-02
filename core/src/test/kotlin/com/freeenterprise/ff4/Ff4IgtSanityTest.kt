package com.freeenterprise.ff4

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule that keeps a garbage clock out of a seed's record. The failing case is real: a
 * two-minute session recorded 1553:56:25 because WRAM held text instead of a clock.
 */
class Ff4IgtSanityTest {

    @Test
    fun rejectsTheRecordedGarbage() {
        // 1553:56:25 = 5,594,185 s, from a session of about two minutes.
        assertFalse(Ff4IgtSanity.plausible(5_594_185, realSeconds = 120, rate = 3, clockIsRunning = true))
    }

    @Test
    fun acceptsAnOrdinaryRun() {
        assertTrue(Ff4IgtSanity.plausible(1_800, realSeconds = 1_900, rate = 3, clockIsRunning = true))
        assertTrue("fast-forward can make game time exceed real time",
            Ff4IgtSanity.plausible(5_000, realSeconds = 1_900, rate = 3, clockIsRunning = true))
    }

    @Test
    fun rejectsAClockThatNeverRan() {
        assertFalse("before the clock advances the bytes mean nothing",
            Ff4IgtSanity.plausible(120, realSeconds = 300, rate = 3, clockIsRunning = false))
        assertFalse(Ff4IgtSanity.plausible(0, realSeconds = 300, rate = 3, clockIsRunning = true))
    }

    @Test
    fun rejectsTheImpossibleAndTheAbsurd() {
        assertFalse("beyond the session's ceiling", Ff4IgtSanity.plausible(3_000, realSeconds = 60, rate = 3, clockIsRunning = true))
        assertFalse("beyond a hundred hours", Ff4IgtSanity.plausible(Ff4IgtSanity.MAX_SECONDS + 1, 1_000_000, 3, true))
        assertTrue("exactly at the ceiling is still fine", Ff4IgtSanity.plausible(780, realSeconds = 60, rate = 3, clockIsRunning = true))
    }
}
