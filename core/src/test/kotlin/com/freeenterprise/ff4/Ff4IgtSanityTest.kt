package com.freeenterprise.ff4

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule that keeps a garbage clock out of a seed's record, without rejecting an honest run.
 */
class Ff4IgtSanityTest {

    @Test
    fun rejectsTheRecordedGarbage() {
        // 1553:56:25 = 5,594,185 s, from a session of about two minutes.
        assertFalse(Ff4IgtSanity.plausible(5_594_185, clockIsRunning = true))
    }

    @Test
    fun acceptsAnOrdinaryRun() {
        assertTrue(Ff4IgtSanity.plausible(1_800, clockIsRunning = true))
        assertTrue(Ff4IgtSanity.plausible(2 * 3600, clockIsRunning = true))
    }

    @Test
    fun acceptsALongRunEvenWhenRealTimeIsSmall() {
        // The bug this rule was rewritten for: RTA restarts with "Reset clock", freezes while
        // the app is closed, and a resumed save carries its IGT, so IGT may far exceed RTA.
        assertTrue("2h IGT with 10 min RTA is a real finish", Ff4IgtSanity.plausible(2 * 3600, true))
    }

    @Test
    fun rejectsAClockThatNeverRan() {
        assertFalse("before the clock advances the bytes mean nothing",
            Ff4IgtSanity.plausible(120, clockIsRunning = false))
        assertFalse(Ff4IgtSanity.plausible(0, clockIsRunning = true))
        assertFalse(Ff4IgtSanity.plausible(-5, clockIsRunning = true))
    }

    @Test
    fun rejectsTheAbsurd() {
        assertFalse(Ff4IgtSanity.plausible(Ff4IgtSanity.MAX_SECONDS + 1, true))
        assertTrue(Ff4IgtSanity.plausible(Ff4IgtSanity.MAX_SECONDS, true))
    }
}
