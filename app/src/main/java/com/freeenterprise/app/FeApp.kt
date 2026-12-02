package com.freeenterprise.app

import android.app.Application

/**
 * Starts the on-disk log and records an uncaught crash there, so a tester's report can carry
 * the actual stack trace rather than a description of one.
 */
class FeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.start(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            AppLog.error("crash", "uncaught on ${thread.name}", error)
            previous?.uncaughtException(thread, error)
        }
    }
}
