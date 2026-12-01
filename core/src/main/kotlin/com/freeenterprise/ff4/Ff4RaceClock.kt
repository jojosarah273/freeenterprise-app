package com.freeenterprise.ff4

/**
 * The two numbers shown during a run: IGT, the ROM's own clock, and RTA, real time.
 *
 * RTA is accumulated monotonic time while the play screen is in the foreground. Whether the
 * emulator itself is paused makes no difference: pausing to think must not buy free time, so
 * opening the app's own menu or the checks tracker keeps the clock running. Only leaving the
 * app stops it, and a game reset, a core reset or a save-state load never clears it - a reset
 * you were forced into still counts.
 *
 * [reset] is the one thing that starts a fresh attempt.
 *
 * Pure by design: the caller supplies monotonic milliseconds and the IGT it read from the ROM,
 * so the whole thing is testable without an emulator.
 */
class Ff4RaceClock {

    /** IGT, in seconds, as last read from the ROM. */
    var igtSeconds: Long = 0L
        private set

    /** IGT at the moment this attempt began. */
    var igtAtStartSeconds: Long = 0L
        private set

    /** How many times the game went back to an earlier clock (reset or state load). */
    var restarts: Int = 0
        private set

    private var bankedMs = 0L
    /**
     * Extra milliseconds fast-forward has bought: while it is on, the game consumes
     * [fastForwardMultiplier] seconds per real second, so FTA = RTA + this.
     */
    private var bankedFastMs = 0L
    private var fastForward = false
    private var anchorMonoMs = 0L
    private var visible = false
    private var started = false
    private var finishedMs: Long? = null

    /**
     * How many game seconds pass per real second while fast-forward is held. The platforms
     * differ (the phone runs 3x, the desktop 4x), so the caller states it rather than the
     * clock assuming one.
     */
    var fastForwardMultiplier: Int = 3

    /** Fast-forward is on: the extra time starts accruing from this moment. */
    fun setFastForward(on: Boolean, monoMs: Long) {
        if (on == fastForward) return
        // Close the interval under the old rate before switching, or the time spent in it
        // would be dropped from both clocks when the anchor moves.
        if (started && finishedMs == null && visible) {
            bankFast(monoMs)
            bankedMs += (monoMs - anchorMonoMs).coerceAtLeast(0L)
        }
        fastForward = on
        anchorMonoMs = monoMs
    }

    val isFastForwarding: Boolean get() = fastForward

    private fun bankFast(monoMs: Long) {
        if (!fastForward) return
        val extra = (monoMs - anchorMonoMs).coerceAtLeast(0L) * (fastForwardMultiplier - 1)
        if (extra > 0) bankedFastMs += extra
    }

    val hasStarted: Boolean get() = started
    val isFinished: Boolean get() = finishedMs != null

    /** RTA at the finish, or null while the attempt is still going. */
    val finishedElapsedMs: Long? get() = finishedMs

    /** Begin the attempt: called on the first frame after the screen is shown. */
    fun begin(monoMs: Long, igt: Long) {
        if (started && finishedMs == null) return
        bankedMs = 0L
        bankedFastMs = 0L
        finishedFastMs = null
        anchorMonoMs = monoMs
        igtAtStartSeconds = igt
        igtSeconds = igt
        restarts = 0
        started = true
        finishedMs = null
        visible = true
    }

    /**
     * Resume an attempt whose total was persisted before the app went away, so leaving the
     * app freezes the clock rather than losing it. Marks the attempt as started, which also
     * stops [begin] from zeroing the banked time on the next frame.
     */
    fun adoptBanked(bankedMs: Long, bankedFastMs: Long = 0L) {
        this.bankedMs = bankedMs.coerceAtLeast(0L)
        this.bankedFastMs = bankedFastMs.coerceAtLeast(0L)
        anchorMonoMs = 0L
        visible = false
        started = true
        finishedMs = null
    }

    /**
     * True once the ROM clock has been seen to advance. Before the game starts the bytes
     * hold whatever the boot left there, so the display waits for movement rather than
     * showing a number that does not mean anything yet.
     */
    var igtIsLive = false
        private set

    private var lastIgtSample = -1L

    /** A game reset or state load: IGT jumps backwards. RTA is deliberately untouched. */
    fun observeIgt(igt: Long) {
        if (started && igt < igtSeconds) restarts++
        // Polls are a second apart, so an increase means the game clock is running.
        if (!igtIsLive && lastIgtSample >= 0 && igt > lastIgtSample) igtIsLive = true
        lastIgtSample = igt
        igtSeconds = igt
    }

    /** The play screen came to the foreground: continue accumulating from here. */
    fun onVisible(monoMs: Long) {
        if (visible) return
        visible = true
        anchorMonoMs = monoMs
    }

    /** The play screen left the foreground: stop the clock and bank what it earned. */
    fun onHidden(monoMs: Long) {
        if (!visible) return
        if (started && finishedMs == null) {
            bankFast(monoMs)
            bankedMs += (monoMs - anchorMonoMs).coerceAtLeast(0L)
        }
        visible = false
    }

    /** RTA in milliseconds: banked time plus the current open interval, if any. */
    fun elapsedMs(monoMs: Long): Long {
        if (finishedMs != null) return finishedMs!!
        if (!started) return 0L
        if (!visible) return bankedMs
        return bankedMs + (monoMs - anchorMonoMs).coerceAtLeast(0L)
    }

    /**
     * FTA: RTA plus the extra the game gained while fast-forward was held. With
     * fast-forward off it equals RTA, which is what makes it readable at a glance.
     */
    fun fastElapsedMs(monoMs: Long): Long {
        if (finishedMs != null) return finishedFastMs ?: finishedMs!!
        if (!started) return 0L
        var total = bankedFastMs
        if (visible) {
            val open = (monoMs - anchorMonoMs).coerceAtLeast(0L)
            total += if (fastForward) open * (fastForwardMultiplier - 1) else 0L
        }
        return elapsedMs(monoMs) + total
    }

    /** A fresh attempt: both numbers start again from here. */
    fun reset(monoMs: Long, igt: Long) {
        bankedMs = 0L
        bankedFastMs = 0L
        finishedFastMs = null
        fastForward = false
        anchorMonoMs = monoMs
        igtAtStartSeconds = igt
        igtSeconds = igt
        restarts = 0
        started = true
        finishedMs = null
        visible = true
        igtIsLive = false
        lastIgtSample = -1L
    }

    /** Freeze RTA and FTA. A second finish is ignored, so a double A press cannot lose it. */
    fun finish(monoMs: Long) {
        if (!started || finishedMs != null) return
        finishedFastMs = fastElapsedMs(monoMs)
        finishedMs = elapsedMs(monoMs)
        visible = false
    }

    private var finishedFastMs: Long? = null

    companion object {
        /**
         * H:MM:SS with hours uncapped. The ROM's clock carries hours in two bytes, so a long
         * run can pass 99 without wrapping, and the display must not pretend otherwise.
         */
        fun format(totalSeconds: Long): String {
            val s = totalSeconds.coerceAtLeast(0L)
            val hours = s / 3600
            val minutes = (s % 3600) / 60
            val seconds = s % 60
            return "%d:%02d:%02d".format(hours, minutes, seconds)
        }

        fun formatMs(totalMs: Long): String = format(totalMs.coerceAtLeast(0L) / 1000)

        /**
         * Compact form for the seed list: `M:SS`, or `H:MM:SS` once an hour has passed.
         *
         * A run lasting an hour is rare enough that the extra field would spend space every
         * row to save an alignment once; pad the result if a column needs it.
         */
        fun formatShort(totalSeconds: Long): String {
            val s = totalSeconds.coerceAtLeast(0L)
            val hours = s / 3600
            val minutes = (s % 3600) / 60
            val seconds = s % 60
            return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
            else "%d:%02d".format(minutes, seconds)
        }

        /**
         * The game clock, from the four bytes at WRAM `$16A3`–`$16A6`.
         *
         * Measured on a running save by stepping frames and dumping WRAM:
         *
         *   $16A3  frame counter within the current second - ticks every frame, wraps at 60
         *   $16A4  total seconds, low byte
         *   $16A5  total seconds, high byte
         *   $16A6  total seconds, third byte
         *
         * So the clock is ONE 24-bit second counter, not separate second/minute/hour
         * fields: observed 59 -> 60 -> 61 without wrapping, and 255 -> (0,1) at 256 s.
         * Decoding it as fields put minutes where hours belong, which is why the first
         * clock read wrong. DrawTime divides this same 16-bit value by 60 twice to get
         * hours and minutes, which only works if it is total seconds.
         */
        fun igtFromClockBytes(frames: Int, secondsLow: Int, secondsHigh: Int, secondsHigh2: Int): Long =
            (secondsLow and 0xFF).toLong() or
                ((secondsHigh and 0xFF).toLong() shl 8) or
                ((secondsHigh2 and 0xFF).toLong() shl 16)

        /** The frame byte, kept only so callers can see the clock is ticking. */
        fun isFrameByteAdvancing(before: Int, after: Int): Boolean =
            (after and 0xFF) != (before and 0xFF)
    }
}
