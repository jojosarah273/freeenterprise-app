package com.freeenterprise.ff4

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The race clock's rules, all device-free. The one that matters most is
 * [pausedTimeStillCounts]: pausing must not buy free time in a race.
 */
class Ff4RaceClockTest {

    @Test
    fun startsAtZeroAndAccruesWhileVisible() {
        val c = Ff4RaceClock()
        c.begin(monoMs = 1_000, igt = 0)
        assertEquals(0L, c.elapsedMs(1_000))
        assertEquals(5_000L, c.elapsedMs(6_000))
        assertEquals("0:00:05", Ff4RaceClock.formatMs(c.elapsedMs(6_000)))
    }

    @Test
    fun pausedTimeStillCounts() {
        // The emulator being paused is invisible to this clock on purpose: the play screen is
        // still in the foreground, so time keeps running. No free thinking.
        val c = Ff4RaceClock()
        c.begin(monoMs = 0, igt = 10)
        val afterTenMinutesPaused = c.elapsedMs(600_000)
        assertEquals(600_000L, afterTenMinutesPaused)
        assertEquals("0:10:00", Ff4RaceClock.formatMs(afterTenMinutesPaused))
    }

    @Test
    fun leavingTheAppFreezesAndReturningResumes() {
        val c = Ff4RaceClock()
        c.begin(monoMs = 0, igt = 0)
        c.onHidden(monoMs = 10_000)          // banked 10 s
        assertEquals(10_000L, c.elapsedMs(70_000))   // backgrounded for a minute: no change
        c.onVisible(monoMs = 70_000)
        assertEquals(15_000L, c.elapsedMs(75_000))   // five more seconds of play
    }

    @Test
    fun gameResetKeepsRtaAndCountsTheRestart() {
        val c = Ff4RaceClock()
        c.begin(monoMs = 0, igt = 3_600)
        c.observeIgt(4_000)
        c.observeIgt(1_200)                  // reset: reloaded a save with an older clock
        assertEquals(1, c.restarts)
        assertEquals("a forced reset must not refund time", 9_000L, c.elapsedMs(9_000))
    }

    @Test
    fun earlierClockIsCountedOnce() {
        val c = Ff4RaceClock()
        c.begin(monoMs = 0, igt = 100)
        c.observeIgt(50)
        c.observeIgt(60)                     // moving forward again is not a restart
        assertEquals(1, c.restarts)
    }

    @Test
    fun explicitResetStartsAFreshAttempt() {
        val c = Ff4RaceClock()
        c.begin(monoMs = 0, igt = 0)
        c.observeIgt(500)
        c.observeIgt(10)                     // one restart so far
        c.reset(monoMs = 20_000, igt = 0)
        assertEquals(0L, c.elapsedMs(20_000))
        assertEquals(0, c.restarts)
        assertEquals(0L, c.igtAtStartSeconds)
    }

    @Test
    fun finishFreezesAndIgnoresASecondFinish() {
        val c = Ff4RaceClock()
        c.begin(monoMs = 0, igt = 0)
        c.finish(monoMs = 30_000)
        assertEquals(30_000L, c.finishedElapsedMs)
        c.finish(monoMs = 90_000)
        assertEquals("the first finish is the one that counts", 30_000L, c.finishedElapsedMs)
        assertEquals(30_000L, c.elapsedMs(999_000))
        assertTrue(c.isFinished)
    }

    @Test
    fun notStartedYet() {
        val c = Ff4RaceClock()
        assertFalse(c.hasStarted)
        assertEquals(0L, c.elapsedMs(5_000))
    }

    @Test
    fun beginIsIdempotentSoRedrawsDoNotRestartTheClock() {
        val c = Ff4RaceClock()
        c.begin(monoMs = 0, igt = 0)
        c.begin(monoMs = 5_000, igt = 0)      // e.g. a second surfaceCreated
        assertEquals(8_000L, c.elapsedMs(8_000))
    }

    @Test
    fun formatsHoursWithoutWrapping() {
        assertEquals("0:00:00", Ff4RaceClock.format(0))
        assertEquals("0:00:59", Ff4RaceClock.format(59))
        assertEquals("1:00:00", Ff4RaceClock.format(3_600))
        assertEquals("99:59:59", Ff4RaceClock.format(99 * 3600 + 59 * 60 + 59))
        assertEquals("123:04:05", Ff4RaceClock.format(123 * 3600 + 4 * 60 + 5))
    }

    @Test
    fun decodesTheRomsFourBytesAsBinary() {
        // seconds, minutes, hours, hours-high - binary, not BCD
        assertEquals(3_661L, Ff4RaceClock.igtFromWram(seconds = 1, minutes = 1, hours = 1, hoursHigh = 0))
        assertEquals(59L, Ff4RaceClock.igtFromWram(seconds = 59, minutes = 0, hours = 0, hoursHigh = 0))
        // 0x0100 hours = 256 h: the high byte is honoured rather than wrapping at 99
        assertEquals(256L * 3600, Ff4RaceClock.igtFromWram(0, 0, 0, 1))
    }
}
