package com.freeenterprise.app

import android.content.Context
import java.io.File

/**
 * The randomizer engines this build carries.
 *
 * Each engine is a fully self-contained directory - its own FreeEnt, f4c, pyaes,
 * any data it needs (GOLBEZ carries golbez_reference/), and its own compiled
 * flag-editor spec and presets. Nothing crosses between them: the editor shows the
 * selected engine's rows, validation runs against the selected engine's own
 * FlagSet, and the seed records which engine built it.
 *
 * Gale is the default in every build. GOLBEZ is bundled but never chosen for you: it is a
 * fork that replaces FuSoYa with a playable Golbez, so a player who wants plain randomizer
 * play never has to meet it, and choosing it is a deliberate act on the Generate screen.
 */
object Engines {

    class Engine(
        /** Stable id, stored in seed metadata and EditorPrefs. */
        val id: String,
        /** What the Engine row and the picker show. */
        val display: String,
        /** The asset directory bundled in the APK. */
        val assetDir: String,
        /** Where it is extracted in app storage. */
        val dirName: String,
        /** One line for the engine picker, so the choice is informed rather than guessed. */
        val note: String,
    )

    val gale = Engine(
        id = "gale",
        display = "4.7.0-Gale",
        assetDir = "python_ext",
        dirName = "python_ext",
        note = "the randomizer, default",
    )

    val golbez = Engine(
        id = "golbez",
        display = "4.6.0-Golbez",
        assetDir = "engine_golbez",
        dirName = "engine_golbez",
        note = "fork: FuSoYa replaced by a playable Golbez",
    )

    val all: List<Engine> = listOf(gale, golbez)

    fun byId(id: String): Engine = all.firstOrNull { it.id == id } ?: gale

    /**
     * The selected engine, or null when the stored id is unknown or its directory is
     * missing. Generation uses this rather than [byId]: silently generating with Gale
     * when Golbez was selected is exactly the kind of engine mix-up that produces a
     * seed nobody can reproduce.
     */
    fun selectedOrNull(context: Context): Engine? {
        val id = EditorPrefs.engine(context)
        val engine = all.firstOrNull { it.id == id } ?: return null
        return if (dir(context, engine.id).resolve("FreeEnt").exists()) engine else null
    }

    /** Back to the default engine: a fresh seed must never inherit the last choice. */
    fun resetToDefault(context: Context) = EditorPrefs.setEngine(context, gale.id)

    fun selected(context: Context): Engine = byId(EditorPrefs.engine(context))

    fun dir(context: Context, id: String): File = File(context.filesDir, byId(id).dirName)

    /**
     * The flag-editor spec for the selected engine. Gale's is an app asset that an
     * in-place engine update may replace; the others live beside their engine.
     */
    fun specJson(context: Context, id: String): String =
        if (id == gale.id) {
            AppContent.read(context, "spec/ui_spec.json")
        } else {
            File(dir(context, id), "assets/ui_spec.json").readText()
        }

    /** Same, for presets. Both engines' files are the site's format. */
    fun presetsJson(context: Context, id: String): String =
        if (id == gale.id) {
            AppContent.read(context, "presets/presets.json")
        } else {
            File(dir(context, id), "assets/presets.json").readText()
        }
}
