# Race clock — theory before implementation

Two numbers in the top corner, both true at the same moment:

* **IGT** — the ROM's own play clock. The number the game shows on its save screen.
* **RTA** — real elapsed time for this run, **including resets and reloads**, because in a race
  a reset you were forced into still happened.

`TIMERS_FEASIBILITY.md` established where the game clock lives and how completion is detected;
this covers the design of the two clocks, what they survive, and where the hard parts are.

## 1. The two clocks are not versions of each other

| | IGT | RTA |
| --- | --- | --- |
| Source | ROM: WRAM `$7E16A3`–`$7E16A6` | device monotonic clock |
| Counts | field, menus, battle (the game's own `IncGameTime`) | wall time, always |
| Fast-forward | unaffected (game ticks, not frames) | unaffected (real seconds) |
| Reset | goes **backwards** to the last save's value | keeps going |
| Reload a save state | jumps to whatever the state remembered | keeps going |
| App closed | frozen with the game | keeps going (see §4) |
| Meaning | how much game you have played | how long the run has taken |

So they must be shown side by side, not reconciled. When they disagree — after a reset, say —
that disagreement *is* the information.

## 2. Reading IGT

Measured earlier from the disassembly: `IncGameTime` (`btlgfx/btlgfx.asm:3666`) increments
`$16A3` seconds (0–59), `$16A4` minutes, `$16A5` hours, `$16A6` high byte, inlined into the
field (`field/field.asm:2271`), menu (`menu/menu.asm:370`) and battle (`btlgfx/btlgfx.asm:603`)
loops. Battle gating is `$7EF47E` and `$38D9`.

The app already has the transport: `session.readMemory(REGION_WRAM, 0x1600, 0x100)` — the same
call the tracker uses for `$7E1500`. A 1 Hz poll of that range costs four useful bytes and no
new plumbing. Decode is `h = w[5] + 256*w[6]`, `m = w[4]`, `s = w[3]`; binary, **not** BCD.

## 3. Reading RTA — which clock, and why

Three candidates, only one is defensible:

| Source | Verdict |
| --- | --- |
| Emulated frames ÷ 60 | **Rejected.** Fast-forward multiplies frames without advancing real time, so the race timer would shrink exactly when the player uses forward. |
| Wall clock (`System.currentTimeMillis`) | Needed for anything that spans an app being closed or a device reboot — but a user can move it, and it moves under DST/NTP. Usable only as a *bridge*, never as the primary. |
| **Monotonic** — Android `SystemClock.elapsedRealtime()`, desktop `System.nanoTime()` | **Primary.** Cannot be moved by the user, and on Android it counts deep sleep. |

Design: monotonic is the truth; wall time is only used to *span gaps the monotonic clock cannot
see* (app killed, or device rebooted — `elapsedRealtime` restarts at boot).

## 4. What the race record has to survive

A run is not a session. One run can contain many launches:

* back to the library and reopen the seed;
* app killed by the OS or by the user;
* emulator soft reset (back to the last save);
* savestate load;
* device reboot;
* the player simply walking away (does that count? — §7).

So the unit of timing is a **run**, identified by `(seed, runId)`, and it persists:

```
RaceRecord
  runId            UUID            a new run, not a new session
  seed             "GOLBEZ…"       ties the record to a SeedMeta
  startedWallMs    epoch ms        display and cross-boot math only
  monoBaseMs       Long            monotonic at last anchor
  monoBankedMs     Long            elapsed monotonic accumulated before that anchor
  bootId           String          detects "monotonic restarted"
  wallBankedMs     Long            elapsed wall accumulated before that anchor
  igtAtStartMs     Long            IGT when the run began (0 for a fresh save)
  resets           Int             how many times the player had to restart
  lastIgtMs        Long            most recent IGT seen, for the reset log
  ffFrames         Long            frames skipped by fast-forward (§8)
  finishedAtMs     Long?           RTA at the finish
  finishedIgtMs    Long?           IGT at the finish
```

`elapsed = monoBankedMs + (nowMono − monoBaseMs)` while the boot id matches.

**Cross-boot bridging.** If `bootId` differs, the monotonic delta is meaningless; the missing
interval is estimated from wall time and *flagged* (`bridgedGapMs`) rather than silently
accepted, because that is the one place a record could be inflated. If wall time has also moved
backwards, the gap is clamped to zero and the run is marked "unverifiable segment" instead of
being trusted.

**Write cadence.** In memory at 1 Hz; persisted every 5 s and on every lifecycle edge
(pause, explore, finish, reset). A process kill then costs at most ~5 s, which is small enough
to be fair and large enough not to hammer flash.

## 5. Resets are an event, not a restart

When the game is reset or a state is loaded:

* RTA **continues** — nothing about the record is cleared;
* the event is appended: `reset #n at RTA 01:12:33, IGT was 00:41:10`;
* IGT simply re-reads from the ROM and will jump backwards, which is expected and visible.

Only an explicit "start new run" clears the record. That distinction is the whole point: a
reset that resets the timer would reward resetting and make the number a lie.

Detecting a reset: the IGT going **backwards** is the cheapest reliable signal (a reset reloads
a save with an older clock). It cannot distinguish "reset" from "loaded an old state", so both
are logged as `restart` with a `reason` field when distinguishable.

## 6. The overlay

A separate 1 Hz-updated `TextView` layered over the game surface, not drawing inside it. Reason:
the emulator loop was deliberately changed to repaint only on input (flicker fix), so anything
drawn in that path would not tick; a View with its own invalidation is independent of that, and
costs nothing between updates.

Content, in the game font, top-right, two lines or one:

```
     1:23:45   IGT
     2:04:11   RTA
```

* formatting in `:core` so both platforms render identically (`H:MM:SS`, hours not capped at
  99; IGT shows the high byte);
* hidden when there is no run, hideable in Settings, never focusable, ignores touches;
* inset below the notch/cutout, respects immersive mode;
* desktop draws the same strings onto its Swing surface.

## 7. Fairness decisions (the ones that need agreeing)

1. **Backgrounded time.** A real race clock runs while you are away — you cannot pause a race by
   switching apps. But counting time while the phone is in a pocket on a commute is punitive.
   Options: count always (strict, matches a real race), count only while the emulator is
   running (generous, exploitable), or count always but record foreground/background segments so
   a disputed run can be read.
2. **Start signal.** Manual "start run" is honest and unambiguous; auto-start on first frame
   guesses. Manual is recommended, with the button on the seed screen and in the pause menu.
3. **Finish signal.** Battle id `$01B7` (Zeromus) plus victory, from `TIMERS_FEASIBILITY.md`,
   with a manual "finish now" fallback.
4. **Fast-forward** does not change IGT, and RTA is real seconds either way — so it is fair
   measured, but `ffFrames` is recorded so a race organiser can see it was used.

## 8. Architecture, and what is testable without a device

`:core` gets the whole state machine and formatting; platforms only supply a clock and storage:

```kotlin
interface RaceTime { fun monotonicMs(): Long; fun wallMs(): Long; fun bootId(): String }
class RaceClock(private val time: RaceTime, private val store: RaceStore) {
    fun start(seed: String, igtMs: Long)
    fun tick(igtMs: Long)                  // 1 Hz: refresh, detect backwards jumps
    fun restart(reason: String)            // game reset / state load
    fun finish(igtMs: Long)
    fun elapsed(): Long
    fun persist()                          // 5 s timer and lifecycle edges
}
```

Unit tests, all runnable on the JVM with a fake clock — no emulator, no device:

| Test | Expectation |
| --- | --- |
| 1 Hz ticks advance RTA by monotonic delta | exact |
| Fast-forward frames arrive at 4× | RTA unchanged by frame count |
| Reset (IGT backwards) | RTA keeps going, `resets` +1 |
| Savestate load with older IGT | same, reason recorded |
| Process death + 60 s | RTA jumps forward by the gap, never backwards |
| Device reboot (boot id changes) | gap bridged from wall time, flagged |
| Wall clock moved backwards | gap clamped to 0, segment flagged |
| New run started | record cleared, `runId` new |
| Finish | RTA and IGT frozen, second finish ignored |
| IGT > 999 h | high byte honoured, formatting does not wrap |

## 9. Failure modes, and the answer for each

| Failure | Handling |
| --- | --- |
| App killed mid-run | ≤ 5 s lost; record resumed from store |
| Device reboot mid-run | wall-clock bridge, flagged |
| User moves the system clock | only affects bridged segments; flagged, monotonic path untouched |
| Emulator reset loop (crash on load) | each restart logged; timer keeps honest |
| ROM clock never advances (bad dump) | IGT shows `—`, RTA still works |
| Two runs of the same seed | separate `runId`s, both kept |
| Overlay covers the pad | corner placement, size setting, hide toggle |

## 10. Reporting

Finish writes into `SeedMeta`: `rtaMs`, `igtMs`, `resets`, `ffFrames`, `bridgedGapMs`. The
library shows the time and a tick; the export line becomes
`seed - IGT 12:34:56 - RTA 14:02:11 - 3 resets`, with the full event log available for a race
organiser (append-only, hash-chained, no server, no cost).

## 11. What I would do first

1. `:core` `RaceClock` + formatting + the ten tests above (no UI).
2. Android overlay reading IGT at 1 Hz, started by an explicit button.
3. Reset detection and the event log.
4. Finish detection (`$01B7`) with the manual fallback.
5. `SeedMeta` fields, library display, export line.
6. Desktop: same strings, same `:core`, drawn on the Swing surface.

The first two are small and immediately useful; nothing after them changes their behaviour.
