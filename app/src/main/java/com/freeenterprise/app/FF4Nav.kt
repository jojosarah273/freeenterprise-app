package com.freeenterprise.app

/**
 * Where a screen should land when the one above it closes.
 *
 * The FF4 menus used to behave like a history stack: leaving Generate dropped the player
 * back on the seed's action menu, so
 *
 *     seeds -> seed actions -> generate -> play
 *
 * had to be unwound step by step, even though steps in the middle no longer mattered.
 * Screens now declare the anchor they belong to, and coming back collapses the chain to
 * it: leaving Generate or Play always puts you on the seed list, never halfway down it.
 *
 * A one-shot value rather than a stack, deliberately. Anything more would be the same
 * history problem in a new shape.
 */
object FF4Nav {

    const val ANCHOR_SEED_LIST = "seeds"
    const val ANCHOR_MAIN = "main"

    private var pending: String? = null

    /** The screen below should show [anchor] when it resumes. */
    fun returnTo(anchor: String) {
        pending = anchor
    }

    /** Take the pending anchor, if any. Called by the screen being returned to. */
    fun consume(): String? {
        val anchor = pending
        pending = null
        return anchor
    }

    /** Drop a stale anchor, e.g. when a screen is left by some other route. */
    fun clear() {
        pending = null
    }
}
