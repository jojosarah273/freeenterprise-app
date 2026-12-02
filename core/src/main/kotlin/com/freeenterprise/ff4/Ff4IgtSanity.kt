package com.freeenterprise.ff4

/**
 * Whether an in-game time is worth recording.
 *
 * The clock lives in ordinary WRAM, and before the game initialises it those bytes hold
 * whatever boot or a text buffer left there. A build recorded 1553:56:25 for a two-minute
 * session: 5,594,185 seconds decodes to the bytes `49 5C 55`, which read as "I\U" - ASCII,
 * not a clock.
 *
 * Two rules catch that, and only those two:
 *
 *  - the game clock must have been seen advancing (a value that never moves is not a clock);
 *  - the value must be a time FF4 could display (its clock is 24-bit, ~4660 hours, and no run
 *    is close to the 100 hours accepted here).
 *
 * An earlier version also capped IGT by the session's real time, on the theory that game time
 * cannot outrun fast-forward. That was wrong: RTA restarts with "Reset clock", freezes while
 * the app is closed, and a resumed save arrives with its IGT already earned, so a perfectly
 * honest two-hour IGT can sit next to a ten-minute RTA - which is how a finished seed failed to
 * record. Real time is reported for context, never used to reject a finish.
 */
object Ff4IgtSanity {

    /** FF4's clock tops out far above this, and no run lasts it. */
    const val MAX_SECONDS = 100L * 3600

    fun plausible(igtSeconds: Long, clockIsRunning: Boolean): Boolean =
        clockIsRunning && igtSeconds in 1..MAX_SECONDS
}
