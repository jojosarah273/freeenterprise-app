package com.freeenterprise.app

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Html
import android.view.KeyEvent
import android.widget.TextView
import com.freeenterprise.app.ff4ui.FF4Activity
import com.freeenterprise.app.ff4ui.FF4Menu
import com.freeenterprise.app.ff4ui.FF4Theme
import org.json.JSONObject

/**
 * FF4 menu-style flag editor (v0.6.0).
 *
 * Level 0: categories (one per ui_spec section).
 * Level 1: the section's controls — A toggles a flag (or opens a selector).
 * Level 2: selector options — A picks one exclusively.
 * B backs out one level. All choices live in FlagEditorModel, so returning to
 * the category list keeps everything; the engine still canonicalizes + runs the
 * same logic checks as the website / classic editor.
 */
class FF4FlagEditorActivity : FF4Activity() {

    private lateinit var engine: SeedEngine
    /** Keep the flag editor's windows clear of rounded screen corners. */
    override val keepsScreenEdgeBuffer: Boolean = true

    private lateinit var menu: FF4Menu
    private lateinit var flagsText: TextView
    private lateinit var validityText: TextView
    private lateinit var hintText: TextView

    private var sections: List<UiSection> = emptyList()
    private var model: FlagEditorModel? = null
    private var engineReady = false

    private var mode = MODE_CATEGORIES
    private var currentSection: UiSection? = null
    private var selectorControl: UiControl? = null

    private var actions: List<Action> = emptyList()
    private var rowInfo: List<RowInfo> = emptyList()

    private var syncToken = 0
    private val uiHandler = Handler(Looper.getMainLooper())
    private var syncRunnable: Runnable? = null

    private sealed class Action {
        object OpenSection : Action()
        class Toggle(val flag: String) : Action()
        class OpenSelector(val control: UiControl) : Action()
        class ChooseOption(val control: UiControl, val optionFlag: String) : Action()
    }

    private data class RowInfo(val title: String, val flag: String?, val description: String?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ff4_editor)

        menu = findViewById(R.id.ff4EditorMenu)
        flagsText = findViewById(R.id.ff4EditorFlags)
        validityText = findViewById(R.id.ff4EditorValidity)
        hintText = findViewById(R.id.ff4EditorHint)

        FF4Theme.applyText(this, flagsText, FF4Theme.textSmallPx(this))
        FF4Theme.applyText(this, validityText, FF4Theme.textSmallPx(this))
        FF4Theme.applyText(this, hintText, FF4Theme.textSmallPx(this))

        // Same geometry as every other menu screen: the status slot is three lines
        // (flags line + validity line here) and the hint one, so the menu box in
        // between is the same size and never reshapes when moving between screens.
        pinBoxHeights(
            findViewById(R.id.ff4EditorStatusWindow),
            findViewById(R.id.ff4EditorHintWindow),
        )
        settleEdgeBuffer()

        menu.onSelectionChanged = { i -> updateHintForSelection(i) }

        // BEFORE ensureExtracted: when everything is already unpacked the callback
        // runs synchronously, and any message it sets (a spec failure, an unpack
        // error) must not be overwritten by this placeholder afterwards.
        hintText.text = "Starting engine…"
        engine = SeedEngine(this) {}
        engine.ensureExtracted(
            onDone = { engineReady = true; startEditor() },
            onError = { hintText.text = "Engine unpack failed: $it" }
        )
    }

    // ------------------------------------------------------------------ setup

    private fun startEditor() {
        try {
            // The selected engine's own spec: switching engines swaps the editor's
            // rows, so a 4.6 session offers 4.6's flags and nothing else.
            val raw = Engines.specJson(this, Engines.selected(this).id)
            sections = UiSpec.parse(raw)
        } catch (e: Exception) {
            hintText.text = "Spec load failed: ${e.message}"
            return
        }
        val m = FlagEditorModel(sections)
        m.onModelChanged = {
            // Generation and the next visit to this screen both read FlagSession, and
            // the engine round-trip that used to be the only writer is debounced by
            // 300 ms and then asynchronous. Enabling Golbez and backing out straight
            // away therefore left the PREVIOUS flags in place: the seed was built
            // without him, and reopening the editor showed his row off again.
            // Publish what the model asks for immediately; the canonical string
            // replaces it when the engine answers.
            publishRequestedFlags()
            scheduleSync()
        }
        m.onEngineResult = { updateStatus() }
        model = m

        val initial = intent.getStringExtra("flags") ?: FlagSession.flags()
        if (initial.isBlank()) {
            m.addAll(emptyList())
            showCategories()
        } else {
            // The engine decodes the flag string off the UI thread, so the categories
            // must not be drawn until it answers: drawing first shows every category
            // as "0 on" and every row unset, until entering a section and coming back
            // happens to re-render it. Say what is happening instead of showing a
            // wrong answer, and keep a timer so a stuck engine cannot leave the
            // screen blank with no way to tell.
            validityText.text = "Loading flags\u2026"
            validityText.setTextColor(FF4Theme.GREY)
            var loaded = false
            val timeout = Runnable {
                if (loaded) return@Runnable
                loaded = true
                validityText.text = "\u2717 flags did not load \u2014 go back and reopen"
                validityText.setTextColor(FF4Theme.PINK)
                showCategories()
            }
            uiHandler.postDelayed(timeout, 12_000)
            engine.flagList(initial) { json ->
                runOnUiThread {
                    if (loaded) return@runOnUiThread
                    loaded = true
                    uiHandler.removeCallbacks(timeout)
                    try {
                        val o = JSONObject(json)
                        val list = mutableListOf<String>()
                        val arr = o.optJSONArray("list")
                        if (arr != null) for (i in 0 until arr.length()) list.add(arr.getString(i))
                        m.addAll(list)
                    } catch (e: Exception) {
                        hintText.text = "Could not load flags: ${e.message}"
                    }
                    // Counts and the flag text are derived from the model, so both
                    // are now truthful; the list has to be drawn after this point.
                    updateStatus()
                    showCategories()
                }
            }
        }
    }

    // ------------------------------------------------------------- engine sync

    private fun scheduleSync() {
        syncRunnable?.let { uiHandler.removeCallbacks(it) }
        syncRunnable = Runnable { syncToEngine() }
        uiHandler.postDelayed(syncRunnable!!, 300)
    }

    private fun syncToEngine() {
        val m = model ?: return
        val token = ++syncToken
        engine.flagsFromList(m.rebuildFlagList()) { json ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (token != syncToken) return@runOnUiThread
                try {
                    val o = JSONObject(json)
                    if (o.optString("status") != "ok") {
                        validityText.text = "✗ " + o.optString("error")
                        validityText.setTextColor(FF4Theme.PINK)
                        return@runOnUiThread
                    }
                    val log = buildList {
                        val arr = o.optJSONArray("log")
                        if (arr != null) for (i in 0 until arr.length()) {
                            val e = arr.getJSONObject(i)
                            add(e.optString("severity") to e.optString("message"))
                        }
                    }
                    // Flags this engine's spec cannot represent are accepted by the editor but
                    // silently lost at generation - a Golbez Cstart:not_* next to an inclusion,
                    // for instance. Name them here, before a seed is built without them.
                    val dropped = buildList {
                        val arr = o.optJSONArray("dropped")
                        if (arr != null) for (i in 0 until arr.length()) add(arr.getString(i))
                    }
                    droppedFlags = dropped
                    m.applyEngineResult(
                        canonical = o.optString("flags"),
                        binary = o.optString("binary_flags"),
                        log = log,
                        valid = o.optBoolean("valid", false),
                    )
                } catch (e: Exception) {
                    validityText.text = "✗ sync error: ${e.message}"
                    validityText.setTextColor(FF4Theme.PINK)
                }
            }
        }
    }

    /**
     * Write the model's requested flag list to the session now.
     *
     * The engine canonicalises it later and generation canonicalises it again, so the
     * requested form is always valid to hand over - the point is that it is never stale.
     */
    /**
     * True once the engine has decoded the incoming flag string into the model.
     *
     * Until then the model is empty, and publishing it would overwrite the session with a blank
     * string - which is how opening the editor and backing out again lost the flags, left the
     * Generate screen saying "no flags set", and still let a seed be generated from defaults.
     */
    private var flagsLoaded = false

    private fun publishRequestedFlags() {
        if (!flagsLoaded) return
        val m = model ?: return
        FlagSession.setFlags(m.rebuildFlagList().joinToString(" "))
    }

    override fun onPause() {
        super.onPause()
        // Leaving with a sync still pending must not lose the last edit.
        publishRequestedFlags()
    }

    override fun onDestroy() {
        syncRunnable?.let { uiHandler.removeCallbacks(it) }
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** Flags the engine accepted but cannot represent, so it will drop them. */
    private var droppedFlags: List<String> = emptyList()

    /** The counts last drawn in the category list, so redraws only happen on change. */
    private var lastCategoryCounts: List<Pair<String, Int>>? = null

    private fun updateStatus() {
        val m = model ?: return
        FlagSession.setFlags(m.canonicalFlags)
        flagsText.text = m.canonicalFlags
        val total = sections.sumOf { enabledCount(it) }
        if (droppedFlags.isNotEmpty()) {
            validityText.text = "\u26a0 this engine cannot apply: " +
                droppedFlags.joinToString(", ")
            validityText.setTextColor(FF4Theme.PINK)
        } else if (m.valid) {
            validityText.text = "Flags OK \u00b7 $total actuated"
            validityText.setTextColor(FF4Theme.GREEN)
        } else {
            val errors = m.log.filter { it.first == "error" }
            validityText.text = "${errors.size} logical error(s)" +
                (errors.firstOrNull()?.let { " — ${it.second}" } ?: "")
            validityText.setTextColor(FF4Theme.PINK)
        }
        refreshCategoryCounts()
    }

    /**
     * Keep the "N on" column honest. The counts are derived from the model, so a
     * toggle in a section leaves them stale until the list is redrawn; redrawing it
     * here (only when a count actually changed) means the summary is always right
     * when the player backs out, and never flickers while they are inside a section.
     */
    private fun refreshCategoryCounts() {
        if (mode != MODE_CATEGORIES) return
        val counts = sections.map { it.title to enabledCount(it) }
        if (counts == lastCategoryCounts) return
        lastCategoryCounts = counts
        showCategories()
    }

    // -------------------------------------------------------------- level 0

    private fun showCategories() {
        mode = MODE_CATEGORIES
        currentSection = null
        selectorControl = null
        val items = sections.map { s -> FF4Menu.Item(s.title, "${enabledCount(s)} on") }
        actions = sections.map { Action.OpenSection }
        rowInfo = sections.map { RowInfo(it.title, null, null) }
        menu.submit(items, rememberedSelection("cats")) { i ->
            rememberSelection("cats", i)      // remember the category we entered
            openSection(i)
        }
        menu.requestFocus()
        updateHintForSelection(menu.selected)
    }

    /**
     * Distinct flags switched on in this section.
     *
     * Counted by flag name rather than by control, because the tree offers the same flag
     * more than once - every "Include X" exists under both the standard and the relaxed
     * branch - and counting controls made a single toggle report "+2".
     */
    private fun enabledCount(section: UiSection): Int {
        val m = model ?: return 0
        val seen = HashSet<String>()
        fun walk(controls: List<UiControl>) {
            for (c in controls) {
                if (!c.isContainer && !c.isSeparator && !c.isSelect &&
                    m.isEnabled(c.flag)
                ) {
                    seen.add(c.flag)
                }
                if (c.subcontrols.isNotEmpty()) walk(c.subcontrols)
            }
        }
        walk(section.controls)
        return seen.size
    }

    private fun openSection(index: Int) {
        currentSection = sections.getOrNull(index) ?: return
        showSection()
    }

    // -------------------------------------------------------------- level 1

    private fun showSection() {
        val section = currentSection ?: return
        mode = MODE_SECTION
        selectorControl = null
        val (items, acts, infos) = buildSection(section)
        actions = acts
        rowInfo = infos
        // Keyed per section, so backing out of a selector returns to the row
        // that opened it (and never confuses a row index with a category index).
        val key = "section:" + section.title
        menu.submit(items, rememberedSelection(key)) { i ->
            rememberSelection(key, i)
            onSectionAction(i)
        }
        menu.requestFocus()
        updateHintForSelection(menu.selected)
    }

    private fun buildSection(section: UiSection): Triple<List<FF4Menu.Item>, List<Action>, List<RowInfo>> {
        val m = model ?: return Triple(emptyList(), emptyList(), emptyList())
        val items = mutableListOf<FF4Menu.Item>()
        val acts = mutableListOf<Action>()
        val infos = mutableListOf<RowInfo>()

        fun walk(controls: List<UiControl>, indent: Int) {
            for (c in controls) {
                if (c.isSeparator) continue
                if (c.isSelect) {
                    val current = c.subcontrols.firstOrNull { m.isEnabled(it.flag) }
                    items.add(FF4Menu.Item(c.title, current?.title ?: "none", indent = indent))
                    acts.add(Action.OpenSelector(c))
                    infos.add(RowInfo(c.title, null, c.description))
                    // The chosen mode carries its own options (e.g. Standard →
                    // "Restrict item quality" Tmaxtier:*, "Unrestrict item
                    // quality", "Sparse distribution"). Walk into them so they
                    // are visible and editable, exactly like the website.
                    if (current != null) walk(current.subcontrols, indent + 1)
                    continue
                }
                val on = m.isEnabled(c.flag)
                items.add(
                    FF4Menu.Item(
                        c.title,
                        if (on) "ON" else "OFF",
                        indent = indent,
                    )
                )
                acts.add(Action.Toggle(c.flag))
                infos.add(RowInfo(c.title, c.flag, c.description))
                if (on && c.subcontrols.isNotEmpty()) walk(c.subcontrols, indent + 1)
            }
        }
        walk(section.controls, 0)
        return Triple(items, acts, infos)
    }

    private fun onSectionAction(index: Int) {
        when (val action = actions.getOrNull(index) ?: return) {
            is Action.Toggle -> {
                model?.toggle(action.flag)
                showSection()          // selection already remembered above
            }
            is Action.OpenSelector -> showSelector(action.control)
            else -> {}
        }
    }

    // -------------------------------------------------------------- level 2

    private fun showSelector(control: UiControl) {
        mode = MODE_SELECTOR
        selectorControl = control
        val m = model ?: return
        val items = mutableListOf<FF4Menu.Item>()
        val acts = mutableListOf<Action>()
        val infos = mutableListOf<RowInfo>()
        if (!control.important) {
            items.add(FF4Menu.Item("(none)", if (control.subcontrols.none { m.isEnabled(it.flag) }) "ON" else ""))
            acts.add(Action.ChooseOption(control, ""))
            infos.add(RowInfo("(none)", null, null))
        }
        for (o in control.subcontrols) {
            items.add(FF4Menu.Item(o.title, if (m.isEnabled(o.flag)) "ON" else "", indent = 0))
            acts.add(Action.ChooseOption(control, o.flag))
            infos.add(RowInfo(o.title, o.flag, o.description))
        }
        actions = acts
        rowInfo = infos
        val key = "selector:" + control.flag
        menu.submit(items, rememberedSelection(key)) { i ->
            rememberSelection(key, i)
            onSelectorAction(i)
        }
        menu.requestFocus()
        updateHintForSelection(menu.selected)
    }

    private fun onSelectorAction(index: Int) {
        val action = actions.getOrNull(index) ?: return
        if (action is Action.ChooseOption) {
            val optionFlags = action.control.subcontrols.map { it.flag }
            val chosen = action.optionFlag.ifEmpty { "__none__" }
            model?.chooseExclusive(optionFlags, chosen)
        }
        showSection()
    }

    // ------------------------------------------------------------------ hints

    private fun updateHintForSelection(index: Int) {
        val info = rowInfo.getOrNull(index)
        val nav = when (mode) {
            MODE_CATEGORIES -> "A Open    B Exit"
            MODE_SELECTOR -> "A Choose    B Back"
            else -> "A Toggle    B Back"
        }
        if (info == null) {
            hintText.text = nav
            return
        }
        val desc = info.description?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_COMPACT).toString() }
        hintText.text = buildString {
            append(info.title)
            if (!info.flag.isNullOrBlank()) append("  [").append(info.flag).append("]")
            if (!desc.isNullOrBlank()) append("\n").append(desc)
            append("\n").append(nav)
        }
    }

    // ------------------------------------------------------------------- back

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            when (mode) {
                MODE_SELECTOR -> showSection()
                MODE_SECTION -> showCategories()
                else -> finish()
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        private const val MODE_CATEGORIES = 0
        private const val MODE_SECTION = 1
        private const val MODE_SELECTOR = 2
    }
}