# Race clock — theory before implementation

Two numbers in the top corner, both true at the same moment:

* **IGT** — the ROM's own play clock. The number the game shows on its save screen.
* **RTA** — how long this attempt has actually been *played*, with resets and reloads counted.

`TIMERS_FEASIBILITY.md` established where the game clock lives and how completion is detected;
this covers the two clocks, what they survive, and the parts that are easy to get wrong.

## 1. Decisions taken

| Question | Decision |
| --- | --- |
| When does RTA start | **Automatically, on the first emulated frame**, with an explicit "Reset clock" in the pause menu |
| Does RTA run while the app is closed or backgrounded | **No — only while the game is actually running** |
| How does a run end | **Auto-detected Zeromus win** (battle `$01B7` + victory) **with a manual fallback** |
| Overlay | **Two stacked lines**, IGT above RTA, top corner |

## 2. What that makes RTA

Not wall-clock time since you pressed start — **accumulated time the emulator was actually
running**. Concretely:

```
rta = Σ (monotonic delta) for every interval where the core is running
```

* fast-forward still counts real seconds (it is real time; only the frame count differs);
* a lagging device counts real seconds too;
* a reset restarts the core but not the accumulator — which is exactly the "time still counts"
  rule, with no special case;
* pausing, opening the tracker, or leaving the app adds nothing.

The nice consequence: the wall-clock bridge and boot-id handling a general timer would need are
**gone**. Monotonic time is the only source; wall time is used only to timestamp the event log.
The cost is one honest caveat, in §7.

## 3. IGT — already solved

Measured from the disassembly: `IncGameTime` (`btlgfx/btlgfx.asm:3666`) increments `$16A3`
seconds (0–59), `$16A4` minutes, `$16A5` hours, `$16A6` high byte, inlined into the field
(`field/field.asm:2271`), menu (`menu/menu.asm:370`) and battle (`btlgfx/btlgfx.asm:603`)
loops, gated in battle by `$7EF47E` / `$38D9`.

The transport already exists: `session.readMemory(REGION_WRAM, 0x1600, 0x100)` — the same call
the checks tracker uses for `$7E1500`. Decode `h = w[5] + 256*w[6]`, `m = w[4]`, `s = w[3]`;
binary, not BCD. Polled at 1 Hz.

IGT goes **backwards** on a reset because the game reloads the last save's clock. RTA does not.
Showing both is the point: their disagreement is the information.

## 4. The record

A run outlives a session — many launches, resets and state loads can belong to one attempt, so
the unit is `(seed, runId)`, not the emulator session:

```
RaceRecord
  runId          UUID          a new attempt; cleared only by "Reset clock"
  seed           "GOLBEZ…"     ties it to a SeedMeta
  startedWallMs  epoch ms      display / log timestamps only
  bankedMs       Long          accumulated running time before the current anchor
  anchorMonoMs   Long          monotonic at the last anchor
  lastIgtMs      Long          latest IGT seen
  igtAtStartMs   Long          IGT when the attempt began
  resets         Int           game resets and state loads
  pausedMs       Long          time in the app's own pause/tracker screens (§7)
  ffFrames       Long          frames skipped by fast-forward (§8)
  finishedAtMs   Long?         RTA at the finish
  finishedIgtMs  Long?         IGT at the finish
```

`elapsed = bankedMs + (running ? nowMono − anchorMonoMs : 0)`, re-anchored whenever the core
stops. Written every 5 s while running and on every lifecycle edge (pause, tracker, reset,
finish, exit), so a process kill costs at most ~5 s.

`pausedMs` is measured with the same monotonic clock but kept **out** of RTA, because the
decision was that only running time counts.

## 5. Resets are an event, not a restart

On a game reset or a state load:

* RTA continues untouched;
* the event is appended — `restart #3 at RTA 01:12:33, IGT was 00:41:10`;
* IGT is simply re-read, and will jump backwards. Nothing tries to reconcile them.

**"Reset clock"** in the pause menu is a different action entirely: new `runId`, both counters
cleared, previous record archived. Keeping "reset the game" and "reset the clock" visibly
separate is what stops the number from lying.

Detection of a game reset: IGT moving backwards is the cheap reliable signal. It cannot tell a
reset from loading an old state, so both are logged as `restart` with the best reason available.

## 6. Overlay and menu

Two stacked lines, game font, top corner, inset for cutouts, ignoring touches and focus:

```
      1:23:45  IGT
      2:04:11  RTA
```

A separate 1 Hz `TextView` over the surface, **not** drawn into the emulator image: the render
loop was deliberately changed to repaint only on input (the flicker fix), so anything painted
there would not tick. Formatting lives in `:core` so the desktop renders identically; hours are
not capped at 99, and IGT shows the high byte.

The pause menu gains two rows beside the existing ones (`Resume`, `Save State`, `Load State`,
`Fast-forward`, `Checks tracker`, `Reset Core`, `Exit to sessions`):

* `Clock            on/off` — show or hide the overlay;
* `Reset clock` — confirm, then a fresh attempt.

## 7. The one honest caveat

Because only running time counts, **the app's own pause screen and the checks tracker stop the
clock**. In a race that is exploitable: pausing to think costs nothing.

Mitigations, cheap and already in the record:

* `pausedMs` accumulates separately and is shown in the run summary;
* `pausedMs` beyond a threshold (say 30 s) marks the run **flagged** rather than invalid;
* the event log records each pause with its duration, so an organiser can judge it.

If that proves too lax later, a "strict mode" toggle can count paused time as running — the
state machine already distinguishes the states, so it is a one-line policy change, not a
redesign.

## 8. Finish, and what gets recorded

Auto: battle id `$01B7` (Zeromus) then victory freezes both clocks. Manual: a "Finish run" row
in the pause menu for anything the detector misses (a fork that renumbers the battle, or a run
abandoned deliberately). Second finish is ignored.

`SeedMeta` gains `rtaMs`, `igtMs`, `resets`, `pausedMs`, `ffFrames`. The library shows a tick and
the time; the export line becomes
`seed - IGT 12:34:56 - RTA 14:02:11 - 3 resets`, with the event log available for verification
(append-only, hash-chained, no server, no cost). Fast-forward does not distort either clock, but
`ffFrames` is recorded so its use is visible.

## 9. Architecture and tests

`:core` holds the state machine, formatting and policy; platforms supply a clock and storage:

```kotlin
interface RaceTime { fun monotonicMs(): Long; fun wallMs(): Long }
class RaceClock(private val time: RaceTime, private val store: RaceStore) {
    fun onFirstFrame(seed: String, igtMs: Long)   // auto start
    fun onRunning(deltaMono: Long, igtMs: Long)   // accumulate while the core runs
    fun onStopped()                               // re-anchor, no time added
    fun restart(reason: String)                   // reset / state load: RTA survives
    fun resetClock(igtMs: Long)                   // explicit new attempt
    fun finish(igtMs: Long)
    fun elapsed(): Long
    fun persist()
}
```

Device-free tests, all on the JVM with a fake clock:

| Test | Expectation |
| --- | --- |
| Running ticks advance RTA by monotonic delta | exact |
| Fast-forward at 4× | RTA unchanged by frame count |
| Pause / tracker open | RTA frozen, `pausedMs` grows |
| App closed 60 s | RTA **unchanged** (this policy, by construction) |
| Game reset (IGT backwards) | RTA keeps going, `resets` +1, event logged |
| State load with older IGT | same, reason recorded |
| "Reset clock" | new runId, both counters zero, previous record archived |
| Double finish | second ignored |
| IGT > 999 h | high byte honoured, no wrap |
| ROM clock never advances | IGT shows `—`, RTA still works |

## 10. Implementation order

1. `:core` `RaceClock` + formatting + the ten tests (no UI).
2. Android overlay, auto-start on first frame, 1 Hz IGT poll.
3. Pause-menu rows: `Clock` toggle, `Reset clock`.
4. Reset detection and the event log, with `pausedMs`.
5. Finish detection (`$01B7`) plus the manual fallback.
6. `SeedMeta` fields, library display, export line.
7. Desktop: same `:core`, same strings, drawn on the Swing surface.

Steps 1–3 are small and immediately useful, and nothing later changes their behaviour.

## 11. First test build — what shipped, and one policy change

Build `0.1.26-dev.clock.2` (versionCode 83) implements steps 1–3 of §10 with one deliberate
departure from §7: **the clock keeps running while the game is paused**. Pausing to think must
not buy free time, so the in-app pause menu and the checks tracker count. Only leaving the app
freezes it, and the banked total is persisted per ROM, so returning continues rather than
restarts.

Shipped:

* `Ff4RaceClock` in `:core` — pure state machine, `H:MM:SS` formatting, ROM-clock decoding,
  with eleven JVM tests including `pausedTimeStillCounts`;
* a two-line overlay, top-left, small FF4 text, updated once a second from
  `readMemory(REGION_WRAM, 0x1600, 0x100)` — IGT above, RTA below;
* the overlay lives on its own layer, because the pause and tracker screens clear theirs;
* auto-start on the first frame after the screen appears, and `Clock on/off` plus
  `Reset clock` rows in the pause menu (desktop omits both until it has an overlay).

Not yet: reset detection and the event log, finish detection (`$01B7`), `SeedMeta` fields and
the export line. Those are steps 4–7 and none of them change what this build does.

## 12. The IGT decode was wrong — measured, not reasoned

Reported as "the first clock is incorrect". It was, and the cause was a layout assumption I
never measured: I read `$16A3`–`$16A6` as separate second / minute / hour / hour-high fields
because `IncGameTime` increments them in a carry chain. They are not fields.

Measured by stepping frames from a real save and dumping WRAM:

| Frames | `$16A3` | `$16A4` | `$16A5` | `$16A6` |
| --- | --- | --- | --- | --- |
| +0 | 30 | 21 | 0 | 0 |
| +30 (0.5 s) | 0 | 22 | 0 | 0 |
| +2400 (40 s) | 30 | **61** | 0 | 0 |
| +14160 (236 s) | 30 | **0** | **1** | 0 |

So `$16A3` is a **frame counter** (ticks every frame, wraps at 60) and `$16A4`–`$16A6` is a
single **24-bit count of seconds**: it goes 59 → 60 → 61 without wrapping, and 255 → 256 by
carrying into `$16A5`.

That also explains `DrawTime`: it loads `$16A4`/`$16A5` as one 16-bit value and divides by 60
**twice** — hours and minutes only make sense if the input is total seconds.

The display now decodes `65536·$16A6 + 256·$16A5 + $16A4`, ignores the frame byte, and shows
`—` until the counter has actually advanced, because before the game starts those bytes hold
whatever the boot left behind. Two tests pin it: `decodesTheClockAsATotalSecondCounter` (frames
are never seconds; 61 does not wrap; 256 and 65536 carry) and
`igtStaysHiddenUntilTheClockActuallyRuns`.

## 13. FTA — a third clock, at the rate fast-forward actually runs

Requested as "the rta clock at the same multiplier whenever fast forward is on", shown under
RTA as FTA. RTA stays real time (a race is measured in seconds the player waited); FTA is game
time bought by fast-forward:

```
FTA = RTA + Σ (interval × (multiplier − 1)) over intervals where fast-forward was on
```

With fast-forward off they read the same, which makes the difference visible the moment it is
used. The multiplier is **not** assumed: the phone runs 3× (`EmulatorSession`: `extra = 2`, "3x
while held") and the desktop runs 4× (`FAST_FORWARD_SPEED = 4`), so the caller states it and the
clock does the arithmetic.

Two bugs were caught by the tests while writing it:

* toggling fast-forward re-anchored the clock without banking the interval under the old rate,
  which silently dropped that time from **both** clocks;
* `setFastForward` is also an interval boundary, so it has to bank real time and fast time
  before the rate changes.

`fastForwardAccruesFasterButLeavesRtaAlone` pins it: 10 s normal then 10 s at 3× gives RTA
0:00:20 and FTA 0:00:40, and `fastForwardTimeIsNotBankedWhileTheAppIsAway` pins that the away
gap still adds nothing.

## 14. Overlay order

Top to bottom the clocks read **IGT, FTA, RTA**, at the user's request: game time first, then the
fast-forward-adjusted total, then real time last — the number that decides a race sits nearest
the picture. An invariant parses the concatenation in `clockText` and fails if the order
changes; it was verified by reintroducing the old order and watching it fail, so it is not
decoration.
