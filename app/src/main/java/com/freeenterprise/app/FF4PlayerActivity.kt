package com.freeenterprise.app

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.freeenterprise.app.emulator.EmulatorBridge
import com.freeenterprise.app.emulator.EmulatorSession
import com.freeenterprise.ff4.Ff4Action
import com.freeenterprise.ff4.Ff4Rows
import com.freeenterprise.app.ff4ui.FF4Activity
import com.freeenterprise.app.ff4ui.FF4Menu
import com.freeenterprise.app.ff4ui.FF4Theme
import com.freeenterprise.app.ff4ui.FF4Window
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-app playback with the bundled Snes9x core.
 *
 * Chrome:
 *  - on-screen pad is OFF by default; a low-opacity PAD button (top corner)
 *    toggles it, and the choice is remembered
 *  - Select / MENU opens the FF4 pause window: Resume, Save State, Load State,
 *    Reset Core, Exit (save states live beside the ROM as `<name>.state`)
 *  - R toggles fast-forward; tapping the picture also opens the pause window
 *  - battery save (.srm) is written automatically
 */
class FF4PlayerActivity : FF4Activity(), SurfaceHolder.Callback {

    companion object {
        private const val REGION_WRAM = 1

        /**
         * `Tracker__KeyItemFoundFlags` is at WRAM $7E1500, i.e. offset 0x500 of the
         * $7E1000-$17FF window the tracker reads.
         */
        private const val KEY_ITEM_FOUND_OFFSET = 0x500
        /** Tracker pages; which of them exist depends on the seed. */
        private const val PAGE_OBJECTIVES = 0
        private const val PAGE_KEY_ITEMS = 1
        private const val PAGE_CHECKS = 2
    }


    private lateinit var surfaceView: SurfaceView
    /** Two lines, top-left: the ROM's own clock and the run's real time. */
    private var clockView: TextView? = null
    private val raceClock = com.freeenterprise.ff4.Ff4RaceClock()
    private var clockVisible = true
    private val clockHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val clockTicker = object : Runnable {
        override fun run() {
            pollClock()
            clockHandler.postDelayed(this, 1_000)
        }
    }

    private lateinit var root: FrameLayout
    private lateinit var padLayer: FrameLayout
    /** The clock lives on its own layer: clearOverlay() must never take it away. */
    private lateinit var clockLayer: FrameLayout
    private lateinit var overlayLayer: FrameLayout
    private var padControls: View? = null
    private var padView: com.freeenterprise.app.ff4ui.FF4TouchPadView? = null
    private var padToggle: View? = null

    private var session: EmulatorSession? = null
    private var rom: File? = null

    private var paused = false
    private var pauseIndex = 0
    private var trackerOpen = false
    private var trackerPage = 0

    /** The seed's objective list from its own ROM; null when the seed has none. */
    private val objectiveSet: com.freeenterprise.ff4.Ff4ObjectiveSet? by lazy {
        loadObjectiveSet()
    }

    /** Objective text, from the engine's table (assets/objectives.json). */
    private val objectiveDefs: Map<Int, com.freeenterprise.ff4.Ff4ObjectiveDef> by lazy {
        parseObjectiveDefs()
    }

    /** Pages shown for this seed: objectives first when the seed has any, then key items. */
    private val trackerPages: List<Int> by lazy {
        val pages = ArrayList<Int>()
        if (objectiveSet?.hasObjectives == true) pages.add(PAGE_OBJECTIVES)
        pages.add(PAGE_KEY_ITEMS)
        if (spoilerAvailable()) pages.add(PAGE_CHECKS)
        pages
    }

    private fun parseObjectiveDefs(): Map<Int, com.freeenterprise.ff4.Ff4ObjectiveDef> {
        return try {
            val text = assets.open("objectives.json").bufferedReader().use { it.readText() }
            val json = org.json.JSONObject(text)
            buildMap {
                for (code in json.keys()) {
                    val o = json.getJSONObject(code)
                    put(
                        code.toInt(),
                        com.freeenterprise.ff4.Ff4ObjectiveDef(
                            slug = o.optString("slug"),
                            template = o.optString("text"),
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    /** Objective configuration straight out of the seed ROM - no spoiler needed. */
    private fun loadObjectiveSet(): com.freeenterprise.ff4.Ff4ObjectiveSet? {
        val file = rom ?: return null
        return try {
            val bytes = file.readBytes()
            val meta = RomLibrary.readMeta(file)
            val flags = meta?.flags.orEmpty()
            // The two engines keep these tables in different places: 4.6-Golbez puts the
            // thresholds at $21F820 where 4.7-Gale keeps hard-required ids. Reading Gale's
            // layout on a Golbez seed lists the objectives and never ticks them.
            val layout = if (Engines.byId(meta?.engine.orEmpty()).id == Engines.golbez.id) {
                com.freeenterprise.ff4.Ff4ObjectiveLayout.GOLBEZ_46
            } else {
                com.freeenterprise.ff4.Ff4ObjectiveLayout.GALE
            }
            com.freeenterprise.ff4.Ff4Objectives.fromRom(bytes, objectiveDefs, flags, layout)
        } catch (e: Exception) {
            null
        }
    }

    private fun spoilerAvailable(): Boolean {
        val file = rom ?: return false
        return RomLibrary.readMeta(file)?.keyItems?.isNotEmpty() == true ||
            RomLibrary.spoilerFile(file).exists()
    }
    private var lastWram: ByteArray? = null
    private var firstFrameSeen = false
    private var fastForward = false

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var watchdogRunnable: Runnable? = null

    private val heldKeys = HashSet<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val romPath = intent.getStringExtra("rom") ?: run { finish(); return }
        val file = File(romPath)
        if (!file.exists()) { finish(); return }
        rom = file
        // The phone's rate, known up front so FTA is right even when fast-forward was used
        // in an earlier session and is not toggled this one.
        raceClock.fastForwardMultiplier = 3

        surfaceView = SurfaceView(this).apply {
            holder.addCallback(this@FF4PlayerActivity)
            // Touch does nothing unless the on-screen pad is enabled (see below)
            isFocusable = false
            isFocusableInTouchMode = false
        }

        root = FrameLayout(this)
        root.addView(surfaceView, matchParent())
        padLayer = FrameLayout(this).apply {
            isClickable = false
            // never let a d-pad press walk focus onto the on-screen buttons
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        root.addView(padLayer, matchParent())
        clockLayer = FrameLayout(this).apply {
            isClickable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        root.addView(clockLayer, matchParent())
        overlayLayer = FrameLayout(this).apply { isClickable = false }
        root.addView(overlayLayer, matchParent())
        setContentView(root)

        // Gesture-nav devices own the bottom edge; the pad keeps clear of it.
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bottom = insets.systemWindowInsetBottom
            padView?.bottomInset = bottom
            padToggle?.setPadding(0, 0, 0, 0)
            insets
        }
        buildPadToggle()
        applyControlsVisibility()
        buildClock()
    }

    // ------------------------------------------------------------ lifecycle

    override fun surfaceCreated(holder: SurfaceHolder) {
        startSession(holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        stopSession()
    }

    override fun onPause() {
        super.onPause()
        session?.pause()
        // Leaving the app stops the race clock; pausing inside the app does not, so there is
        // no free time to think. The banked total survives the process.
        raceClock.onHidden(android.os.SystemClock.elapsedRealtime())
        clockHandler.removeCallbacks(clockTicker)
        persistRaceClock()
    }

    override fun onResume() {
        super.onResume()
        if (!paused) session?.resume()
        if (!raceClock.hasStarted) restoreRaceClock()
        raceClock.onVisible(android.os.SystemClock.elapsedRealtime())
        clockHandler.removeCallbacks(clockTicker)
        clockHandler.post(clockTicker)
    }

    override fun onDestroy() {
        super.onDestroy()
        persistRaceClock()
        stopSession()
    }

    private fun startSession(surface: android.view.Surface) {
        if (session != null) return
        val file = rom ?: return
        val save = RomLibrary.srmFile(file)
        session = EmulatorSession(
            context = applicationContext,
            corePath = applicationInfo.nativeLibraryDir + "/libretro.so",
            systemDir = filesDir.absolutePath,
            romPath = file.absolutePath,
            savePath = save.absolutePath,
            surface = surface,
            onFirstFrame = { runOnUiThread { onPlaybackStarted() } },
            onError = { msg -> runOnUiThread { showError(msg) } },
        ).also { it.start() }

        firstFrameSeen = false
        val watchdog = Runnable {
            if (!firstFrameSeen && !isFinishing) {
                val why = EmulatorBridge.nativeLastError()
                showError(
                    "No video after 8 seconds." +
                        (if (why.isNullOrBlank()) "" else "\nCore: $why") +
                        "\nROM: ${file.name}"
                )
            }
        }
        watchdogRunnable = watchdog
        mainHandler.postDelayed(watchdog, 8000)
    }

    private fun stopSession() {
        persistRaceClock()
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = null
        session?.stop()
        session = null
    }

    private fun onPlaybackStarted() {
        firstFrameSeen = true
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = null
    }

    // -------------------------------------------------- on-screen pad (toggle)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun matchParent() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )

    private fun buildPadToggle() {
        val toggle = TextView(this).apply {
            text = "PAD"
            typeface = FF4Theme.font(this@FF4PlayerActivity)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dp(14).toFloat())
            setTextColor(FF4Theme.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            val d = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                setColor(0x33000083)
                setStroke(dp(1), 0x88FFFFFF.toInt())
            }
            background = d
            alpha = 0.35f
            setOnClickListener { toggleControls() }
            // Long-press: pad settings (size, opacity, haptics) - the same gesture
            // players already know from Android's home screen.
            setOnLongClickListener { showTouchPadSettings(); true }
        }
        padLayer.addView(toggle, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            // Top-right corner. The pad's console row (L · R · SELECT · START) is
            // anchored below this so it cannot cover the toggle — that was the bug
            // in 0.1.4, where the row painted over the button that hides the pad.
            gravity = Gravity.TOP or Gravity.END
            topMargin = dp(10); marginEnd = dp(10)
        })
        padToggle = toggle
    }

    private fun toggleControls() {
        val on = !EditorPrefs.onscreenControls(this)
        EditorPrefs.setOnscreenControls(this, on)
        applyControlsVisibility()
        Toast.makeText(this, "On-screen controls ${if (on) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
    }

    private fun applyControlsVisibility() {
        padControls?.let { padLayer.removeView(it) }
        padControls = null
        padView = null
        if (EditorPrefs.onscreenControls(this)) {
            padControls = buildPad().also { padLayer.addView(it, matchParent()) }
        }
        // belt and braces: the toggle must always be the topmost thing in the layer
        padToggle?.bringToFront()
    }

    /**
     * A real controller was used, so the on-screen pad is not wanted. Hides it and
     * remembers the choice as off — the PAD button (top-centre, always visible)
     * brings it back.
     */
    private fun hideTouchControlsForController() {
        if (!EditorPrefs.onscreenControls(this)) return
        EditorPrefs.setOnscreenControls(this, false)
        applyControlsVisibility()
    }

    /** Physical gamepad keys: d-pad, BUTTON_A..BUTTON_MODE, and BUTTON_1..BUTTON_16. */
    private fun isGamepadKey(keyCode: Int): Boolean = when (keyCode) {
        in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER -> true
        in KeyEvent.KEYCODE_BUTTON_A..KeyEvent.KEYCODE_BUTTON_MODE -> true
        in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16 -> true
        else -> false
    }

    /**
     * The pad is one surface taking every pointer (FF4TouchPadView), not a view per
     * button: thumbs can roll around the d-pad, hold B while steering, and slide
     * between face buttons. The input logic itself is Ff4TouchTracker in :core,
     * which is unit tested without a device.
     */
    private fun buildPad(): View =
        com.freeenterprise.app.ff4ui.FF4TouchPadView(
            this,
            onButton = { id, pressed ->
                if (pressed) session?.setUp(id) else session?.setDown(id)
            },
            onTap = { id ->
                when (id) {
                    com.freeenterprise.app.ff4ui.FF4TouchPadView.TAP_TRK -> toggleTracker()
                    com.freeenterprise.app.ff4ui.FF4TouchPadView.TAP_FF -> toggleFastForward()
                    com.freeenterprise.app.ff4ui.FF4TouchPadView.TAP_SAVE -> quickSave()
                    com.freeenterprise.app.ff4ui.FF4TouchPadView.TAP_START -> togglePause()
                }
            },
        ).apply {
            setSize(EditorPrefs.onscreenSize(this@FF4PlayerActivity))
            setAlphaStyle(EditorPrefs.onscreenAlpha(this@FF4PlayerActivity))
            haptics = EditorPrefs.onscreenHaptic(this@FF4PlayerActivity)
            swapped = EditorPrefs.onscreenSwap(this@FF4PlayerActivity)
            idleFade = EditorPrefs.onscreenFade(this@FF4PlayerActivity)
            setFastForward(fastForward)
            padView = this
        }

    // -------------------------------------------------------------- overlays

    /**
     * Swap the overlay content safely.
     *
     * The bug this fixes: previously a menu that held focus was removed from the
     * view tree and replaced, leaving focus on a *detached* view — key events
     * then went nowhere, so overlays became unescapable and the hidden menu
     * could still be moved around. Always drop focus first, then hand it to the
     * new content (or the overlay itself when the content is not focusable).
     */
    private fun setOverlay(window: View, focusTarget: View?) {
        currentFocus?.clearFocus()
        overlayLayer.removeAllViews()
        overlayLayer.setBackgroundColor(0xCC000000.toInt())
        overlayLayer.isClickable = true
        overlayLayer.isFocusable = true
        overlayLayer.isFocusableInTouchMode = true
        overlayLayer.addView(window, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply { marginStart = dp(48); marginEnd = dp(48) })
        (focusTarget ?: overlayLayer).requestFocus()
    }

    private fun clearOverlay() {
        currentFocus?.clearFocus()
        overlayLayer.removeAllViews()
        overlayLayer.setOnClickListener(null)
        overlayLayer.setBackgroundColor(0x00000000)
        overlayLayer.isClickable = false
        overlayLayer.isFocusable = false
    }

    /** Touch affordances exist only while the on-screen pad is enabled. */
    private fun touchControlsEnabled(): Boolean = EditorPrefs.onscreenControls(this)

    /**
     * Pad settings, reached by long-pressing PAD. Platform-local, like the update
     * screens: the desktop has no touch layer, so these rows are not in Ff4Rows.
     */
    private fun showTouchPadSettings() {
        val menu = FF4Menu(this)
        fun apply() {
            val v = padView ?: return
            v.setSize(EditorPrefs.onscreenSize(this))
            v.setAlphaStyle(EditorPrefs.onscreenAlpha(this))
            v.haptics = EditorPrefs.onscreenHaptic(this)
            v.swapped = EditorPrefs.onscreenSwap(this)
            v.idleFade = EditorPrefs.onscreenFade(this)
        }
        fun rebuild() {
            val sizeLabel = when (EditorPrefs.onscreenSize(this)) { "small" -> "S"; "large" -> "L"; else -> "M" }
            val alphaLabel = when (EditorPrefs.onscreenAlpha(this)) { "dim" -> "dim"; "bright" -> "bright"; else -> "medium" }
            val hapticLabel = if (EditorPrefs.onscreenHaptic(this)) "on" else "off"
            val fadeLabel = if (EditorPrefs.onscreenFade(this)) "on" else "off"
            val swapLabel = if (EditorPrefs.onscreenSwap(this)) "swapped" else "normal"
            menu.submit(
                listOf(
                    FF4Menu.Item("Pad size", sizeLabel),
                    FF4Menu.Item("Pad opacity", alphaLabel),
                    FF4Menu.Item("Haptics", hapticLabel),
                    FF4Menu.Item("Fade when idle", fadeLabel),
                    FF4Menu.Item("Left-handed", swapLabel),
                    FF4Menu.Item("Back"),
                ),
            ) { i ->
                when (i) {
                    0 -> EditorPrefs.setOnscreenSize(
                        this,
                        when (EditorPrefs.onscreenSize(this)) { "small" -> "normal"; "large" -> "small"; else -> "large" },
                    )
                    1 -> EditorPrefs.setOnscreenAlpha(
                        this,
                        when (EditorPrefs.onscreenAlpha(this)) { "dim" -> "medium"; "bright" -> "dim"; else -> "bright" },
                    )
                    2 -> EditorPrefs.setOnscreenHaptic(this, !EditorPrefs.onscreenHaptic(this))
                    3 -> EditorPrefs.setOnscreenFade(this, !EditorPrefs.onscreenFade(this))
                    4 -> EditorPrefs.setOnscreenSwap(this, !EditorPrefs.onscreenSwap(this))
                    5 -> { clearOverlay(); return@submit }
                }
                apply()
                rebuild()
            }
        }
        rebuild()
        val info = TextView(this).apply {
            text = "Long-press PAD for these settings."
            FF4Theme.applyText(this@FF4PlayerActivity, this, FF4Theme.textSmallPx(this@FF4PlayerActivity))
            setTextColor(FF4Theme.WHITE)
            setPadding(0, 0, 0, dp(6))
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(info)
            addView(menu)
        }
        val window = FF4Window(this).apply { addView(column) }
        setOverlay(window, menu)
        window.setOnClickListener { }        // don't let taps fall through
    }

    private fun togglePause() {
        if (overlayLayer.childCount > 0) closePause() else openPause()
    }

    private fun openPause() {
        paused = true
        session?.pause()
        val state = rom?.let { RomLibrary.stateFile(it) }
        val stateInfo = when {
            state == null -> ""
            state.exists() -> "State: ${state.name}  ·  ${state.length() / 1024}K  ·  " +
                SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(state.lastModified()))
            else -> "No save state yet."
        }
        val info = TextView(this).apply {
            text = stateInfo
            FF4Theme.applyText(this@FF4PlayerActivity, this, FF4Theme.textSmallPx(this@FF4PlayerActivity))
            setTextColor(FF4Theme.YELLOW)
            setPadding(0, 0, 0, dp(6))
        }
        val menu = FF4Menu(this)
        val rows = Ff4Rows.pauseMenu(
            hasState = state?.exists() == true,
            fastForward = fastForward,
            trackerKey = "L2",
            clock = true,
            clockVisible = clockVisible,
        )
        menu.submit(rows.toMenuItems(), pauseIndex) { index ->
            pauseIndex = index
            when (rows.getOrNull(index)?.action) {
                Ff4Action.RESUME -> closePause()
                Ff4Action.SAVE_STATE -> { saveState(); closePause() }   // save, then close
                Ff4Action.LOAD_STATE -> loadState()
                // reopen, so the row shows on/off
                Ff4Action.TOGGLE_FAST_FORWARD -> { toggleFastForward(); openPause() }
                Ff4Action.OPEN_TRACKER -> { closePause(); toggleTracker() }
                Ff4Action.RECORD_FINISH -> {
                    val igt = raceClock.igtSeconds
                    if (!igtLooksReal(igt)) {
                        toast("No finish to record yet - the game clock has not started.")
                    } else {
                        finishRecorded = true
                        AppLog.event(
                            "finish",
                            "manual at igt=${com.freeenterprise.ff4.Ff4RaceClock.format(igt)}",
                        )
                        recordFinish(igt)
                    }
                    closePause()
                }
                Ff4Action.TOGGLE_CLOCK -> {
                    // Show or hide the overlay only; the clock itself keeps running, because
                    // hiding a clock must not stop a race.
                    clockVisible = !clockVisible
                    clockView?.visibility = if (clockVisible) View.VISIBLE else View.GONE
                    closePause()
                }
                Ff4Action.RESET_RACE_CLOCK -> confirm(
                    "Reset clock",
                    "Start a new attempt?\nBoth clocks return to zero. A game reset does NOT " +
                        "do this \u2014 it keeps the time.",
                    "Reset clock"
                ) {
                    raceClock.reset(android.os.SystemClock.elapsedRealtime(), raceClock.igtSeconds)
                    AppLog.event("clock", "reset by the player at igt=${raceClock.igtSeconds}s")
                    persistRaceClock()
                    closePause()
                }
                Ff4Action.RESET_CORE -> confirm(
                    "Reset core",
                    "Reset the emulator?\nUnsaved progress since the last save state is lost.",
                    "Reset"
                ) { closePause(); restartSession() }
                Ff4Action.EXIT_TO_SESSIONS -> confirm(
                    "Exit to sessions",
                    "Leave the game?\nYour battery save is written to FF4_FE first.",
                    "Exit"
                ) { finish() }
                else -> Unit
            }
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(info)
            addView(menu)
        }
        val window = FF4Window(this).apply { addView(column) }
        setOverlay(window, menu)
        window.setOnClickListener { }        // don't let taps fall through
    }

    private fun confirm(title: String, message: String, yes: String, onYes: () -> Unit) {
        com.freeenterprise.app.ff4ui.FF4Dialog.confirm(
            this, title, message, yes = yes, no = "Cancel",
            onYes = onYes,
            onNo = { },
        )
    }

    private fun closePause() {
        clearOverlay()
        paused = false
        session?.resume()
    }

    /**
     * The two-line clock, top-left.
     *
     * A View rather than pixels drawn into the emulator image: the render loop only repaints
     * on input (the flicker fix), so anything painted there would not tick. Small text, the
     * game font, read from the corner of the eye and out of the way of the picture.
     */
    private fun buildClock() {
        val view = TextView(this).apply {
            FF4Theme.applyText(this@FF4PlayerActivity, this, FF4Theme.textSmallPx(this@FF4PlayerActivity))
            setTextColor(FF4Theme.WHITE)
            setShadowLayer(2f, 1f, 1f, android.graphics.Color.BLACK)
            setPadding(dp(10), dp(8), dp(10), dp(6))
            isClickable = false
            isFocusable = false
            text = clockText(0L)
        }
        clockView = view
        attachClock()
    }

    private fun attachClock() {
        val view = clockView ?: return
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        clockLayer.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP or android.view.Gravity.START,
            ),
        )
        view.visibility = if (clockVisible) View.VISIBLE else View.GONE
    }

    /** Zeromus's battle id: 0x01B7, low byte then high, read by the game at $1800. */
    private var sawFinalBattle = false
    private var finishRecorded = false
    /** `$7EF47E` != 0: the flag the game's battle loop tests. Assumed true until read. */
    private var battleActive = true
    /** `$7E0064`: the cutscene id. 0/1/2 are the ending's three cutscenes. -1 until read. */
    private var cutsceneId = -1
    /** `$7E006A`: the current cutscene's length, which identifies it. 0 until read. */
    private var cutsceneLength = 0
    /** Last diagnostic line written, so a fight in progress does not fill the log. */
    private var lastFinishProbe: String? = null
    /**
     * The most recent believable clock reading.
     *
     * The ending begins with `jsr InitRAM` (cutscene.asm `_d66b`), which clears the clock along
     * with everything else in RAM. By the time any ending signal exists, the clock has already
     * restarted at zero - a run that reported 0:03:06 was measuring three minutes of cutscene.
     * The finish therefore has to be the last reading from before that wipe.
     */
    private var lastGoodIgt = 0L
    /** Why the last record happened, for the log. */
    private var finishSignal = ""

    /**
     * A run is finished when the final battle has been won, or when an objective seed's
     * required objectives are all complete - `Owin:game` and `Owin:crystal` end a run without
     * Zeromus. The IGT at that moment is stored on the seed, and only a faster time replaces
     * it, so a second completion cannot make a record worse.
     */
    /**
     * Party HP: the character records start at `$1000`, `$1007` is current HP (the engine's
     * own `lda $1007,x / beq ThisOneIsDead` and its 9999 cap), and slots are 0x40 apart. A
     * wipe leaves every slot at zero, which is how a loss is told from a win.
     */
    private fun partyAlive(wram: ByteArray): Boolean =
        (0 until 5).any { slot ->
            val at = 0x007 + slot * 0x40
            at + 1 < wram.size &&
                (((wram[at].toInt() and 0xFF) or ((wram[at + 1].toInt() and 0xFF) shl 8)) > 0)
        }

    private fun checkForFinish(wram: ByteArray, igt: Long) {
        if (finishRecorded) return
        // Nothing is a finish until the game's own clock is real. Before it runs, WRAM holds
        // whatever boot or a text buffer left there, and both signals below read garbage from
        // it - a build recorded 1553:56:25 for a two-minute session that way.
        if (!igtLooksReal(igt) && lastGoodIgt == 0L) return
        val battle = (wram[0x800].toInt() and 0xFF) or ((wram[0x801].toInt() and 0xFF) shl 8)
        val finalBattleNow = battle == 0x01B7
        val objectivesDone = objectiveSet?.let {
            com.freeenterprise.ff4.Ff4Objectives.withProgress(it, wram).complete
        } == true

        if (finalBattleNow) sawFinalBattle = true
        // The battle id is not cleared when a battle ends - the game leaves it at the last
        // fight's value - so "id back to 0" never happened and two honest wins went
        // unrecorded. What does change is the battle-active flag, and a win leaves the party
        // standing where a wipe does not.
        val battleOver = !battleActive || battle != 0x01B7
        // The ending is three cutscenes and the finish belongs to the first of them - the
        // solar system appearing, which is where the game shows your time. Their lengths, from
        // cutscene.asm, are what identify them:
        //   SolarSystem1 (prophecy, planets appear)  $13E0   <- the moment to record
        //   SolarSystem2 (moon departs)              $0A80
        //   EndCredits                               $0A20
        // Matching any of the three keeps the record honest if the order ever changes, and the
        // earliest match is the solar system, because that is when it starts.
        val endingCutscene = cutsceneId in 0..2 && cutsceneLength in ENDING_CUTSCENE_LENGTHS
        // The ending wipes RAM the moment it starts, so the battle id is cleared and the clock
        // restarts at zero. Both of those are the ending beginning - right where the solar
        // system appears - and the cutscene length catches it if the wipe ever stops happening.
        val ramWipedByEnding = battle == 0
        val endingSignal = endingCutscene || ramWipedByEnding || !battleActive
        val wonZeromus = sawFinalBattle && endingSignal
        if (wonZeromus && finishSignal.isEmpty()) {
            finishSignal = when {
                endingCutscene -> "ending cutscene (len=0x%04X)".format(cutsceneLength)
                ramWipedByEnding -> "ram wiped by the ending"
                else -> "battle ended"
            }
        }
        if (!wonZeromus && !objectivesDone) {
            if (sawFinalBattle) {
                val probe = "battle=0x%04X active=%s cutscene=%d len=0x%04X partyAlive=%s igt=%s"
                    .format(battle, battleActive, cutsceneId, cutsceneLength, partyAlive(wram),
                        com.freeenterprise.ff4.Ff4RaceClock.format(igt))
                if (probe != lastFinishProbe) {
                    lastFinishProbe = probe
                    AppLog.event("finish", "waiting: $probe")
                }
            }
            return
        }

        finishRecorded = true
        // Anything the ending is doing to the clock now is cutscene time; the run's time is the
        // last reading from before it started.
        val finalIgt = if (igtLooksReal(igt)) igt else lastGoodIgt
        AppLog.event(
            "finish",
            "signal=$finishSignal " +
                "igt=${com.freeenterprise.ff4.Ff4RaceClock.format(finalIgt)} " +
                "live=${com.freeenterprise.ff4.Ff4RaceClock.format(igt)} " +
                "fta=${com.freeenterprise.ff4.Ff4RaceClock.formatMs(raceClock.fastElapsedMs(android.os.SystemClock.elapsedRealtime()))} " +
                "rta=${com.freeenterprise.ff4.Ff4RaceClock.formatMs(raceClock.elapsedMs(android.os.SystemClock.elapsedRealtime()))} " +
                "via=${if (objectivesDone) "objectives" else "credits"} " +
                    "cutscene=$cutsceneId len=0x%04X resets=${raceClock.restarts}"
                        .format(cutsceneLength),
        )
        recordFinish(finalIgt)
    }

    private fun toast(message: String) {
        runOnUiThread { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }
    }

    /**
     * Sanity gate for a recorded time: the clock must be running and the value must fit the
     * session. See [com.freeenterprise.ff4.Ff4IgtSanity] for the rule and the real failure it
     * was written for.
     */
    /**
     * The ending's three cutscene lengths, from `cutscene/cutscene.asm` in the game's own
     * disassembly: SolarSystem1 `$13E0`, SolarSystem2 `$0A80`, EndCredits `$0A20`.
     */
    private val ENDING_CUTSCENE_LENGTHS = setOf(0x13E0, 0x0A80, 0x0A20)

    private fun igtLooksReal(igt: Long): Boolean {
        val realSeconds = raceClock.elapsedMs(android.os.SystemClock.elapsedRealtime()) / 1000
        // Real time is context, never a bound: RTA restarts with "Reset clock", freezes while
        // the app is closed, and a resumed save arrives with its IGT already earned.
        val ok = com.freeenterprise.ff4.Ff4IgtSanity.plausible(
            igtSeconds = igt,
            clockIsRunning = raceClock.igtIsLive,
        )
        if (!ok) {
            AppLog.event("finish", "ignored: igt=${igt}s real=${realSeconds}s live=${raceClock.igtIsLive}")
        }
        return ok
    }


    /** Store the best IGT for this seed, replacing the stored time only if this one is lower. */
    private fun recordFinish(igt: Long) {
        // Belt and braces: the gate already ran in checkForFinish, and this is the one place
        // that writes a record.
        if (!igtLooksReal(igt)) return
        val file = rom ?: return
        val meta = RomLibrary.readMeta(file)
        val previous = meta.igtSeconds
        val pretty = com.freeenterprise.ff4.Ff4RaceClock.format(igt)
        if (previous != null && previous <= igt) {
            toast("Finished in $pretty - best stays " +
                com.freeenterprise.ff4.Ff4RaceClock.format(previous))
            return
        }
        RomLibrary.writeMeta(file, meta.copy(igtSeconds = igt))
        toast("Finished in $pretty - recorded as this seed's best")
    }

    private fun clockText(rtaMs: Long, ftaMs: Long = rtaMs): String {
        // Until the ROM clock moves there is nothing meaningful to show: the bytes hold
        // whatever the boot left behind, so an em dash is honest and a number is not.
        val igt = if (raceClock.igtIsLive) {
            com.freeenterprise.ff4.Ff4RaceClock.format(raceClock.igtSeconds)
        } else {
            "\u2014"
        }
        val rta = com.freeenterprise.ff4.Ff4RaceClock.formatMs(rtaMs)
        val fta = com.freeenterprise.ff4.Ff4RaceClock.formatMs(ftaMs)
        // Order is deliberate: game time, then the fast-forward-adjusted total, then real
        // time last - the number that decides a race sits at the bottom, nearest the picture.
        return "IGT " + igt + "\n" +
            "FTA " + fta + "\n" +
            "RTA " + rta
    }

    /** 1 Hz: read the ROM's clock, then repaint both lines. */
    private fun pollClock() {
        val session = session ?: return
        val mono = android.os.SystemClock.elapsedRealtime()
        if (!raceClock.hasStarted) raceClock.begin(mono, 0L)   // first frame of this attempt
        // $1000-$18FF: game clock ($16A3), objective progress ($1520), reward-slot bits
        // ($1510) and the current battle id ($1800). One read a second covers the lot.
        // Two small reads alongside the clock.
        // $7EF47E is what the game's own battle loop tests before it advances the clock, so it
        // is non-zero while a battle is running.
        session.readMemory(REGION_WRAM, 0xF400, 0x100) { flagBytes ->
            battleActive = (flagBytes?.getOrNull(0x7E)?.toInt() ?: 0) != 0
        }
        // $7E0064 is the cutscene id, and the ending writes it: SolarSystem1 stores 0,
        // SolarSystem2 stores 1, and EndCredits stores 2 (`sta f:$000064` in cutscene.asm).
        // Watching the thing that actually starts the credits beats inferring it from the
        // battle, which is how two completed runs went unrecorded.
        session.readMemory(REGION_WRAM, 0x0000, 0x100) { sceneBytes ->
            cutsceneId = sceneBytes?.getOrNull(0x64)?.toInt() ?: -1
            // cutscene.asm stores each cutscene's length at f:$00006a (16-bit). The three
            // ending cutscenes carry distinct lengths, which is what tells them apart: the
            // id alone cannot, because SolarSystem1 uses 0 and 0 is also the idle value.
            cutsceneLength = sceneBytes?.let {
                (it.getOrNull(0x6A)?.toInt() ?: 0) or ((it.getOrNull(0x6B)?.toInt() ?: 0) shl 8)
            } ?: 0
        }
        session.readMemory(REGION_WRAM, 0x1000, 0x900) { data ->
            val wram = data ?: ByteArray(0)
            if (wram.size > 0x8FF) {
                // $16A3 is a frame counter; $16A4-$16A6 are total seconds. Reading them
                // as separate second/minute/hour fields is what made this clock wrong.
                val igt = com.freeenterprise.ff4.Ff4RaceClock.igtFromClockBytes(
                    frames = wram[0x6A3].toInt(),
                    secondsLow = wram[0x6A4].toInt(),
                    secondsHigh = wram[0x6A5].toInt(),
                    secondsHigh2 = wram[0x6A6].toInt(),
                )
                raceClock.observeIgt(igt)
                if (igtLooksReal(igt)) lastGoodIgt = igt
                checkForFinish(wram, igt)
            }
            runOnUiThread {
                val now = android.os.SystemClock.elapsedRealtime()
                clockView?.text = clockText(raceClock.elapsedMs(now), raceClock.fastElapsedMs(now))
            }
        }
        clockView?.text = clockText(raceClock.elapsedMs(mono), raceClock.fastElapsedMs(mono))
    }

    // --- persistence: the banked total survives leaving the app ---
    private fun raceClockPrefs() = getSharedPreferences("race_clock", MODE_PRIVATE)

    /**
     * Write the clocks to the seed and to storage.
     *
     * Both totals are cumulative - the race clock carries them across sessions - so this is
     * idempotent: running it on every pause, on the surface going away and on destroy cannot
     * double count. FTA is stored as a total in the metadata (what the library shows) and as
     * the *extra* over RTA in prefs, which is the form the clock needs to resume.
     */
    private fun persistRaceClock() {
        val seed = intent.getStringExtra("rom") ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        val rtaMs = raceClock.elapsedMs(now)
        val ftaMs = raceClock.fastElapsedMs(now).coerceAtLeast(rtaMs)
        raceClockPrefs().edit()
            .putLong("banked_$seed", rtaMs)
            .putLong("banked_fast_$seed", ftaMs - rtaMs)
            .apply()

        val file = rom ?: return
        try {
            val meta = RomLibrary.readMeta(file)
            val rtaSeconds = rtaMs / 1000
            val ftaSeconds = ftaMs / 1000
            if (meta.rtaSeconds != rtaSeconds || meta.ftaSeconds != ftaSeconds) {
                RomLibrary.writeMeta(
                    file, meta.copy(rtaSeconds = rtaSeconds, ftaSeconds = ftaSeconds),
                )
            }
        } catch (_: Exception) {
            // A library that cannot be written must not interrupt play.
        }
    }

    /**
     * Pick the clocks up where the last session left them.
     *
     * The seed's metadata is the authority - it survives cleared preferences and a renamed
     * file - and prefs are the crash cache; the larger of each pair wins so a stale write
     * can never lose time. FTA is restored as the *extra* over RTA, which is what the clock
     * accumulates internally.
     */
    private fun restoreRaceClock() {
        val seed = intent.getStringExtra("rom") ?: return
        val prefs = raceClockPrefs()
        val meta = try { rom?.let { RomLibrary.readMeta(it) } } catch (_: Exception) { null }
        val rtaMs = maxOf(
            (meta?.rtaSeconds ?: 0L) * 1000L,
            prefs.getLong("banked_$seed", 0L),
        )
        val ftaMs = maxOf(
            (meta?.ftaSeconds ?: 0L) * 1000L,
            rtaMs + prefs.getLong("banked_fast_$seed", 0L),
        )
        if (rtaMs > 0L || ftaMs > 0L) {
            raceClock.adoptBanked(rtaMs, (ftaMs - rtaMs).coerceAtLeast(0L))
        }
    }

    private fun showError(message: String) {
        val menu = FF4Menu(this)
        menu.submit(
            listOf(
                FF4Menu.Item("Retry"),
                FF4Menu.Item("Exit"),
            )
        ) { index ->
            when (index) {
                0 -> { closePause(); restartSession() }
                1 -> finish()
            }
        }
        val text = TextView(this).apply {
            text = message
            FF4Theme.applyText(this@FF4PlayerActivity, this, FF4Theme.textSmallPx(this@FF4PlayerActivity))
            setTextColor(FF4Theme.PINK)
            setPadding(0, 0, 0, dp(10))
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text)
            addView(menu)
        }
        val window = FF4Window(this).apply { addView(column) }
        paused = true
        session?.pause()
        setOverlay(window, menu)
    }

    // ------------------------------------------------------------- tracker

    /**
     * Select shows the tracker: which of FE's checks are done (treasure
     * switches at WRAM $12A0, the same array FE's own stats.f4c counts) and
     * which key items the party holds. Read from live WRAM, not the save file,
     * so it reflects the current game state.
     */
    private fun toggleTracker() {
        if (trackerOpen) {
            closeTracker()
            return
        }
        trackerPage = 0                       // always open on the key-item page
        readAndShowTracker()
    }

    private fun readAndShowTracker() {
        val session = session ?: return
        // Bank $7E, field game state $1000-$17FF.
        session.readMemory(REGION_WRAM, 0x1000, 0x800) { data ->
            lastWram = data
            showTracker(buildTrackerText(data))
        }
    }

    private fun turnTrackerPage(delta: Int) {
        val count = trackerPages.ifEmpty { listOf(PAGE_KEY_ITEMS) }.size
        trackerPage = (trackerPage + delta + count) % count
        val data = lastWram ?: run { readAndShowTracker(); return }
        showTracker(buildTrackerText(data))
    }

    private fun buildTrackerText(wram: ByteArray?): String {
        if (wram == null || wram.isEmpty()) {
            return "No game state available yet.\nStart or load a game first."
        }
        val pages = trackerPages.ifEmpty { listOf(PAGE_KEY_ITEMS) }
        val pageId = pages[trackerPage.mod(pages.size)]
        return when (pageId) {
            PAGE_OBJECTIVES -> objectivesPage(wram, pageIndex = trackerPage.mod(pages.size) + 1, pageCount = pages.size)
            PAGE_CHECKS -> checksPage(wram)
            else -> keyItemPage(wram)
        }
    }

    /**
     * Objectives, read from the ROM's own list and the live progress bytes.
     *
     * This is the page the seed is actually played against when it has objectives, and it
     * needs no spoiler: the codes, thresholds and required count are in the ROM and the
     * progress is at `$7E1520`.
     */
    private fun objectivesPage(wram: ByteArray, pageIndex: Int = 1, pageCount: Int = 1): String {
        val set = objectiveSet ?: return "This seed has no objectives.\n"
        val live = com.freeenterprise.ff4.Ff4Objectives.withProgress(set, wram)
        val sb = StringBuilder()
        sb.append("PAGE $pageIndex / $pageCount   OBJECTIVES\n\n")
        for (line in com.freeenterprise.ff4.Ff4Objectives.lines(live)) sb.append(line).append('\n')
        sb.append('\n').append(live.footer()).append('\n')
        return sb.toString()
    }

    /**
     * Page 1 — key item checks.
     *
     * Lists the *locations* only, with a mark for the ones already checked; it
     * deliberately does not say which item sits where, so the page can be used
     * without spoiling the seed.
     */
    private fun keyItemPage(wram: ByteArray): String {
        val sb = StringBuilder()
        val held = Ff4Save.keyItems(wram, 0)
        val heldSet = held.map { normalise(it) }.toSet()
        // Seed metadata is the normal source; a spoiler file beside the ROM is
        // honoured too, so one downloaded from the website also works.
        val romFile = rom
        val meta = romFile?.let { RomLibrary.readMeta(it) }
        val seenStored = meta?.seenKeyItems.orEmpty()
        val seenSet = seenStored.map { normalise(it) }.toSet()
        // Items seen at any point stay ticked: the bag drops the Package when it
        // is delivered in Mist, and the Rat Tail and Pan when they are traded.
        val obtained = heldSet + seenSet
        val newlySeen = held.filterNot { normalise(it) in seenSet }
        if (newlySeen.isNotEmpty() && romFile != null && meta != null) {
            RomLibrary.writeMeta(romFile, meta.copy(seenKeyItems = seenStored + newlySeen))
        }
        // Drop placeholders like "Pink Tail ... (not available)" — they are not
        // checks. Whether one appears depends on the flags (Pass only exists with
        // Pkey, for instance), which is why the usable count is 16 or 17.
        val locations = (meta?.keyItems.orEmpty().ifEmpty {
            rom?.let { Spoiler.keyItemLocations(RomLibrary.spoilerFile(it)) }.orEmpty()
        }).filterNot { (_, place) -> place.contains("not available", ignoreCase = true) }

        val pageNo = trackerPages.indexOf(PAGE_KEY_ITEMS).let { if (it < 0) 0 else it } + 1
        val pageTotal = trackerPages.ifEmpty { listOf(PAGE_KEY_ITEMS) }.size
        sb.append("PAGE $pageNo / $pageTotal   KEY ITEM CHECKS\n\n")
        if (locations.isEmpty()) {
            // No spoiler: list the engine's key items with what RAM knows (obtained or
            // not). Locations are the only thing that genuinely needs spoiler data.
            sb.append(heldOnlyKeyItems(obtained))
        } else {
            var checked = 0
            for ((name, place) in locations) {
                // The engine's own "have I been there" flag decides it. The other
                // two rules only cover what it does not track (Pass, and anything
                // held but not yet flagged) and can never un-tick a found item.
                val index = feKeyItemIndex(name)
                val isChecked = (index != null && feKeyItemFound(wram, index)) ||
                    isFreeStartingItem(place) || normalise(name) in obtained
                if (isChecked) checked++
                sb.append(" %s %s\n".format(if (isChecked) "\u2713" else "\u00b7", place.take(38)))
            }
            sb.append("\n %d / %d checked\n".format(checked, locations.size))
            sb.append(" \u2713 = check done.\n")
            sb.append(" Where each item is stays in the spoiler.\n")
        }
        return sb.toString()
    }

    /** Page 2 — the checks summary. */
    /**
     * Key items without a spoiler: name and whether it has been obtained.
     *
     * The rows are the engine's own 17-item order (`FE_KEY_ITEM_INDEX`), so the list is the
     * same one the ROM ticks.
     */
    private fun heldOnlyKeyItems(obtained: Set<String>): String {
        val sb = StringBuilder()
        var got = 0
        for ((name, index) in FE_KEY_ITEM_INDEX.entries.sortedBy { it.value }) {
            val display = FE_KEY_ITEM_DISPLAY[name] ?: name
            val have = name in obtained
            if (have) got++
            sb.append(if (have) "\u2713 " else "\u00b7 ").append(display).append('\n')
            // `index` documents that this row is bit `index` of $7E1500, which is where
            // `obtained` came from; kept so the order and the ROM can be checked together.
            if (index < 0) sb.append("")
        }
        sb.append('\n').append("$got of ${FE_KEY_ITEM_INDEX.size} key items\n")
        sb.append("(locations need this seed's spoiler)\n")
        return sb.toString()
    }

    private fun checksPage(wram: ByteArray): String {
        val sb = StringBuilder()
        val progress = CheckDb.progress(this, wram, 0x2A0)
        val pageNo = trackerPages.indexOf(PAGE_CHECKS).let { if (it < 0) 0 else it } + 1
        val pageTotal = trackerPages.ifEmpty { listOf(PAGE_KEY_ITEMS) }.size
        sb.append("PAGE $pageNo / $pageTotal   CHECKS\n\n")
        sb.append("TOTAL   %d / %d\n".format(progress.opened, progress.total))
        for (world in listOf("Overworld", "Underworld", "Moon")) {
            val (o, t) = progress.byWorld[world] ?: continue
            sb.append("  %-11s %3d / %3d\n".format(world, o, t))
        }
        sb.append("\nBY AREA  (most remaining first)\n")
        for ((area, o, t) in progress.byArea.take(14)) {
            sb.append("  %-22s %3d / %3d\n".format(area.take(22), o, t))
        }
        return sb.toString()
    }

    /**
     * True for the seed's starting item, which is free the moment gameplay begins.
     *
     * The engine only lists a key item at "Starting item" when it is handed to you
     * at the start — that is exactly what the slot means (`Kstart:rat` moves the
     * Rat Tail there, and `Kstart:zonk` leaves the slot holding a junk item such as
     * Cure1, so no row is printed at all). The wiki's "flags that turn off free
     * starting items" therefore need no special handling: their absence *is* the
     * missing row.
     *
     * This cannot be answered from the bag, because the bag no longer holds it once
     * the Package is delivered in Mist. Hence: ticked unconditionally.
     */
    private fun isFreeStartingItem(place: String): Boolean = normalise(place) == "startingitem"

    /**
     * The engine's own key-item tracker, in its own order.
     *
     * `FreeEnt/scripts/tracker.f4c` lists 17 key items (`Tracker__KeyItemCodes`),
     * and index i owns bit i of `Tracker__KeyItemFoundFlags`. That bit is set by
     * `Rewards__DeliverKeyItemSideEffects` the moment the item is handed over, and
     * cleared by `first_launch.f4c` when a game starts. It is the engine's own
     * answer to "have I been there?", which is what this page is for — and why
     * asking the item bag was the wrong question.
     *
     * Four of the 17 are not items from the usual key-item range: the engine
     * borrows a sword ($19 Legend), a weapon ($3E Spoon), a consumable ($C8
     * Crystal) and the dummy slot ($FC Hook). Scanning the bag for $E7-$FA could
     * never see those four, so the old approach topped out at 13 of 17 however
     * much you played.
     */
    private val FE_KEY_ITEM_INDEX = mapOf(
        "package" to 0, "sandruby" to 1, "legendsword" to 2, "baronkey" to 3,
        "twinharp" to 4, "earthcrystal" to 5, "magmakey" to 6, "towerkey" to 7,
        "hook" to 8, "lucakey" to 9, "darkcrystal" to 10, "rattail" to 11,
        "adamant" to 12, "pan" to 13, "spoon" to 14, "pinktail" to 15,
        "crystal" to 16,
    )

    /** How the engine's key items read on screen, in the game's own wording. */
    private val FE_KEY_ITEM_DISPLAY = mapOf(
        "package" to "Package", "sandruby" to "SandRuby", "legendsword" to "Legend Sword",
        "baronkey" to "Baron Key", "twinharp" to "TwinHarp", "earthcrystal" to "Earth Crystal",
        "magmakey" to "Magma Key", "towerkey" to "Tower Key", "hook" to "Hook",
        "lucakey" to "Luca Key", "darkcrystal" to "Darkness Crystal", "rattail" to "Rat Tail",
        "adamant" to "Adamant", "pan" to "Pan", "spoon" to "Spoon", "pinktail" to "Pink Tail",
        "crystal" to "Crystal",
    )

    private fun feKeyItemIndex(name: String): Int? = FE_KEY_ITEM_INDEX[normalise(name)]

    /**
     * Bit [index] of the engine's found flags. `Tracker__LocateBit` derives the byte
     * as index >> 3 and the bit as index & 7, least-significant bit first.
     */
    private fun feKeyItemFound(wram: ByteArray, index: Int): Boolean {
        val offset = KEY_ITEM_FOUND_OFFSET + (index shr 3)
        if (offset < 0 || offset >= wram.size) return false
        return (wram[offset].toInt() and (1 shl (index and 7))) != 0
    }

    /** Loose name match between the spoiler and the inventory item names. */
    private fun normalise(name: String): String {
        val n = name.lowercase().replace(" ", "").replace("_", "")
        return when (n) {
            "darknesscrystal" -> "darkcrystal"
            else -> n
        }
    }

    private fun showTracker(text: String) {
        trackerOpen = true
        paused = true
        session?.pause()
        val view = TextView(this).apply {
            this.text = text
            FF4Theme.applyText(this@FF4PlayerActivity, this, FF4Theme.textSmallPx(this@FF4PlayerActivity))
            setTextColor(FF4Theme.WHITE)
        }
        val hint = TextView(this).apply {
            this.text = "\u25c0 \u25b6  page      L2 / B  close"
            FF4Theme.applyText(this@FF4PlayerActivity, this, FF4Theme.textSmallPx(this@FF4PlayerActivity))
            setTextColor(FF4Theme.YELLOW)
            setPadding(0, dp(8), 0, 0)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(view)
            addView(hint)
        }
        val window = FF4Window(this).apply { addView(column) }
        setOverlay(window, null)
        // tapping the backdrop closes it, but only when touch controls are on
        if (touchControlsEnabled()) overlayLayer.setOnClickListener { closeTracker() }
    }

    private fun closeTracker() {
        trackerOpen = false
        clearOverlay()
        paused = false
        session?.resume()
    }

    // ---------------------------------------------------------- save states

    private fun saveState() {
        val file = rom ?: return
        val state = RomLibrary.stateFile(file)
        session?.saveState(state.absolutePath) { ok ->
            Toast.makeText(
                this,
                if (ok) "Saved state to ${state.name}" else "Save state failed: ${EmulatorBridge.nativeLastError()}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun loadState() {
        val file = rom ?: return
        val state = RomLibrary.stateFile(file)
        if (!state.exists()) {
            Toast.makeText(this, "No save state yet.", Toast.LENGTH_SHORT).show()
            return
        }
        session?.loadState(state.absolutePath) { ok ->
            Toast.makeText(
                this,
                if (ok) "Loaded state" else "Load state failed: ${EmulatorBridge.nativeLastError()}",
                Toast.LENGTH_SHORT
            ).show()
            if (ok) closePause()
        }
    }

    // ------------------------------------------------------------ fast forward

    /** L button / SAVE: flush the battery save to the session's .srm. */
    private fun quickSave() {
        session?.flushSave()
        Toast.makeText(this, "Saved to FF4_FE", Toast.LENGTH_SHORT).show()
    }

    private fun toggleFastForward() {
        fastForward = !fastForward
        session?.setFastForward(fastForward)
        // FTA follows the emulator's real rate: EmulatorSession runs 3x while held, so
        // one real second is three seconds of game. Stated here rather than assumed by
        // the clock, because the desktop build runs 4x.
        raceClock.fastForwardMultiplier = 3
        raceClock.setFastForward(fastForward, android.os.SystemClock.elapsedRealtime())
        updateFastForwardButton()   // the FF button turns yellow while active
    }

    private fun updateFastForwardButton() {
        padView?.setFastForward(fastForward)
    }

    private fun restartSession() {
        val file = rom ?: return
        overlayLayer.removeAllViews()
        overlayLayer.isClickable = false
        overlayLayer.setBackgroundColor(0x00000000)
        paused = false
        fastForward = false
        updateFastForwardButton()
        stopSession()
        startSession(surfaceView.holder.surface)
    }

    // ----------------------------------------------------------------- input

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.repeatCount > 0 && heldKeys.contains(keyCode)) return true

        // A physical controller is in play — drop the on-screen pad (no-op once off)
        if (isGamepadKey(keyCode)) hideTouchControlsForController()

        if (trackerOpen) {
            when (keyCode) {
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { closeTracker(); return true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { turnTrackerPage(-1); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { turnTrackerPage(1); return true }
            }
        }

        // App buttons.
        //   Start            = our QoL menu (FF4's own field menu is the top face
        //                      button; the game's Start only pauses in combat,
        //                      which our menu does anyway)
        //   L2 trigger       = checks tracker
        //   R2 trigger       = fast-forward toggle
        //   L1/R1, Select    = NOT ours — forwarded to the game (FE uses L+R to
        //                      flee, and Select for its own tracker)
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> {
                togglePause()
                return true
            }
            // L2/R2 (the triggers) are ours; L1/R1 (the shoulder buttons) are
            // forwarded to the game, because Free Enterprise uses L+R to flee.
            KeyEvent.KEYCODE_BUTTON_L2 -> {
                toggleTracker()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_R2 -> {     // toggle, not hold
                toggleFastForward()
                return true
            }
            // D-pad centre / Enter used to forward START to the game. The game's
            // only use of Start is pausing in combat, which our menu does, so it
            // opens our menu instead (never double-open while paused).
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (paused || trackerOpen) return super.onKeyDown(keyCode, event)
                togglePause()
                return true
            }
            KeyEvent.KEYCODE_BACK -> {
                confirm(
                    "Exit to sessions",
                    "Leave the game?\nYour battery save is written to FF4_FE first.",
                    "Exit"
                ) { finish() }
                return true
            }
        }

        // While an overlay is up, swallow everything the overlay did not use.
        // Otherwise unhandled keys (notably LEFT/RIGHT, which FF4Menu ignores)
        // fall through to Android's focus navigation and move focus off the menu
        // onto a background view — the "lose focus in the in-game menu" bug.
        if (paused || trackerOpen) return true

        val id = joypadId(keyCode) ?: return super.onKeyDown(keyCode, event)
        heldKeys.add(keyCode)
        session?.setUp(id)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val id = joypadId(keyCode) ?: return super.onKeyUp(keyCode, event)
        heldKeys.remove(keyCode)
        session?.setDown(id)
        return true
    }

    override fun onGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        val fromController = event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK ||
            event.source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            event.source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD
        if (fromController) hideTouchControlsForController()

        if (paused) return super.onGenericMotionEvent(event)
        val x = event.getAxisValue(android.view.MotionEvent.AXIS_X)
        val y = event.getAxisValue(android.view.MotionEvent.AXIS_Y)
        val hatX = event.getAxisValue(android.view.MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y)
        if (event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK ||
            event.source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD
        ) {
            session?.let { s ->
                s.setUpOrDown(EmulatorBridge.LEFT, x < -0.5f || hatX < -0.5f)
                s.setUpOrDown(EmulatorBridge.RIGHT, x > 0.5f || hatX > 0.5f)
                s.setUpOrDown(EmulatorBridge.UP, y < -0.5f || hatY < -0.5f)
                s.setUpOrDown(EmulatorBridge.DOWN, y > 0.5f || hatY > 0.5f)
            }
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    private fun joypadId(keyCode: Int): Int? = when (keyCode) {
        // Swapped so the pad's lower button confirms, matching how FF4's menus read.
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_1 -> EmulatorBridge.A
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_2 -> EmulatorBridge.B
        // Positional match: the pad's top button is FF4's field menu (SNES X).
        KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_4 -> EmulatorBridge.X
        KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_3 -> EmulatorBridge.Y
        KeyEvent.KEYCODE_DPAD_UP -> EmulatorBridge.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> EmulatorBridge.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> EmulatorBridge.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> EmulatorBridge.RIGHT
        // Select belongs to the game in Free Enterprise
        KeyEvent.KEYCODE_BUTTON_SELECT -> EmulatorBridge.SELECT
        // Shoulder buttons go to the game: FE uses L+R to run from battle
        KeyEvent.KEYCODE_BUTTON_L1 -> EmulatorBridge.L
        KeyEvent.KEYCODE_BUTTON_R1 -> EmulatorBridge.R
        // NOTE: Start is deliberately NOT forwarded — it opens our system menu,
        // and the game's only use of it (pause in combat) is covered by that.
        else -> null
    }
}