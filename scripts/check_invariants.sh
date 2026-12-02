#!/usr/bin/env bash
# Guards against changes that look applied but are not.
#
# Three separate bugs shipped because a patch "applied" (the property, call site
# or file was there) while the behaviour was still wrong or the code had silently
# vanished:
#   1. the "Check for updates" menu entry was lost in a bulk rewrite
#   2. the spoiler file was never written — the write existed in no commit
#   3. the progress heading was hardcoded in update(), clobbering the caller's title
#   4. the key-item parser required three dots, truncating an 18-entry section to 9
# Each assertion below fails loudly if one of those regresses. Run before releasing.
set -uo pipefail
cd "$(dirname "$0")/.."
J=app/src/main/java/com/freeenterprise/app
fails=0
ok()   { printf '  \033[32mok\033[0m   %s\n' "$1"; }
bad()  { printf '  \033[31mFAIL\033[0m %s\n' "$1"; fails=$((fails+1)); }
has()    { grep -q -- "$2" "$1" && ok "$3" || bad "$3"; }
hasnot() { grep -q -- "$2" "$1" && bad "$3" || ok "$3"; }

echo "Doors and entrances are offered"
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4FlagModel.kt 'const val DOORS_ENABLED = true' \
    "the switch is on"
has "$J/UiSpec.kt" 'Ff4FlagEditor.DOORS_ENABLED' \
    "the editor reads the one switch in :core"
has "$J/Presets.kt" 'usesHiddenFeature' \
    "and the preset loader reads the same one"
hasnot "$J/UiSpec.kt" 'const val DOORS_ENABLED' \
    "the switch is not duplicated in the app"
has core/src/test/kotlin/com/freeenterprise/ff4/Ff4FlagEditorTest.kt 'are offered' \
    "a test pins the section as offered"

echo "Menu logic a player can trust"
has "$J/FF4FlagEditorActivity.kt" 'flagsLoaded' \
    "the editor cannot publish an empty model before the decode"
has "$J/FF4GenerateActivity.kt" 'Choose a preset or set some flags first' \
    "generation refuses a blank flagset"
has "$J/FF4GenerateActivity.kt" 'Flags: $raw' "the status names the flags straight away"
has "$J/FF4GenerateActivity.kt" 'FLAG_ACTIVITY_CLEAR_TOP' \
    "the library replaces the completed screen instead of stacking on it"
hasnot "$J/FF4GenerateActivity.kt" 'GENERATE_AGAIN -> { FlagSession.clear()' \
    "Generate Again keeps the flags it is generating with"

echo "Updates install in the app"
has "$J/AppInstaller.kt" 'packageInstaller' "the APK is committed to an installer session"
has "$J/AppInstaller.kt" 'canRequestPackageInstalls' "the install permission is checked"
has "$J/FF4MainActivity.kt" 'pendingUpdate' "a download waiting on permission is remembered"
has "$J/FF4MainActivity.kt" 'Restart now' "and the player is offered the restart"
has "$J/FF4MainActivity.kt" 'showReleaseNotes' "release notes are shown in the app"
has "$J/ff4ui/FF4NotesDialog.kt" 'FF4Window' "in an FF4 blue window"
has "$J/ff4ui/FF4NotesDialog.kt" 'ScrollView' "that scrolls, because notes are long"
# Settings is the newcomer's page: appearance and the log, nothing about interfaces.
hasnot "$J/FF4MainActivity.kt" 'Open classic UI now' "the classic-UI switch is gone from Settings"
hasnot "$J/FF4MainActivity.kt" 'FF4Menu.Item("Interface"' "and so is the interface row"
has "$J/FF4MainActivity.kt" 'Ff4ReleaseNotes.lines' "rendered from the release body, not a web page"
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4ReleaseNotes.kt 'fun lines' \
    "the markdown flattener is a tested core function"
has "$J/AppInstaller.kt" 'installedSignerSha256' "the download must be signed by our key"

echo "Diagnostics a tester can actually send"
has "$J/AppLog.kt" 'freeenterprise.log' "logs go to a readable file"
has "$J/AppLog.kt" 'RomLibrary.folder(context)' \
    "in the FF4_FE folder the player already uses"
has "$J/AppLog.kt" 'MAX_BYTES' "the log rotates instead of growing forever"
has "$J/FeApp.kt" 'setDefaultUncaughtExceptionHandler' \
    "crashes are written to the log"
has "$J/FF4MainActivity.kt" 'shareLog' "Settings can share it"
has "$J/FF4GenerateActivity.kt" 'AppLog.event(' "generation is logged"
has "$J/FF4PlayerActivity.kt" 'AppLog.event(' "finishes and ignored clocks are logged"

echo "Documentation stays current"
python3 scripts/update_readme.py --check >/dev/null 2>&1 && ok "README's generated block is current" \
    || bad "README's generated block is stale (run scripts/update_readme.py)"
python3 scripts/make_objective_table.py --check >/dev/null 2>&1 && ok "objective names match the engine" \
    || bad "objectives.json is stale (run scripts/make_objective_table.py)"

echo "Progress overlay"
has    "$J/ff4ui/FF4ProgressOverlay.kt" 'stageText.text = title' \
       "update() uses the caller's title"
hasnot "$J/ff4ui/FF4ProgressOverlay.kt" 'stageText.text = "' \
       "no hardcoded heading in the overlay"
has    "$J/FF4MainActivity.kt" 'title = "DOWNLOADING UPDATE"' "APK download labels its window"
has    "$J/FF4MainActivity.kt" 'title = "UPDATING ENGINE"'    "engine update labels its window"

echo "Stable menu geometry"
has    "$J/ff4ui/FF4Activity.kt"     'pinBoxHeights'          "boxes are pinned to a fixed height"
has    "$J/ff4ui/FF4MenuActivity.kt" 'pinBoxHeights'          "the menus pin them"
has    "$J/FF4FlagEditorActivity.kt" 'pinBoxHeights'          "the flag editor pins them too"
hasnot "$J/ff4ui/FF4MenuActivity.kt" 'View.GONE'              "the status slot is never collapsed"
hasnot app/src/main/res/layout/activity_ff4_menu.xml 'visibility="gone"' "the status slot reserves its space in XML"
has    app/src/main/res/values/themes.xml 'windowAnimationStyle' "menu switches are not animated"
has    "$J/FF4MainActivity.kt"       'defaultStatus'          "the main menu fills its status box"

echo "Install-safe manifest"
# A hardcoded authority collides with the installed public app, and Android then
# reports only "App not installed". Every build must own its own names.
has    app/src/main/AndroidManifest.xml '${applicationId}.fileprovider' "the FileProvider authority follows the application id"
hasnot app/src/main/AndroidManifest.xml 'authorities="com.freeenterprise.app.fileprovider"' "no hardcoded authority"
has    "$J/RetroArchLauncher.kt" 'packageName}.fileprovider' "and the runtime lookup follows the package"

echo "Dev build identity"
has    app/build.gradle.kts 'applicationIdSuffix = ".dev"' "a test build installs beside the public app"
has    app/build.gradle.kts 'versionNameSuffix = "-dev"'  "and says so in the version string"

echo "Desktop build"
has    scripts/make_linux_test_build.sh 'python_ext'                       "the Linux build ships the engine"
has    desktop/native/Makefile        'libff4input.so'                   "controller support is built"
has    desktop/native/Makefile        'Makefile.common'                  "the Linux core shares the Android source list"
has    desktop/native/Makefile        'ff4emu.cpp'                       "and reuses the Android bridge file"
has    desktop/native/shim/android/log.h '__android_log_print'           "with only a log shim for Linux"
has    desktop/src/main/kotlin/com/freeenterprise/app/emulator/EmulatorBridge.kt 'package com.freeenterprise.app.emulator' "the desktop bridge matches the JNI symbol names"

echo "ff4dump harness"
has    tools/ff4dump/Makefile 'Makefile.common'   "the harness shares the Android source list"
has    tools/ff4dump/main.cpp 'Tracker__KeyItemFoundFlags' "and decodes the engine's flags"

echo "Portable core"
has    "$J/ff4ui/FF4Window.kt" 'Ff4WindowChrome.of'            "window chrome comes from the core"
has    core/src/main/kotlin/com/freeenterprise/ff4/Ff4WindowChrome.kt 'Ff4WindowChrome' "the core owns the chrome model"
has    core/src/main/kotlin/com/freeenterprise/ff4/Ff4Scale.kt       'SNES_SHORT_EDGE_PX' "the core owns the layout unit"
has    core/src/main/kotlin/com/freeenterprise/ff4/Ff4Palette.kt     'BLUE_SELECTED'      "the core owns the palette"
has    core/src/main/kotlin/com/freeenterprise/ff4/Ff4Menu.kt        'Ff4MenuModel'       "the core owns menu navigation"
has    "$J/ff4ui/FF4Menu.kt"       'Ff4MenuModel'                "and the menu uses it"
has    core/src/main/kotlin/com/freeenterprise/ff4/Ff4ProgressBarChrome.kt 'Ff4ProgressBarChrome' "the core owns the progress bar"
has    "$J/ff4ui/FF4ProgressBar.kt" 'Ff4ProgressBarChrome.of'     "and the bar uses it"
if grep -rq 'android\.\|java\.awt\|javax\.swing\|java\.io\|java\.nio' core/src/main/kotlin 2>/dev/null; then
  bad "the core must not depend on Android, AWT, Swing or file IO"
else
  ok "the core is pure: no Android, AWT, Swing or file IO"
fi

echo "Screen edges and icon"
has    "$J/ff4ui/FF4Activity.kt"     'settleEdgeBuffer'         "menus keep clear of rounded corners"
has    "$J/ff4ui/FF4MenuActivity.kt" 'settleEdgeBuffer'         "and settle it before the first frame"
hasnot "$J/ff4ui/FF4Activity.kt"     'if (keepsScreenEdgeBuffer) applyEdgeBuffer()' "never after the first frame"
hasnot "$J/FF4PlayerActivity.kt"     'keepsScreenEdgeBuffer'    "the emulator play screen is NOT insetted"
has    "$J/ff4ui/FF4MenuActivity.kt" 'keepsScreenEdgeBuffer'    "the menus opt in"
has    "$J/FF4FlagEditorActivity.kt" 'keepsScreenEdgeBuffer'    "the flag editor opts in"
has    scripts/make_icons.py         'emblem_crop'              "legacy icons crop to the artwork"
has    scripts/make_icons.py         'content_box'              "the icon script finds the emblem"
hasnot scripts/make_icons.py         'legacy = scaled(src,'     "legacy icons are not the raw canvas"

echo "Update path"
has    "$J/FF4MainActivity.kt" 'Check for updates'        "the update menu entry exists"
has    "$J/UpdateChecker.kt"   'api.github.com'           "release feed is queried"
has    app/src/main/AndroidManifest.xml 'android.permission.INTERNET'              "INTERNET declared"
has    app/src/main/AndroidManifest.xml 'REQUEST_INSTALL_PACKAGES'                 "install permission declared"

echo "Back never leaves the app by accident"
has    "$J/ff4ui/FF4MenuActivity.kt" 'menuLayer = key'        "the menu layer is tracked"
has    "$J/FF4MainActivity.kt"       'menuLayer != "main"'    "back goes up a layer"
has    "$J/FF4MainActivity.kt"       'confirmQuit'            "and leaving is confirmed"
has    "$J/FF4MainActivity.kt"       'Leave Free Enterprise'   "the confirmation says what is kept"
has    "$J/ff4ui/FF4MenuActivity.kt" 'KEYCODE_BUTTON_B'       "pad B counts as Back"
# The bug on devices: 0.1.25 was built before the layer tracking, so the update
# check's results screen closed the app on Back. The old branch is the regression.
hasnot "$J/FF4MainActivity.kt"       'if (inSettings) {'       "no settings-only Back branch"

echo "Key-item tracking"
has    "$J/FF4GenerateActivity.kt" 'keyItems = Spoiler.keyItemLocations' "generation records key items"
has    "$J/FF4GenerateActivity.kt" 'RomLibrary.save('                    "generation saves the seed"
has    "$J/RomLibrary.kt"          '"key_items"'                         "metadata serialises key items"
has    "$J/FF4PlayerActivity.kt"   'meta?.keyItems'                      "tracker reads them from metadata"
has    "$J/FF4PlayerActivity.kt"   'not available'                       "placeholders are filtered"
has    "$J/FF4PlayerActivity.kt"   'isFreeStartingItem'                 "free starting item is always ticked"
has    "$J/FF4PlayerActivity.kt"   'KEY_ITEM_FOUND_OFFSET = 0x500'      "the engine's found flags are read"
has    "$J/FF4PlayerActivity.kt"   'feKeyItemFound'                     "page 1 ticks from the engine, not the bag"
has    "$J/FF4PlayerActivity.kt"   'FE_KEY_ITEM_INDEX'                  "the engine's 17-item table is present"
has    "$J/FF4PlayerActivity.kt"   '"legendsword" to 2'                 "incl. Legend, which the bag could never see"
has    "$J/FF4PlayerActivity.kt"   '"spoon" to 14'                      "incl. Spoon, likewise"
has    "$J/FF4PlayerActivity.kt"   '"crystal" to 16'                    "incl. Crystal, likewise"
has    "$J/FF4PlayerActivity.kt"   '"hook" to 8'                        "incl. Hook, likewise"
has    "$J/FF4PlayerActivity.kt"   'seenKeyItems'                       "obtained items are remembered"
hasnot "$J/FF4PlayerActivity.kt"   'held.contains(normalise(name))'     "no inventory-only check (un-ticks traded items)"
has    "$J/RomLibrary.kt"          '"seen_key_items"'                   "metadata stores what was obtained"
hasnot "$J/Spoiler.kt"             '\\\\\\.{3,}'                          "parser accepts short dot runs"

echo "Menus are defined once, and dispatched by action"
# Both platforms dispatch the *shared* menus on Ff4Action. Dispatching on a row index
# is how the desktop Exit row came to check for updates: the platforms offered
# different rows, so position 2 meant different things. Platform-local menus (the
# update results, a .srm picker) may still use indices - they exist on one platform.
A=app/src/main/java/com/freeenterprise/app
D=desktop/src/main/kotlin/com/freeenterprise/desktop/Main.kt
has    "$A/FF4MainActivity.kt"     'rows.getOrNull(i)?.action'      "Android main menu: by action"
has    "$A/FF4PlayActivity.kt"     'rows.getOrNull(i)?.action'      "Android session/save menus: by action"
has    "$A/FF4GenerateActivity.kt" 'rows.getOrNull(i)?.action'      "Android generate/completed: by action"
has    "$A/FF4PlayerActivity.kt"   'rows.getOrNull(index)?.action'  "Android pause menu: by action"
hasnot "$A/FF4MainActivity.kt"     'submitMenu("main", Ff4Rows'     "Android main menu is not index-built inline"
has    "$D" 'Ff4Action.EXIT_APP'                                  "desktop: Exit quits, whatever its position"
has    "$D" 'libraryRows().getOrNull(libraryModel.selected)?.action' "desktop main menu: by action"
has    "$D" 'generateRows().getOrNull(flagSelected)?.action'       "desktop generate: by action"
has    "$D" 'actionRows().getOrNull(actionsSelected)?.action'      "desktop session actions: by action"
has    "$D" 'pauseRows().getOrNull(index)?.action'                 "desktop pause menu: by action"
hasnot "$D" 'when (libraryModel.activationTarget())'              "desktop main menu is not dispatched by index"
# Rows are built only from the shared definitions, never by a platform.
owned=0
for f in "$A"/*.kt "$D" ; do
    if grep -q 'Ff4Row(' "$f"; then bad "$(basename "$f") builds its own rows instead of using Ff4Rows"; owned=1; fi
done
[ "$owned" -eq 0 ] && ok "rows come from Ff4Rows only"
# The editor's three-line detail box must be reserved by the layout, or it covers the menu.
has "$D" 'hintLines = detail.size'                                   "editor reserves its detail box height"
has "core/src/main/kotlin/com/freeenterprise/ff4/Ff4ScreenLayout.kt" 'hintLines: Int = 1' \
    "the layout takes the hint line count"

echo "The base ROM is found the same way in both builds"
# Two copies of this logic drifted once already: the AppImage looked only for ff2.smc
# with no MD5 check, so a .sfc or a differently-named dump was ignored.
[ -f scripts/rom-discovery.sh ] && ok "one definition exists" || bad "scripts/rom-discovery.sh is missing"
for b in scripts/make_linux_test_build.sh scripts/make_linux_appimage.sh; do
    has "$b" 'scripts/rom-discovery.sh' "$(basename "$b"): splices the shared discovery"
    has "$b" '@@ROM_DISCOVERY@@'        "$(basename "$b"): has a splice point"
done
hasnot scripts/make_linux_appimage.sh 'MD5_V10=' "the AppImage does not carry its own copy"
hasnot scripts/make_linux_test_build.sh 'MD5_V10=' "the launcher does not carry its own copy"
has scripts/rom-discovery.sh 'tail -c +513'           "a 512-byte copier header is tolerated"
has scripts/rom-discovery.sh '"$HERE"/\*.smc'         "any .smc beside the file is considered"
has scripts/rom-discovery.sh '"$HERE"/\*.sfc'         "any .sfc beside the file is considered"

echo "The on-screen pad is one tested surface"
# A view per button put input correctness in Android's hands (motion splitting) and
# could not be tested. The pointer logic must stay in :core and the pad must be one view.
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4TouchPad.kt 'class Ff4TouchTracker' \
    "the multi-touch state machine exists in :core"
[ -f core/src/test/kotlin/com/freeenterprise/ff4/Ff4TouchPadTest.kt ] && \
    ok "the state machine is unit tested" || bad "Ff4TouchPadTest.kt is missing"
has "$J/FF4PlayerActivity.kt" 'FF4TouchPadView('  "the pad is the single-surface view"
hasnot "$J/FF4PlayerActivity.kt" 'holdListener'   "no per-button touch listeners"
hasnot "$J/FF4PlayerActivity.kt" 'ffButton'        "no separate FF button view"
has "$J/FF4PlayerActivity.kt" 'setOnLongClickListener' "long-press PAD opens pad settings"
has "$J/EditorPrefs.kt" 'KEY_PAD_SIZE'             "pad size is remembered"
has "$J/EditorPrefs.kt" 'KEY_PAD_ALPHA'            "pad opacity is remembered"
has "$J/EditorPrefs.kt" 'KEY_PAD_HAPTIC'           "haptics are remembered"
has "$J/EditorPrefs.kt" 'KEY_PAD_FADE'              "fade-when-idle is remembered"
has "$J/EditorPrefs.kt" 'KEY_PAD_SWAP'              "left-handed layout is remembered"
has "$J/ff4ui/FF4TouchPadView.kt" 'idleFade'         "the pad dims while untouched"
has "$J/ff4ui/FF4TouchPadView.kt" 'swapped'          "the pad mirrors for left-handed play"
has "$J/FF4PlayerActivity.kt" 'systemWindowInsetBottom' "the pad lifts clear of the gesture edge"
has "$J/FF4PlayerActivity.kt" '"Fade when idle"'          "the fade is a setting, not a trap"
has "$J/FF4PlayerActivity.kt" '"Left-handed"'            "the swap is a setting"

echo "The playing screen does not fight itself"
# The bug that froze the picture: the loop only repaints, so the panel must be given
# a way to fetch the live game image. It defaulted to "no direct frame", so every
# repaint redrew a canvas nobody was filling - the screen sat still until a keypress.
has desktop/src/main/kotlin/com/freeenterprise/desktop/Main.kt 'gamePanel(canvas) {' \
    "the panel is wired to the live game picture"

# Three separate reasons the picture stuttered, crawled or ignored the pad.
D=desktop/src/main/kotlin/com/freeenterprise/desktop
has "$D/Main.kt"       'pad.menuOpen = true'      "the pad is wired while in the menus"
has "$D/Main.kt"       'pad.tick()'               "the pad is ticked, not only polled"
has "$D/Main.kt"       'directFrame'              "the game picture is blitted straight to the window"
has "$D/Main.kt"       'panel.repaint()'          "the loop repaints instead of recomposing"
has "$D/GameSession.kt" 'nativeClearAudio'        "audio is consumed, not accumulated"
has "$D/GameSession.kt" 'FAST_FORWARD_SPEED'      "fast-forward is paced above real time"
has "$D/GameSession.kt" 'if (fastForward) EmulatorBridge.nativeClearAudio()' \
    "fast-forward drops audio instead of being paced by it"

echo "Multiple engines (dev builds: gale + golbez)"
# Each engine must be a self-contained directory whose editor spec came from that
# engine's own compiler, and the app must never confuse which engine is in play.
E=app/src/main/assets/engine_golbez
[ -f "$E/manifest.json" ] && ok "the golbez engine is bundled with a manifest" || bad "engine_golbez missing or has no manifest.json"
[ -f "$E/assets/ui_spec.json" ] && ok "its flag editor spec is bundled" || bad "engine_golbez has no ui_spec.json"
[ -f "$E/assets/presets.json" ] && ok "its presets are bundled" || bad "engine_golbez has no presets.json"
[ -d "$E/golbez_reference" ] && ok "its engine data dir is bundled" || bad "engine_golbez is missing golbez_reference"
# The axtor -> actor table is FE's own character-assignment output. Overwriting it
# (attempted in 0.1.26-dev.golbez.10) decoupled it from the assignment and made EVERY
# party member fall back to vanilla actor data - worse than the duplicate bug it was
# meant to fix. It must never be written by the lock again.
hasnot "$E/FreeEnt/golbez_lock.py" 'AXTOR_TABLE' "the axtor table is left to the engine"
[ ! -d "$E/FreeEnt/server" ] && ok "the web server tree stays out of the APK" \
    || bad "engine_golbez bundles the web server tree (wasted APK size)"
if find "$E" -name "*.smc" -o -name "*.sfc" | grep -qv golbez_reference; then
    bad "a ROM is inside the golbez engine assets"
else
    ok "no ROMs in the golbez engine assets"
fi
has app/src/main/python/fe_bridge.py '_ENGINE_DIRS'  "the bridge tracks every engine dir for purging"
hasnot app/src/main/python/fe_bridge.py "'python_ext' in p" "the purge loop is engine-neutral"
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4Rows.kt 'CHOOSE_ENGINE' "the Engine row is a shared, pinned row"
has "$J/FF4GenerateActivity.kt" 'showEnginePicker'    "Generate offers the engine choice"
has "$J/FF4GenerateActivity.kt" 'engine = Engines.selected(this).id' "a generated seed records its engine"
has "$J/FF4FlagEditorActivity.kt" 'Engines.specJson'  "the editor loads the selected engine's spec"
has "$J/Presets.kt" 'Engines.presetsJson'             "presets come from the selected engine"
has "$J/RomLibrary.kt" 'engine = if (o.has("engine"))' "old seed metadata defaults to gale"
has "$J/FF4PlayActivity.kt" 'Engines.byId(m.engine).display' "sessions list the engine that made them"
has "$J/FF4PlayActivity.kt" 'setEngineOverride'      "regenerating honours the seed's engine"
has "$J/SeedEngine.kt" 'pointBridgeAt'                "the interpreter is pointed at the selected engine"
has "$J/SeedEngine.kt" 'reload_engine'                "switching engines drops cached modules"
# Full engine isolation, proven by reproducing the fork author's own canonical ROM
# byte-for-byte in the exact phone sequence (gale first, switch, generate):
# native environment, quickstart, and a compile cache per engine.
has app/src/main/python/fe_bridge.py "metaconfig.get('native_env')" \
    "the bridge can run an engine in its own deployment environment"
has "$J/FF4GenerateActivity.kt" 'native_env'              "golbez builds run the fork's own environment"
has "$J/SeedEngine.kt" 'f4c_cache_"'                      "compile caches are per engine"
has "$J/SeedEngine.kt" 'cacheDirFor'                      "the cache is chosen by engine"
has "$J/SeedEngine.kt" 'val stale = bundled.filter'    "every bundled engine has its own stamp check"
has "$J/SeedEngine.kt" 'context.assets.list(it.assetDir) != null' \
    "engines not bundled in this build are skipped, not forced"
# The bug that read as a hang: with everything already extracted the callback runs
# synchronously, and a placeholder set afterwards buried the real message ("Spec load
# failed") under "Starting engine..." forever.
has "$J/FF4FlagEditorActivity.kt" 'hintText.text = "Starting engine…"
        engine' "the placeholder is set before the extraction callback"
has desktop/src/main/kotlin/com/freeenterprise/desktop/Main.kt 'includeEngine = false' \
    "desktop omits the row until it has engines of its own"
hasnot desktop/src/main/kotlin/com/freeenterprise/desktop/Main.kt 'FE_SCRIPT' \
    "no leftover diagnostic pad hooks in the desktop build"
# The Golbez engine is the only one that redefines game graphics, and its own
# manifest is the definition of a correct ROM. The app checks it on-device, so a
# bad ROM can never hide behind "it worked on the build machine".
[ -f "$J/GolbezLock.kt" ] && ok "the on-device lock verifier exists" || bad "GolbezLock.kt is missing"
has "$J/GolbezLock.kt" 'LOCKED_MANIFEST.json' "it reads the fork's own manifest"
has "$J/GolbezLock.kt" 'locked_vanilla'      "it checks the vanilla-locked regions too"
has "$J/GolbezLock.kt" '0x0AB307'            "it checks the palette selector byte"
has "$J/FF4GenerateActivity.kt" 'GolbezLock.verify' "every golbez seed is verified on generation"
has "$J/FF4GenerateActivity.kt" 'Golbez lock: verified' "a pass is shown to the player"
has "$J/FF4GenerateActivity.kt" 'Golbez lock FAILED'  "a failure is shown, in pink"
# The solo-Golbez warning was removed once the fork fixed duplicates and palettes
# (5bdf951): every Golbez slot now uses the same sheet and palette, so there is no
# configuration left to warn about.
# A menu is rebuilt on every toggle/expand, which empties the ScrollView and leaves
# every row unmeasured. Scrolling then targets 0 - the cursor jumps to the top of a
# long list. The fix: capture the cursor's screen line first, restore after layout.
has "$J/ff4ui/FF4Menu.kt" 'val anchor = cursorScreenOffset()' \
    "a rebuilt menu remembers the cursor's screen line"
has "$J/ff4ui/FF4Menu.kt" 'restoreScroll(anchor)' \
    "and puts it back after the rebuild"
has "$J/ff4ui/FF4Menu.kt" 'addOnLayoutChangeListener' \
    "scrolling waits for the rebuilt rows to be measured"
has "$J/ff4ui/FF4Menu.kt" 'if (row.height <= 0 || scroll.height <= 0) return' \
    "and never scrolls against an unmeasured row"
hasnot "$J/ff4ui/FF4Menu.kt" 'row.top - (parent.height - row.height) / 2' \
    "the stale pre-layout scroll target is gone"
# Two UI structure rules the user asked for, both easy to regress.
# 1. Generate must never let a late engine answer rebuild a menu the player has opened -
#    that is what reset the list under them - and it must never gate the screen on that
#    answer, which deadlocked a build and (worse) could hold up generation.
has "$J/FF4GenerateActivity.kt" 'if (menuLayer.isNotEmpty() && menuLayer != "main") return' \
    "late flag answers never rebuild a sub-layer, but the first draw still happens"
hasnot "$J/FF4GenerateActivity.kt" 'if (menuLayer != "main") return' \
    "the guard cannot block the initial empty layer again"
# The engine handoff MUST be applied before the first validation, or a Golbez flag string is
# read by Gale and reported as "invalid flags: Conly:golbez".
has "$J/FF4GenerateActivity.kt" 'override fun onResume' \
    "Generate keeps its onResume"
has "$J/FF4GenerateActivity.kt" 'private fun applyEngineHandoff' \
    "the seed's engine handoff lives in one place"
python3 - <<'PY' || bad "the handoff is applied in onCreate as well as onResume"
import sys
src = open("app/src/main/java/com/freeenterprise/app/FF4GenerateActivity.kt").read()
create = src[src.index("override fun onCreate"): src.index("override fun onResume")]
sys.exit(0 if "applyEngineHandoff()" in create else 1)
PY
ok "the handoff is applied in onCreate as well as onResume"
has "$J/FF4GenerateActivity.kt" 'private var loading' \
    "Generate has a loading state (note, no cursor)"
has "$J/FF4GenerateActivity.kt" 'showLoadingNote' "with a note in place of the menu"
has "$J/FF4GenerateActivity.kt" 'endLoadingIfReady' \
    "the note ends when the engine and the first answer are in"
# Loading waits for the first flag check, so the check MUST be requested regardless of the
# loading state - gating it behind loading deadlocked a build. Verified by removing it.
python3 - <<'PY' || bad "the flag check runs regardless of the loading state (no deadlock)"
import sys
src = open("app/src/main/java/com/freeenterprise/app/FF4GenerateActivity.kt").read()
body = src[src.index("private fun refresh() {"):]
body = body[: body.index("\n    }")]
sys.exit(0 if "checkFlags()" in body and "if (loading) showLoadingNote() else showMenu()" in body else 1)
PY
ok "the flag check runs regardless of the loading state (no deadlock)"
has "$J/FF4GenerateActivity.kt" 'Engine did not answer' \
    "a stuck engine times out instead of loading forever"
# The main menu's root-layer test must tolerate a recreated activity (menuLayer is ""), or the
# first Back press only redraws the menu - one press wasted.
has "$J/FF4MainActivity.kt" 'menuLayer.isNotEmpty() && menuLayer != "main"' \
    "Back from a recreated main menu returns instead of redrawing"
# Tracker: objectives from the seed's own ROM and RAM; the spoiler is only used where it is
# genuinely needed (key-item locations, and the checks page).
has "$J/FF4PlayerActivity.kt" 'Ff4Objectives.fromRom' \
    "objectives come from the seed's own ROM"
has "$J/FF4PlayerActivity.kt" 'withProgress' "objective progress comes from WRAM"
has "$J/FF4PlayerActivity.kt" 'PAGE_OBJECTIVES' "the tracker has an objectives page"
has "$J/FF4PlayerActivity.kt" 'checkForFinish' "a finished run is detected"
has "$J/FF4PlayerActivity.kt" 'cutsceneId in 0..2' \
    "the ending cutscene is the finish signal, not a guess about the battle"
has "$J/FF4PlayerActivity.kt" 'lastGoodIgt' \
    "the finish uses the reading from before the ending wipes RAM"
has "$J/FF4PlayerActivity.kt" 'recordFinish(finalIgt)' \
    "and records that, not the cutscene clock"
has "$J/FF4PlayerActivity.kt" 'ramWipedByEnding' \
    "the RAM wipe the ending performs is an ending signal in itself"
has "$J/FF4PlayerActivity.kt" 'ENDING_CUTSCENE_LENGTHS' \
    "identified by its length, because the id alone cannot tell them apart (0 is also idle)"
has "$J/FF4PlayerActivity.kt" '0x13E0, 0x0A80, 0x0A20' \
    "with the three lengths taken from cutscene.asm"
has "$J/FF4PlayerActivity.kt" 'REGION_WRAM, 0x0000, 0x100' \
    "read from \$7E0064, where the ending stores its cutscene id"
has "$J/FF4PlayerActivity.kt" 'partyAlive' \
    "a win is told from a wipe by the party's HP"
has "$J/FF4PlayerActivity.kt" '0xF400, 0x100' \
    "the battle-active flag is read alongside the clock"
has "$J/FF4PlayerActivity.kt" 'RECORD_FINISH' \
    "a missed finish can be recorded by hand"
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4IgtSanity.kt 'igtSeconds in 1..MAX_SECONDS' \
    "the record rule does not bound IGT by real time"
hasnot core/src/main/kotlin/com/freeenterprise/ff4/Ff4IgtSanity.kt 'val ceiling' \
    "no real-time ceiling can reject an honest finish"
has "$J/FF4PlayerActivity.kt" 'igtLooksReal' \
    "a finish needs a real clock, not the bytes boot left behind"
has "$J/FF4PlayerActivity.kt" 'Ff4IgtSanity.plausible' \
    "and the time must fit the session"
has "$J/FF4PlayActivity.kt" 'MAX_SECONDS' \
    "an impossible stored finish is not displayed"
has "$J/FF4PlayerActivity.kt" 'previous <= igt' \
    "and only a faster IGT replaces the stored one"
has "$J/RomLibrary.kt" 'igt_seconds' "the finish time lives in the seed metadata"
# The clocks were written to the metadata but never read back, so the library showed nothing
# while the values sat in the file. Every stored field needs both a put and an optLong/opt*.
python3 - <<'PY' || bad "each stored clock is read back as well as written"
import re, sys
src = open("app/src/main/java/com/freeenterprise/app/RomLibrary.kt").read()
missing = []
for key in ("igt_seconds", "rta_seconds", "fta_seconds"):
    writes = len(re.findall(rf'put\("{key}"', src))
    reads = len(re.findall(rf'o\.(?:optLong|has)\("{key}"', src))
    if writes < 1 or reads < 2:      # has() and optLong() both appear when read
        missing.append(key)
sys.exit(1 if missing else 0)
PY
ok "each stored clock is read back as well as written"
has "$J/FF4PlayActivity.kt" 'ENGINE_COL' "seed rows use fixed columns"
# "FTA 0:00:00" is 11 characters; a narrower column leaves padEnd nothing to add and the next
# label ends up against the value, which is exactly what was reported.
python3 - <<'PY' || bad "the time columns are wide enough for H:MM:SS"
import re, sys
src = open("app/src/main/java/com/freeenterprise/app/FF4PlayActivity.kt").read()
m = re.search(r'TIME_COL\s*=\s*(\d+)', src)
n = int(m.group(1)) if m else 0
sys.exit(0 if n >= 12 else 1)
PY
ok "the time columns are wide enough for H:MM:SS"
has "$J/FF4PlayActivity.kt" "append(rtaCol).append(' ')" \
    "and a space is written between the two times regardless"
hasnot "$J/FF4PlayActivity.kt" 'last played ' "and no longer trail a \"last played\" field"
has "$J/FF4PlayerActivity.kt" 'Ff4ObjectiveLayout.GOLBEZ_46' \
    "the 4.6 layout is used for Golbez seeds (its thresholds are at \$21F820)"
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4Objectives.kt 'GOLBEZ_46' \
    "both layouts exist in core"
has app/src/main/assets/objectives.json '"slug"' "the objective name table ships"

# 2. Returning from Generate or Play lands on the seed list, not halfway back down.
has "$J/FF4Nav.kt" 'object FF4Nav' "screens declare a return anchor"
has "$J/FF4PlayActivity.kt" 'FF4Nav.returnTo(FF4Nav.ANCHOR_SEED_LIST)' \
    "Generate and Play anchor to the seed list"
has "$J/FF4PlayActivity.kt" 'FF4Nav.consume()' \
    "and returning consumes it to show the list"

# The race clock: IGT from the ROM, RTA from monotonic time, and pausing must not buy
# free time. The overlay needs its own layer so clearing the pause/tracker overlay cannot
# remove it, and it must be small FF4 text in the top-left corner.
has "$J/FF4PlayerActivity.kt" 'private lateinit var clockLayer' \
    "the clock has a layer of its own"
has "$J/FF4PlayerActivity.kt" 'clockLayer.addView' \
    "and is attached there, not to the pause overlay"
has "$J/FF4PlayerActivity.kt" 'Gravity.TOP or android.view.Gravity.START' \
    "it sits in the top-left corner"
has "$J/FF4PlayerActivity.kt" 'FF4Theme.textSmallPx' \
    "in small FF4 text"
has "$J/FF4PlayerActivity.kt" '"IGT " + igt' "and shows IGT, one space after the label"
has "$J/FF4PlayerActivity.kt" '"FTA " + fta' "and FTA"
has "$J/FF4PlayerActivity.kt" '"RTA " + rta' "and RTA under them"
# The order is a user decision: IGT, then FTA, then RTA.
python3 - <<'PY' || bad "the clocks read IGT, FTA, RTA top to bottom"
import re, sys
src = open("app/src/main/java/com/freeenterprise/app/FF4PlayerActivity.kt").read()
m = re.search(r'return "IGT  " \+ igt \+.*?return', src, re.S)
order = re.findall(r'"(IGT|FTA|RTA) "', src[src.index('return "IGT "'): src.index('return "IGT "') + 400])
sys.exit(0 if order[:3] == ['IGT', 'FTA', 'RTA'] else 1)
PY
ok "the clocks read IGT, FTA, RTA top to bottom"
has "$J/FF4PlayerActivity.kt" 'raceClock.fastForwardMultiplier = 3' \
    "FTA uses the phone's real fast-forward rate"
has "$J/FF4PlayerActivity.kt" 'raceClock.setFastForward' \
    "and follows the fast-forward toggle"
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4RaceClock.kt 'fun fastElapsedMs' \
    "FTA is computed, not guessed"
has core/src/test/kotlin/com/freeenterprise/ff4/Ff4RaceClockTest.kt 'fastForwardAccruesFasterButLeavesRtaAlone' \
    "and a test pins RTA real / FTA multiplied"
has "$J/FF4PlayerActivity.kt" 'postDelayed(this, 1_000)' "updated once a second"
has "$J/FF4PlayerActivity.kt" 'REGION_WRAM, 0x1000, 0x900' \
    "IGT read from the ROM's own clock bytes (window also covers battle id and objectives)"
has "$J/FF4PlayerActivity.kt" 'igtFromClockBytes' \
    "decoded as the measured 24-bit second counter"
hasnot "$J/FF4PlayerActivity.kt" 'igtFromWram' \
    "not decoded as separate second/minute/hour fields"
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4RaceClock.kt 'igtIsLive' \
    "the ROM clock is shown only once it actually runs"
has core/src/test/kotlin/com/freeenterprise/ff4/Ff4RaceClockTest.kt 'decodesTheClockAsATotalSecondCounter' \
    "and a test pins the measured layout"
has "$J/FF4PlayerActivity.kt" 'raceClock.onHidden' \
    "the clock stops only when the app is left"
has "$J/FF4PlayerActivity.kt" 'Ff4Action.RESET_RACE_CLOCK ->' \
    "an explicit row starts a new attempt"
hasnot "$J/FF4PlayerActivity.kt" 'fun onHidden' "no hidden reset hook"
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4RaceClock.kt 'fun elapsedMs' \
    "the clock is a portable state machine"
has core/src/test/kotlin/com/freeenterprise/ff4/Ff4RaceClockTest.kt 'pausedTimeStillCounts' \
    "and a test pins that pausing does not stop it"
has core/src/main/kotlin/com/freeenterprise/ff4/Ff4Rows.kt 'Reset clock' \
    "the pause menu can start a new attempt"

# FlagSession is read by generation and by the next editor visit, and the engine
# round-trip that writes it is debounced and asynchronous: publishing only there made a
# just-enabled flag vanish if the player backed out within that window.
has "$J/FF4FlagEditorActivity.kt" 'publishRequestedFlags()' \
    "edits are published without waiting for the engine"
has "$J/FF4FlagEditorActivity.kt" 'FlagSession.setFlags(m.rebuildFlagList().joinToString' \
    "the published value is the model's own requested list"
has "$J/FF4FlagEditorActivity.kt" 'override fun onPause' \
    "leaving the editor republishes, so nothing pending is lost"
has "$J/FF4FlagEditorActivity.kt" 'if (isFinishing || isDestroyed)' \
    "a late engine answer cannot touch a finished screen"
has "$J/FF4FlagEditorActivity.kt" 'seen.add(c.flag)' \
    "category counts count distinct flags, not controls"

# An engine can accept a flag and silently drop it (4.6.0-Golbez's flagspec drops
# Cstart:not_* next to an inclusion), so the app compares what was asked for with what
# the built ROM says it contains and names the difference on both screens.
has app/src/main/python/fe_bridge.py "dropped = lost_flags(" \
    "the bridge diffs requested flags against the engine's result"
has app/src/main/python/fe_bridge.py 'requested_flags, FreeEnt.FlagSet(build_output.flags).get_list()' \
    "and takes the built ROM's own flag string as the authority"
has app/src/main/python/fe_bridge.py "'dropped_flags': dropped" "the difference is reported to the caller"
has app/src/main/python/fe_bridge.py "if dropped:" "and warns that the seed was built without them"
has "$J/FF4FlagEditorActivity.kt" 'this engine cannot apply' \
    "the editor names flags the engine cannot represent"
has "$J/FF4GenerateActivity.kt" 'engine ignored' \
    "the result screen names flags the seed does not contain"
has "$J/FF4FlagEditorActivity.kt" 'Loading flags' \
    "the editor says so instead of drawing empty flags while decoding"
has "$J/FF4FlagEditorActivity.kt" 'refreshCategoryCounts' \
    "category counts are kept current"

# Engine selection must never be inherited accidentally: a fresh seed starts on the
# default engine, the base menu puts it back, and generation refuses to fall back to
# Gale when the selected engine is unusable.
has "$J/Engines.kt" 'fun selectedOrNull'      "the engine lookup can refuse"
has "$J/Engines.kt" 'fun resetToDefault'      "there is one way back to the default"
# Golbez is bundled, deliberate, and introduced once.
has "$J/Engines.kt" 'val note:' "each engine explains itself in the picker"
has "$J/FF4GenerateActivity.kt" 'subtitle = engine.note' "the picker shows that note"
has "$J/FF4GenerateActivity.kt" 'golbezIntroSeen' "the fork is introduced the first time it is chosen"
has "$J/EditorPrefs.kt" 'golbez_intro_seen' "and remembered as introduced"
has "$J/FF4MainActivity.kt" 'Engines.resetToDefault(this)' \
    "the base menu resets the engine"
has "$J/FF4GenerateActivity.kt" 'Engines.resetToDefault(this)' \
    "a completed seed resets the engine"
has "$J/FF4GenerateActivity.kt" 'Engines.selectedOrNull(this)' \
    "generation validates the selected engine"
hasnot "$J/FF4GenerateActivity.kt" 'Engines.byId(EditorPrefs.engine(this)).id' \
    "generation never resolves the selection through byId's Gale fallback"
has "$J/EditorPrefs.kt" 'getString(KEY_ENGINE, Engines.gale.id)' \
    "the stored default is the Gale engine, referenced not spelled"
hasnot "$J/FF4GenerateActivity.kt" 'Outside the validated surface' \
    "no warning for Golbez pools any more"
# The fork's canonical build is quickstart ("Quickstart: yes" in its lock spec);
# the vanilla boot runs the pregame naming screen, which draws the starting
# character from a stale embedded sheet the lock does not cover.
has app/src/main/python/fe_bridge.py "metaconfig.get('quickstart')" \
    "the bridge accepts the quickstart build option"
# Quickstart skips the pregame screen, and the fork initialises its character
# expansion there; forcing it leaves the party on vanilla actor data (FuSoYa's
# battle sprite, wrong palettes, mini field sprite). The fork's tool does not pass it.
hasnot "$J/FF4GenerateActivity.kt" '"quickstart":true' "golbez builds do NOT skip the pregame screen"
has "$J/FF4GenerateActivity.kt" 'native_env'            "golbez builds still use the fork's own environment"

echo "Desktop handlers"
# A lateinit handler whose assignment was deleted by a bulk edit fails only when the
# row is pressed: "Choose Flags does not load", with no compile error. That is how
# generateActivate disappeared in d1c4cc6, so every handler is checked here.
M=desktop/src/main/kotlin/com/freeenterprise/desktop/Main.kt
for v in $(grep -oP 'lateinit var \K\w+' "$M"); do
    if grep -qE "^[[:space:]]*$v = " "$M"; then
        ok "$v is assigned"
    else
        bad "$v is declared but never assigned (pressing its row throws)"
    fi
done

echo "Versioning"
name=$(sed -n 's/.*versionName = .*"\([0-9][^"]*\)".*/\1/p' app/build.gradle.kts | head -1)
# versionCode is an expression with a numeric fallback, so grep for a leading digit
# returns nothing; take the last number on the line instead.
code=$(sed -n 's/.*versionCode = .*\([0-9][0-9]*\).*/\1/p' app/build.gradle.kts | tail -1)
printf '  info versionName %s (versionCode %s)\n' "$name" "$code"
if [ "${1:-}" != "" ]; then
  [ "$name" = "$1" ] && ok "matches tag $1" || bad "build.gradle.kts says $name, tag says $1"
fi

echo
[ "$fails" -eq 0 ] && { echo "all invariant checks passed"; exit 0; }
echo "$fails invariant check(s) FAILED"; exit 1
