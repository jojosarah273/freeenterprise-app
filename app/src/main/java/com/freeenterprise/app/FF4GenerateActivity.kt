package com.freeenterprise.app

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import com.freeenterprise.ff4.Ff4Action
import com.freeenterprise.ff4.Ff4Rows
import com.freeenterprise.app.ff4ui.FF4Dialog
import com.freeenterprise.app.ff4ui.FF4Menu
import com.freeenterprise.app.ff4ui.FF4MenuActivity
import com.freeenterprise.app.ff4ui.FF4ProgressOverlay
import com.freeenterprise.app.ff4ui.GameIcons
import com.freeenterprise.app.ff4ui.FF4Theme
import org.json.JSONObject

/**
 * "Generate Seed": shows the current flagset (kept in FlagSession, so it
 * survives menu navigation), allows preset / flag / seed edits, then runs the
 * randomizer and drops the ROM + metadata into FF4_FE.
 */
class FF4GenerateActivity : FF4MenuActivity() {

    private lateinit var engine: SeedEngine
    private var engineReady = false
    private var firstCheckDone = false
    /** Engine unpack and the first validation are still in flight: draw a note, not a menu. */
    private var loading = true
    private var generating = false
    private var syncToken = 0
    private var lastValid: Boolean? = null
    private var lastError: String? = null

    private var progressOverlay: FF4ProgressOverlay? = null
    private var progressFile: java.io.File? = null
    private val progressHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var progressStartedAt = 0L
    private val progressPoller = object : Runnable {
        override fun run() {
            val overlay = progressOverlay ?: return
            val file = progressFile
            val elapsed = (System.currentTimeMillis() - progressStartedAt) / 1000
            var pct = overlayPct
            var stage = overlayStage
            var detail = overlayDetail
            try {
                if (file != null && file.exists()) {
                    val parts = file.readText().split("\n")
                    if (parts.isNotEmpty()) {
                        parts.getOrNull(0)?.trim()?.toIntOrNull()?.let { pct = it }
                        parts.getOrNull(1)?.let { stage = it.trim() }
                        parts.getOrNull(2)?.let { detail = it.trim() }
                    }
                }
            } catch (_: Exception) {
            }
            overlayPct = pct; overlayStage = stage; overlayDetail = detail
            overlay.update(pct, stage, detail, elapsed)
            progressHandler.postDelayed(this, 200)
        }
    }
    private var overlayPct = 0
    private var overlayStage = ""
    private var overlayDetail = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = SeedEngine(this) {}
        // The engine handoff is applied BEFORE the first validation. The unpack callback can
        // answer before onResume does, and then a Golbez flag string ("Conly:golbez") would be
        // read by whichever engine happened to be selected - which is exactly how
        // "invalid flags: conlygolbez" appeared while the Golbez engine was the right one.
        applyEngineHandoff()
        engine.ensureExtracted(
            onDone = {
                engineReady = true
                // A check that ran before the engine was unpacked returned early, so run it
                // again now that the flags can actually be read.
                checkFlags()
                endLoadingIfReady()
            },
            onError = {
                loading = false
                setStatus("Engine unpack failed: $it", FF4Theme.PINK)
            }
        )
        // A stuck engine must not leave the note up for ever.
        progressHandler.postDelayed(
            {
                if (loading) {
                    loading = false
                    firstCheckDone = true
                    setStatus("Engine did not answer \u2014 go back and reopen.", FF4Theme.PINK)
                    refresh()
                }
            },
            12_000,
        )
        refresh()
    }

    override fun onResume() {
        super.onResume()
        applyEngineHandoff()
        refresh()
    }

    /**
     * A "New seed with these flags" handoff carries the seed's engine; switch to it before
     * anything is validated, so the flags meet their own vocabulary. One-shot: the first
     * caller consumes it, which is why both onCreate and onResume can ask.
     */
    private fun applyEngineHandoff() {
        FlagSession.engineOverride()?.let { id ->
            if (Engines.byId(id).id != id) {
                // Not bundled in this build: say so rather than silently using Gale.
                setStatus("That seed's engine is not bundled in this build.", FF4Theme.PINK)
            } else if (id != EditorPrefs.engine(this)) {
                EditorPrefs.setEngine(this, id)
                setStatus(
                    "Engine: ${Engines.byId(id).display} (this seed's ruleset)", FF4Theme.YELLOW,
                )
            }
            FlagSession.setEngineOverride(null)
        }
    }

    private fun refresh() {
        // A late engine answer must never rebuild a menu the player has opened...
        if (menuLayer.isNotEmpty() && menuLayer != "main") return
        // ...but the check itself always runs. That is the rule the earlier deadlock broke:
        // loading waits for the first answer, so the answer must be requested regardless of
        // whether we are loading. Only the *rendering* is gated.
        if (loading) showLoadingNote() else showMenu()
        checkFlags()
    }

    /**
     * Nothing to point the cursor at while the engine and the flags are still arriving.
     * Back still works, so a stuck screen is never a trap.
     */
    private fun showLoadingNote() {
        menu.visibility = View.GONE
        setStatus("Loading engine and flags\u2026", FF4Theme.GREY)
        setHint("")
    }

    /** Loading ends when the engine is ready AND the first validation has answered. */
    private fun endLoadingIfReady() {
        if (!loading) return
        if (!engineReady || !firstCheckDone) return
        loading = false
        refresh()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (loading && keyCode != KeyEvent.KEYCODE_BACK && keyCode != KeyEvent.KEYCODE_BUTTON_B) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun currentFlags() = FlagSession.flags()
    private fun currentSeed() = FlagSession.seed()

    private fun showMenu() {
        menu.visibility = View.VISIBLE
        val flags = currentFlags()
        val seed = currentSeed()
        val preset = FlagSession.presetName()
        setHint("A  Select      B  Back")
        val rows = Ff4Rows.generate(
            presetName = preset,
            flagsSet = flags.isNotBlank(),
            seedName = seed,
            valid = lastValid != false,
            engineName = Engines.selected(this).display,
        )
        submitMenu("generate", rows.toMenuItems()) { i ->
            when (rows.getOrNull(i)?.action) {
                Ff4Action.CHOOSE_ENGINE -> showEnginePicker()
                Ff4Action.CHOOSE_PRESET ->
                    startActivity(Intent(this, FF4PresetActivity::class.java))
                Ff4Action.CHOOSE_FLAGS -> startActivity(
                    Intent(this, FF4FlagEditorActivity::class.java)
                        .putExtra("flags", currentFlags())
                )
                Ff4Action.EDIT_SEED_NAME -> editSeed()
                Ff4Action.RUN_GENERATION -> generate()
                Ff4Action.BACK -> finish()
                else -> Unit
            }
        }
    }

    /** Set by the sanitiser so the status line can explain any translation. */
    private var flagNote: String? = null

    private fun checkFlags() {
        val raw = currentFlags()
        if (raw.isBlank()) {
            lastValid = true
            lastError = null
            firstCheckDone = true
            endLoadingIfReady()
            setStatus("Flags: none yet — choose a preset or open the flag editor.", FF4Theme.YELLOW)
            return
        }
        if (!engineReady) {
            setStatus("Flags: $raw\n(engine starting…)", FF4Theme.WHITE)
            return
        }
        // Say what is set straight away: waiting for the engine's answer left the window
        // showing "none yet" while the rows below already carried the flags.
        setStatus("Flags: $raw\nChecking\u2026", FF4Theme.WHITE)
        val token = ++syncToken

        // Presets and saved flagsets are often written against an older flag spec,
        // so translate/drop before validating rather than showing an error.
        engine.sanitizeFlags(raw) { sanitised ->
            runOnUiThread {
                if (token != syncToken) return@runOnUiThread
                try {
                    val o = JSONObject(sanitised)
                    if (o.optString("status") == "ok") {
                        val canonical = o.optString("flags")
                        if (canonical != raw) FlagSession.setFlags(canonical)
                        val renamed = o.optJSONArray("renamed")
                        val dropped = o.optJSONArray("dropped")
                        flagNote = when {
                            (renamed != null && renamed.length() > 0) || (dropped != null && dropped.length() > 0) -> {
                                val from = buildList { if (renamed != null) for (i in 0 until renamed.length()) add(renamed.getJSONObject(i).optString("from")) }
                                val gone = buildList { if (dropped != null) for (i in 0 until dropped.length()) add(dropped.getString(i)) }
                                buildString {
                                    if (from.isNotEmpty()) append("updated flags for this version: ").append(from.joinToString(", "))
                                    if (gone.isNotEmpty()) {
                                        if (from.isNotEmpty()) append("  ·  ")
                                        append("dropped (no longer exist): ").append(gone.joinToString(", "))
                                    }
                                }
                            }
                            else -> null
                        }
                    }
                } catch (_: Exception) {
                }
                validateSanitised()
            }
        }
    }

    private fun validateSanitised() {
        val flags = currentFlags()
        if (flags.isBlank()) {
            firstCheckDone = true
            endLoadingIfReady()
            return
        }
        val token = ++syncToken
        engine.checkFlags(flags) { json ->
            runOnUiThread {
                if (token != syncToken) return@runOnUiThread
                try {
                    val o = JSONObject(json)
                    if (o.optString("status") != "ok") {
                        lastValid = false
                        lastError = o.optString("error")
                        setStatus("Flags error: $lastError", FF4Theme.PINK)
                        return@runOnUiThread
                    }
                    lastValid = o.optBoolean("valid", false)
                    val canonical = o.optString("flags")
                    FlagSession.setFlags(canonical)
                    val log = o.optJSONArray("log")
                    val firstMsg = if (log != null && log.length() > 0) {
                        log.getJSONObject(0).optString("message")
                    } else null
                    val note = flagNote?.let { "\n$it" } ?: ""
                    if (lastValid == true) {
                        setStatus("Flags: $canonical$note", FF4Theme.WHITE)
                    } else {
                        setStatus("Flags: $canonical$note\n✗ $firstMsg", FF4Theme.PINK)
                    }
                    firstCheckDone = true
                    showMenu()
                } catch (e: Exception) {
                    setStatus("Flag check failed: ${e.message}", FF4Theme.PINK)
                    firstCheckDone = true
                }
            }
        }
    }

    /** Choose a saved ruleset and load it into the current flagset. */
    private fun showFlagsetPicker() {
        val sets = FlagsetLibrary.list(this)
        if (sets.isEmpty()) {
            setStatus("No saved flagsets yet.\nBuild flags, then use Save Flagset.", FF4Theme.YELLOW)
            showMenu()
            return
        }
        setStatus("Saved flagsets", FF4Theme.WHITE)
        setHint("A  Load      B  Back")
        submitMenu("flagsets", sets.map { FF4Menu.Item(it.name, "ruleset") }) { i ->
            val set = sets.getOrNull(i) ?: return@submitMenu
            FlagSession.setFlags(set.flags)
            FlagSession.setPresetName(set.name)
            FlagSession.setSeed("")
            setStatus("Loaded flagset \"${set.name}\". Pick a seed and Generate.", FF4Theme.GREEN)
            showMenu()
            checkFlags()
        }
    }

    private fun saveFlagset() {
        val flags = currentFlags()
        if (flags.isBlank()) return
        val suggested = FlagSession.presetName().ifBlank { "My flagset" }
        val input = EditText(this).apply {
            setText(suggested)
            setSelection(text.length)
            FF4Theme.applyText(this@FF4GenerateActivity, this)
        }
        AlertDialog.Builder(this)
            .setTitle("Save Flagset")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().ifBlank { "My flagset" }
                FlagsetLibrary.save(this, name, flags)
                FlagSession.setPresetName(name)
                setStatus("Saved flagset \"$name\". It can be re-applied to any new seed.", FF4Theme.GREEN)
                showMenu()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Engine choice, as a menu layer like the flagset picker. Switching clears the
     * flag session: flags from one engine are mostly invalid on another, and
     * silently dropping them at generation would look like the app losing work.
     */
    private fun showEnginePicker() {
        val selected = Engines.selected(this)
        setStatus("Engine — options, presets and validation follow this choice.", FF4Theme.WHITE)
        setHint("A  Select      B  Back")
        submitMenu("engines", Engines.all.map { engine ->
            FF4Menu.Item(
                engine.display,
                if (engine.id == selected.id) "selected" else "",
                subtitle = engine.note,
            )
        }) { i ->
            val picked = Engines.all.getOrNull(i) ?: return@submitMenu
            if (picked.id == Engines.golbez.id && !EditorPrefs.golbezIntroSeen(this)) {
                // Said once, when it is first chosen: what it is, that it is not the default,
                // and that its behaviour comes from the fork rather than from the app.
                FF4Dialog.confirm(
                    this,
                    "Golbez engine",
                    "4.6.0-Golbez is a fork of the randomizer, not the randomizer: it\n" +
                        "replaces FuSoYa with a playable Golbez, changes his gear and\n" +
                        "level curve, and keeps one battle sprite for every slot.\n" +
                        "Seeds remember their engine; new seeds start on Gale again.",
                    yes = "Use Golbez",
                    no = "Cancel",
                    onYes = {
                        EditorPrefs.setGolbezIntroSeen(this)
                        EditorPrefs.setEngine(this, picked.id)
                        FlagSession.clear()
                        lastValid = null
                        setStatus(
                            "Engine: ${picked.display}\n" +
                                "Your flag selection was cleared - each engine has its own flags.",
                            FF4Theme.YELLOW,
                        )
                        showMenu()
                    },
                    onNo = { showEnginePicker() },
                )
                return@submitMenu
            }
            if (picked.id != selected.id) {
                EditorPrefs.setEngine(this, picked.id)
                FlagSession.clear()
                lastValid = null
                setStatus(
                    "Engine: ${picked.display}\n" +
                        "Your flag selection was cleared — each engine has its own flags.",
                    FF4Theme.YELLOW,
                )
            }
            showMenu()
        }
    }

    private fun editSeed() {
        val input = EditText(this).apply {
            setText(currentSeed())
            setSelection(text.length)
            FF4Theme.applyText(this@FF4GenerateActivity, this)
        }
        AlertDialog.Builder(this)
            .setTitle("Seed (10 letters/numbers, blank = random)")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                FlagSession.setSeed(input.text.toString().trim().uppercase())
                showMenu()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun generate() {
        if (generating) return
        // Refuse rather than fall back: generating on Gale after selecting Golbez (or
        // on a half-extracted engine) produces a seed that is not what was asked for.
        if (Engines.selectedOrNull(this) == null) {
            setStatus(
                "The selected engine is not ready.\nChoose an engine on this screen and try again.",
                FF4Theme.PINK,
            )
            return
        }
        if (!engineReady) {
            setStatus("Engine still starting…", FF4Theme.YELLOW)
            return
        }
        if (!RomStore.hasBaseRom(this)) {
            setStatus("Add your FF2 (US) base ROM first (main menu).", FF4Theme.PINK)
            return
        }
        if (currentFlags().isBlank()) {
            // The screen said "none set" and generated anyway, producing a seed from whatever
            // the engine defaults to - not what the player believed they were making.
            setStatus("Choose a preset or set some flags first.", FF4Theme.YELLOW)
            return
        }
        if (lastValid == false) {
            setStatus("Fix the logical flag errors before generating.", FF4Theme.PINK)
            return
        }
        generating = true
        AppLog.event(
            "generate",
            "engine=${Engines.selected(this).display} seed=${currentSeed().ifBlank { "(random)" }} " +
                "flags=${currentFlags().take(300)}",
        )
        setStatus("Generating — this can take up to a minute…", FF4Theme.YELLOW)
        setHint("Please wait…")
        // Modal progress window: nothing is usable during generation, so we
        // block the menus and show real engine progress instead.
        val overlay = FF4ProgressOverlay(this)
        overlay.title = "GENERATING SEED"
        progressOverlay = overlay
        progressFile = java.io.File(filesDir, "generation_progress.txt").also {
            try { it.delete() } catch (_: Exception) {}
        }
        overlayPct = 0; overlayStage = "Starting engine"; overlayDetail = ""
        addContentView(
            overlay,
            android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        overlay.show()
        progressStartedAt = System.currentTimeMillis()
        progressHandler.post(progressPoller)
        // Generate into app-private storage (always writable), then copy into
        // FF4_FE with Java I/O — more reliable than having Python write to
        // shared storage.
        engine.generate(
            currentFlags(),
            currentSeed(),
            // The Golbez engine's validated boot mode is quickstart (its lock spec
            // says so, and its own webui builds that way): the vanilla pregame
            // naming screen draws the starting character from a stale embedded
            // vanilla sheet the fork's lock does not cover. Gale is untouched.
            // The Golbez fork has no site deployment of its own, so it runs with its
            // native (unsalted) environment - that alone makes our ROMs byte-identical
            // to the fork's own tool for the same seed and flags.
            //
            // QUICKSTART MUST NOT BE SET. The fork initialises its character expansion
            // during the pregame screen (global names, per-slot character data); with
            // quickstart the screen is skipped, that initialisation never runs, and the
            // game falls back to vanilla actor data - which is exactly what "FuSoYa's
            // battle sprite in Golbez's palettes, field sprite gone mini" looked like.
            // The fork's own tool does not pass -q, and neither do we.
            if (Engines.selected(this).id == Engines.golbez.id) "{\"native_env\":true}" else "{}",
            progressPath = progressFile?.absolutePath,
        ) { json ->
            runOnUiThread { onGenerateResult(json) }
        }
    }

    private fun onGenerateResult(json: String) {
        generating = false
        progressHandler.removeCallbacks(progressPoller)
        progressOverlay?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        progressOverlay = null
        progressFile?.delete()
        progressFile = null
        try {
            val o = JSONObject(json)
            if (o.optString("status") != "ok") {
                setStatus("Generation failed: ${o.optString("error")}", FF4Theme.PINK)
                AppLog.error("generate", "failed: ${o.optString("error")}")
                showMenu()
                return
            }
            val seed = o.optString("seed")
            // Flags the engine dropped: the seed does NOT contain them, whatever the
            // editor showed, so the result screen has to say so.
            val droppedList = buildList {
                val arr = o.optJSONArray("dropped_flags")
                if (arr != null) for (k in 0 until arr.length()) add(arr.getString(k))
            }
            val droppedNote = if (droppedList.isEmpty()) "" else
                "\n\u26a0 engine ignored: " + droppedList.joinToString(", ")
            val sourcePath = o.optString("path")
            val verification = mutableListOf<String>()
            val v = o.optJSONArray("verification")
            if (v != null) for (i in 0 until v.length()) verification.add(v.getString(i))
            val flags = o.optString("flags")
            val source = java.io.File(sourcePath)

            if (!source.exists()) {
                setStatus("Engine finished but the ROM file is missing:\n$sourcePath", FF4Theme.PINK)
                showMenu()
                return
            }

            // The Golbez engine defines correctness itself, in the manifest it ships
            // with (LOCKED_MANIFEST.json - the same spec verify_golbez_lock.py uses).
            // Run it here so every seed proves itself on the phone that will play it,
            // rather than trusting a host-side check.
            var lockNote = ""
            if (Engines.selected(this).id == Engines.golbez.id) {
                when (val lock = GolbezLock.verify(this, source)) {
                    null -> lockNote = "\nGolbez lock: reference data not bundled"
                    else -> lockNote = if (lock.passed) {
                        "\nGolbez lock: verified (${lock.regions} regions)"
                    } else {
                        "\nGolbez lock FAILED: ${lock.detail}"
                    }
                }
            }

            val libraryFile = try {
                RomLibrary.save(
                    this,
                    source,
                    SeedMeta(
                        name = seed,
                        seed = seed,
                        flags = flags,
                        binaryFlags = o.optString("binary_flags"),
                        verification = verification,
                        version = o.optString("version"),
                        seconds = o.optDouble("seconds", 0.0),
                        created = System.currentTimeMillis(),
                        // Which checks hold key items, parsed from the spoiler we
                        // already receive. Only the location is ever shown; no
                        // separate spoiler file is required for the tracker.
                        keyItems = Spoiler.keyItemLocations(o.optString("private_spoiler")),
                        engine = Engines.selected(this).id,
                    )
                )
            } catch (e: Exception) {
                android.util.Log.e("FEGen", "copy to library failed", e)
                setStatus("Could not save into the library folder:\n${e.message}", FF4Theme.PINK)
                showMenu()
                return
            }

            val visible = RomLibrary.listRoms(this).any { it.absolutePath == libraryFile.absolutePath }
            if (!visible) {
                setStatus("Saved, but the library cannot see it yet:\n${libraryFile.absolutePath}", FF4Theme.PINK)
                showMenu()
                return
            }

            FlagSession.setSeed(seed)
            setStatus(
                "Generated seed $seed\nCheck: ${verification.joinToString("/")}" + lockNote +
                      droppedNote + "\n" +
                    "Saved to ${RomLibrary.folder(this).name}/${libraryFile.name}",
                if (lockNote.contains("FAILED") || lockNote.contains("not bundled") ||
                      droppedList.isNotEmpty()
                  ) FF4Theme.PINK else FF4Theme.GREEN
            )
            setHint("A  Select      B  Back")
            // The next seed starts from the default engine again.
            Engines.resetToDefault(this)
        val rows = Ff4Rows.completed()
        submitMenu("genresult", rows.toMenuItems()) { i ->
            when (rows.getOrNull(i)?.action) {
                Ff4Action.OPEN_SEED_LIBRARY -> {
                    // Opening the library used to leave this screen underneath it, so Back from
                    // the library returned here and had to be pressed a second time. Clear back
                    // to the library that already exists (or start one) and be gone.
                    FF4Nav.returnTo(FF4Nav.ANCHOR_SEED_LIST)
                    startActivity(
                        Intent(this, FF4PlayActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    )
                    finish()
                }
                Ff4Action.GENERATE_AGAIN -> {
                    // "Again" means the same flags and a new seed, which is what the row says.
                    // It used to clear the flag session, so the next generate ran on whatever
                    // the engine defaults to - and with flags now required it would not run at
                    // all. Keep the flags, clear only the name.
                    FlagSession.setSeed("")
                    showMenu()
                }
                Ff4Action.BACK -> finish()
                else -> Unit
            }
        }
        } catch (e: Exception) {
            setStatus("Generation result error: ${e.message}", FF4Theme.PINK)
        }
    }

    override fun onBackRequested(): Boolean {
        if (generating) return true   // generation is modal
        if (menuLayer == "engines") { showMenu(); return true }
        finish()
        return true
    }

    override fun onDestroy() {
        super.onDestroy()
        progressHandler.removeCallbacks(progressPoller)
        progressOverlay?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        progressOverlay = null
    }
}