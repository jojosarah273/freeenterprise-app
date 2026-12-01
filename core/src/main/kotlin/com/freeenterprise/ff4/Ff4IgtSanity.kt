package com.freeenterprise.ff4

/**
 * Whether an in-game time is worth recording.
 *
 * The clock lives in ordinary WRAM, and before the game initialises it those bytes hold
 * whatever boot or a text buffer left there. A build recorded 1553:56:25 for a two-minute
 * session: 5,594,185 seconds decodes to the bytes `49 5C 55`, which read as "I\U" - ASCII,
 * not a clock. Two rules catch that without rejecting any real run:
 *
 *  - the game clock must have been seen advancing (a value that never moves is not a clock);
 *  - the value must fit inside the time the session could possibly have produced. Game time
 *    advances at most [rate] seconds per real second (fast-forward), so a value beyond that,
 *    plus a generous margin for the time before the poll started, cannot be real.
 */
object Ff4IgtSanity {

    /** FF4's own clock cannot show more than this, and no run lasts it either. */
    const val MAX_SECONDS = 100L * 3600

    /** Slack for the gap between the game starting and the first 1 Hz poll. */
    const val MARGIN_SECONDS = 600L

    fun plausible(igtSeconds: Long, realSeconds: Long, rate: Int, clockIsRunning: Boolean): Boolean {
        if (!clockIsRunning) return false
        if (igtSeconds <= 0) return false
        if (igtSeconds > MAX_SECONDS) return false
        val ceiling = realSeconds.coerceAtLeast(0L) * rate.coerceAtLeast(1) + MARGIN_SECONDS
        return igtSeconds <= ceiling
    }
}
