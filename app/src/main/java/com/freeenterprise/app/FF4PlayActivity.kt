package com.freeenterprise.app

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import androidx.activity.result.contract.ActivityResultContracts
import com.freeenterprise.ff4.Ff4Action
import com.freeenterprise.ff4.Ff4Rows
import com.freeenterprise.app.ff4ui.FF4Dialog
import com.freeenterprise.app.ff4ui.GameIcons
import com.freeenterprise.app.ff4ui.FF4Menu
import com.freeenterprise.app.ff4ui.FF4MenuActivity
import com.freeenterprise.app.ff4ui.FF4Theme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Play Free Enterprise" — the session library. Each ROM in FF4_FE is a session:
 * name, seed, checksum, and its battery save (.srm). Sessions can be played
 * in-app, renamed, their save imported/exported/deleted, or the whole session
 * deleted.
 */
class FF4PlayActivity : FF4MenuActivity() {

    private var mode = MODE_LIST
    private var entries: List<File> = emptyList()
    private var selected: File? = null

    private val srmImporter = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importSave(uri)
    }
    private val srmExporter = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) exportSave(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showList()
    }

    override fun onResume() {
        super.onResume()
        // A screen above us may have said where to land: Generate and Play both anchor to
        // the seed list, so returning from either collapses the chain instead of
        // retracing the menus that led there.
        val anchor = FF4Nav.consume()
        if (anchor == FF4Nav.ANCHOR_SEED_LIST) {
            showList()
            return
        }
        if (mode == MODE_LIST) showList()
    }

    // ------------------------------------------------------------------ list

    private fun showList() {
        mode = MODE_LIST
        selected = null
        // Most recently played first, then newest.
        entries = RomLibrary.listRoms(this).sortedByDescending { rom ->
            val m = RomLibrary.readMeta(rom)
            val played = if (m.lastPlayed > 0) m.lastPlayed else m.created
            if (played > 0) played else rom.lastModified()
        }
        val where = if (RomLibrary.usingFallback(this)) "app storage (grant access for FF4_FE)" else "FF4_FE"
        if (entries.isEmpty()) {
            setStatus(
                "No seeds yet.\nLooking in: ${RomLibrary.folder(this).absolutePath}\n" +
                    "Generate one from the main menu.",
                FF4Theme.YELLOW
            )
            setHint("B  Back")
            submitMenu("list", listOf(
                    FF4Menu.Item("(no seeds)", enabled = false),
                    FF4Menu.Item("Back"),
                )) { finish() }
            return
        }
        setStatus("$where  ·  ${entries.size} session(s)")
        setHint("A  Select      B  Back")
        val fmt = SimpleDateFormat("MMM d", Locale.getDefault())
        val items = entries.map { rom ->
            val m = RomLibrary.readMeta(rom)
            // One line, fixed columns: the game font is fixed-advance (every glyph 2,099
            // units, measured) and each verification icon is two advances wide, so padded
            // fields line up across entries however long the seed code or engine name is.
            // "-" is deliberate - a middle dot is not in the font (glyph 0) and shifts
            // everything after it.
            // One line that uses the whole row: the name keeps the row label style (larger,
            // white) and the metadata follows in smaller grey, so the value column is not left
            // empty. The game font is fixed-advance (every glyph 2,099 units, measured), so the
            // padded fields line up between entries; a middle dot is avoided because it is not in
            // the font at all (glyph 0) and would shift everything after it.
            val seedCol = m.seed.ifBlank { "?" }.take(SEED_COL).padEnd(SEED_COL)
            val engineCol = Engines.byId(m.engine).display.padEnd(ENGINE_COL)
            // Time spent, then the best in-game finish. The first field is FTA - real time
            // with fast-forward expanded to its rate - because competition does not allow
            // fast-forward, so FTA is the honest "how long did this take" figure. Seeds
            // played before FTA was recorded only have RTA; they keep the RTA label rather
            // than passing an unexpanded time off as FTA.
            // The metadata is the record, but the clock also keeps its totals in prefs;
            // taking the larger of each means a failed metadata write (or a seed whose
            // JSON predates the fields) still shows the truth instead of a dash.
            val key = rom.absolutePath
            val prefs = getSharedPreferences("race_clock", MODE_PRIVATE)
            val rtaSeconds = maxOf(
                m.rtaSeconds ?: 0L,
                prefs.getLong("banked_$key", 0L) / 1000L,
            )
            val ftaSeconds = maxOf(
                m.ftaSeconds ?: 0L,
                rtaSeconds + prefs.getLong("banked_fast_$key", 0L) / 1000L,
            )
            // A stored finish that is not physically possible is not shown: 0.1.26 could
            // record a nonsense IGT before the clock was real, and a bad number is worse
            // than an empty one. Any genuine finish will replace it, being lower.
            val storedIgt = m.igtSeconds?.takeIf {
                it > 0L && it <= com.freeenterprise.ff4.Ff4IgtSanity.MAX_SECONDS
            }
            val timeLabel = if (ftaSeconds > 0L) "FTA " else "RTA "
            val timeSeconds = when {
                ftaSeconds > 0L -> ftaSeconds
                rtaSeconds > 0L -> rtaSeconds
                else -> null
            }
            val rtaCol = (timeLabel + (timeSeconds?.let {
                com.freeenterprise.ff4.Ff4RaceClock.formatShort(it)
            } ?: "-")).padEnd(RTA_COL)
            val igtCol = ("IGT " + (storedIgt?.let {
                com.freeenterprise.ff4.Ff4RaceClock.formatShort(it)
            } ?: "-")).padEnd(IGT_COL)
            // Fixed icon slots: an icon is two advances and its separator one, so four slots are
            // the same width whether the seed has one check or four.
            val iconField = android.text.SpannableStringBuilder()
            for (slot in 0 until ICON_SLOTS) {
                val tile = m.verification.getOrNull(slot)
                if (tile != null) {
                    iconField.append(
                        GameIcons.verification(
                            this@FF4PlayActivity, listOf(tile), FF4Theme.textSmallPx(this@FF4PlayActivity),
                        )
                    )
                } else {
                    iconField.append("  ")
                }
                if (slot < ICON_SLOTS - 1) iconField.append(' ')
            }
            val label = android.text.SpannableStringBuilder()
            label.append(m.name.ifBlank { rom.nameWithoutExtension })
            label.append(" - ")
            val metaStart = label.length
            label.append(seedCol).append(iconField).append(" ")
                .append(engineCol).append(rtaCol).append(' ').append(igtCol)
            label.setSpan(
                android.text.style.RelativeSizeSpan(META_SCALE), metaStart, label.length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            label.setSpan(
                android.text.style.ForegroundColorSpan(FF4Theme.GREY), metaStart, label.length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            FF4Menu.Item(label = label, value = null, subtitle = null)
        }
        submitMenu("list", items) { i ->
            selected = entries.getOrNull(i)
            showActions()
        }
    }

    // --------------------------------------------------------------- actions

    private fun showActions() {
        val rom = selected ?: return
        mode = MODE_ACTIONS
        val m = RomLibrary.readMeta(rom)
        val save = RomLibrary.srmFile(rom)
        val progress = if (save.exists()) Ff4Save.summary(this, save) else null
        setStatus(
            "${m.name}\n${m.flags}".trim() +
                (if (progress != null) "\n$progress"
                 else if (save.exists()) "\nSave present (no readable progress yet)"
                 else "\nNo save file yet."),
            FF4Theme.WHITE
        )
        setHint("A  Select      B  Back")
        val rows = Ff4Rows.sessionActions(save.exists())
        submitMenu("actions", rows.toMenuItems()) { i ->
            when (rows.getOrNull(i)?.action) {
                Ff4Action.PLAY_SEED -> playSeed(rom)
                Ff4Action.MANAGE_SAVE -> showSaveMenu()
                Ff4Action.REGENERATE_SAME_FLAGS -> newSeedWithSameFlags(rom)
                Ff4Action.SAVE_FLAGSET -> saveFlagsAsFlagset(rom)
                Ff4Action.RENAME_SEED -> rename(rom)
                Ff4Action.DELETE_SEED -> confirmDelete(rom)
                Ff4Action.BACK -> showList()
                else -> Unit
            }
        }
    }

    private fun playSeed(rom: File) {
        mode = MODE_PLAY
        RomLibrary.touchLastPlayed(rom)   // record the session
        val m = RomLibrary.readMeta(rom)
        val save = RomLibrary.srmFile(rom)
        val playStatus = android.text.SpannableStringBuilder()
        playStatus.append("Play \"${m.name}\"\nseed ${m.seed}  ·  ")
        if (m.verification.isEmpty()) playStatus.append("no check") else
            playStatus.append(GameIcons.verification(this, m.verification, FF4Theme.textSmallPx(this)))
        playStatus.append(
            "\n" + (if (save.exists()) "Save: ${save.name} (${save.length()} bytes)"
                     else "No save yet — a new one is created on play.")
        )
        setStatus(playStatus, FF4Theme.WHITE)
        setHint("A  Select      B  Back")
        submitMenu("play", listOf(
                FF4Menu.Item("Play in-app", "Snes9x"),
                FF4Menu.Item("Back"),
            )) { i ->
            when (i) {
                0 -> {
                    // Same rule for gameplay: leaving it returns to the seed list.
                    FF4Nav.returnTo(FF4Nav.ANCHOR_SEED_LIST)
                    startActivity(
                        Intent(this, FF4PlayerActivity::class.java)
                            .putExtra("rom", rom.absolutePath)
                    )
                }
                1 -> showActions()
            }
        }
    }

    // ------------------------------------------------------------ save files

    private fun showSaveMenu() {
        val rom = selected ?: return
        mode = MODE_SAVE
        val save = RomLibrary.srmFile(rom)
        setStatus(
            if (save.exists()) "Save: ${save.name}\n${save.length()} bytes  ·  ${SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(save.lastModified()))}"
            else "No save file for this session yet.\nPlay it, then import a .srm from device storage.",
            FF4Theme.WHITE
        )
        setHint("A  Select      B  Back")
        val hasSave = save.exists()
        val rows = Ff4Rows.manageSave(hasSave)
        submitMenu("save", rows.toMenuItems()) { i ->
            when (rows.getOrNull(i)?.action) {
                Ff4Action.IMPORT_SAVE -> srmImporter.launch(arrayOf("*/*"))
                Ff4Action.EXPORT_SAVE -> srmExporter.launch(save.name)
                Ff4Action.DELETE_SAVE -> confirmDeleteSave(rom)
                Ff4Action.BACK -> showActions()
                else -> Unit
            }
        }
    }

    private fun importSave(uri: Uri) {
        val rom = selected ?: return
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null || bytes.isEmpty()) {
                setStatus("Could not read that save file.", FF4Theme.PINK)
                return
            }
            RomLibrary.srmFile(rom).writeBytes(bytes)
            setStatus("Save imported (${bytes.size} bytes).", FF4Theme.GREEN)
        } catch (e: Exception) {
            setStatus("Import failed: ${e.message}", FF4Theme.PINK)
        }
        showSaveMenu()
    }

    private fun exportSave(uri: Uri) {
        val rom = selected ?: return
        try {
            val save = RomLibrary.srmFile(rom)
            contentResolver.openOutputStream(uri)?.use { out -> save.inputStream().use { it.copyTo(out) } }
            setStatus("Save exported.", FF4Theme.GREEN)
        } catch (e: Exception) {
            setStatus("Export failed: ${e.message}", FF4Theme.PINK)
        }
        showSaveMenu()
    }

    private fun confirmDeleteSave(rom: File) {
        FF4Dialog.confirm(
            this,
            "Delete save",
            "Delete the .srm save for this session?\nThe ROM stays.",
            yes = "Delete",
            no = "Cancel",
            onYes = {
                RomLibrary.deleteSave(rom)
                showSaveMenu()
            },
            onNo = { showSaveMenu() },
        )
    }

    // -------------------------------------------------------------- metadata

    /** Rolls the same ruleset into a brand new unique seed. */
    private fun newSeedWithSameFlags(rom: File) {
        val m = RomLibrary.readMeta(rom)
        if (m.flags.isBlank()) {
            setStatus("This session has no stored flags to reuse.", FF4Theme.PINK)
            return
        }
        FlagSession.setFlags(m.flags)
        FlagSession.setPresetName("from ${m.name}")
        FlagSession.setSeed("")
        // Regenerate on the engine that built this seed; its flags are that
        // engine's vocabulary.
        FlagSession.setEngineOverride(m.engine)
        // Generate sits below the seed list, not on top of this menu: closing it should
        // land on the list rather than back here, so the chain cannot grow.
        FF4Nav.returnTo(FF4Nav.ANCHOR_SEED_LIST)
        startActivity(Intent(this, FF4GenerateActivity::class.java))
    }

    private fun saveFlagsAsFlagset(rom: File) {
        val m = RomLibrary.readMeta(rom)
        if (m.flags.isBlank()) {
            setStatus("This session has no flags to save.", FF4Theme.PINK)
            return
        }
        val input = EditText(this).apply {
            setText(m.name.ifBlank { "Flagset" })
            setSelection(text.length)
            FF4Theme.applyText(this@FF4PlayActivity, this)
        }
        AlertDialog.Builder(this)
            .setTitle("Save flags as Flagset")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                FlagsetLibrary.save(this, input.text.toString(), m.flags)
                setStatus("Saved flagset \"${input.text}\".", FF4Theme.GREEN)
                showActions()
            }
            .setNegativeButton("Cancel") { _, _ -> showActions() }
            .show()
    }

    private fun rename(rom: File) {
        val m = RomLibrary.readMeta(rom)
        val input = EditText(this).apply {
            setText(m.name.ifBlank { rom.nameWithoutExtension })
            setSelection(text.length)
            FF4Theme.applyText(this@FF4PlayActivity, this)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename session")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString()
                if (newName.isNotBlank()) RomLibrary.rename(rom, newName)
                showList()
            }
            .setNegativeButton("Cancel") { _, _ -> showActions() }
            .show()
    }

    private fun confirmDelete(rom: File) {
        val m = RomLibrary.readMeta(rom)
        FF4Dialog.confirm(
            this,
            "Delete session",
            "Delete \"${m.name}\", its ROM and its save from FF4_FE?",
            yes = "Delete",
            no = "Cancel",
            onYes = {
                RomLibrary.delete(rom)
                showList()
            },
            onNo = { showActions() },
        )
    }

    override fun onBackRequested(): Boolean = when (mode) {
        MODE_ACTIONS -> { showList(); true }
        MODE_PLAY -> { showActions(); true }
        MODE_SAVE -> { showActions(); true }
        else -> { finish(); true }
    }

    companion object {
        /** Column widths in characters; the game font is fixed-advance, so this aligns. */
        /** Metadata is drawn at this fraction of the row label size. */
        private const val META_SCALE = 0.75f
        private const val SEED_COL = 11
        private const val ICON_SLOTS = 4     // ring, sword, shield, shirt
        private const val ICON_CHARS = 3    // two advances for the icon, one for its separator
        private const val ENGINE_COL = 13
        /**
         * Room for "FTA " plus the widest compact time ("H:MM:SS" = 7), with a trailing space:
         * at 10 the padding had nothing to add and the next label sat against the value.
         */
        private const val TIME_COL = 12
        private const val RTA_COL = TIME_COL
        private const val IGT_COL = TIME_COL

        private const val MODE_LIST = 0
        private const val MODE_ACTIONS = 1
        private const val MODE_PLAY = 2
        private const val MODE_SAVE = 3
    }
}