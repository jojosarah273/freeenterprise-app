package com.freeenterprise.app

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/**
 * Opens the app.
 *
 * This used to choose between the FF4 menu shell and a classic screen set, from a preference the
 * Settings screen no longer offers. An install that had picked "classic" could therefore still boot
 * into it with no way back, so the choice is gone: there is one UI.
 */
class RouterActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Every launch starts with a clean flagset.
        FlagSession.clear()
        startActivity(Intent(this, FF4MainActivity::class.java))
        finish()
    }
}
