package com.freeenterprise.app

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A plain-text log a player can actually find and send us.
 *
 * Bug reports from a beta arrive as "it doesn't work". App-private storage is invisible
 * without Shizuku or root, and there is no telemetry by design, so the log goes where the
 * seeds already are: `FF4_FE/logs/freeenterprise.log` - the folder the player is already
 * told to look in, and one the existing FileProvider can share from.
 *
 * It records facts needed to reproduce a report - app build, engine, storage mode, seed,
 * flags, and the engine's own error text - and never game data, personal data or the
 * contents of a ROM. It rotates at half a megabyte so it cannot grow without bound.
 */
object AppLog {

    private const val NAME = "freeenterprise.log"
    private const val MAX_BYTES = 512 * 1024
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    private var logFile: File? = null

    /** Where the log lives for this install, or null before [start]. */
    fun path(): File? = logFile

    /** Start logging: resolves the folder, rotates if needed, and writes a header. */
    @Synchronized
    fun start(context: Context) {
        val dir = try {
            File(RomLibrary.folder(context), "logs").apply { mkdirs() }
        } catch (_: Exception) {
            File(context.filesDir, "logs")   // last resort, still shareable through files-path
        }
        val file = File(dir, NAME)
        logFile = file
        if (file.exists() && file.length() > MAX_BYTES) {
            val old = File(dir, "freeenterprise.1.log")
            old.delete()
            file.renameTo(old)
        }
        val engine = try {
            Engines.selected(context).display
        } catch (_: Exception) {
            "unknown"
        }
        val engineBuild = try {
            val marker = File(context.filesDir, "python_ext/.engine_version")
            if (marker.exists()) marker.readText().trim() else "not extracted"
        } catch (_: Exception) {
            "unknown"
        }
        write(
            "==== app start ====",
            "version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "device ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "storage ${if (RomLibrary.usingFallback(context)) "app fallback" else RomLibrary.folder(context).absolutePath}",
            "engine $engine · extracted build $engineBuild",
            "log ${file.absolutePath}",
        )
    }

    fun event(tag: String, message: String) = write(tag, message)

    fun error(tag: String, message: String, t: Throwable? = null) = write(
        tag,
        message + if (t != null) "\n${t.javaClass.simpleName}: ${t.message}\n${t.stackTraceToString()}" else "",
    )

    @Synchronized
    private fun write(vararg lines: String) {
        val file = logFile ?: return
        val text = buildString {
            for (line in lines) {
                append(stamp.format(Date())).append(' ').append(line).append('\n')
            }
        }
        try {
            file.appendText(text)
        } catch (_: Exception) {
            // A log that cannot be written must never affect play.
        }
    }
}
