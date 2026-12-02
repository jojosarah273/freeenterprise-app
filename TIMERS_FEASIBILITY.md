# Play timers and finish times — options

Goal: show how long a run has taken, in **game time rather than wall-clock**, and record a
finish time when a seed is beaten. Everything below is grounded in the FF4 disassembly at
`~/DEV/FF4_ASMTOC/third_party/ff4`, not in assumption.

## What the game itself keeps (measured)

FF4 maintains its own play clock in direct page, advanced by `IncGameTime`
(`btlgfx/btlgfx.asm:3666`):

```asm
IncGameTime:
@f7cd:  inc     $16a3       ; seconds
        lda     $16a3
        cmp     #$3c        ; 60
        bcc     @f7e7
        stz     $16a3
        inc     $16a4       ; minutes
        bne     @f7e7
        inc     $16a5       ; hours
        bne     @f7e7
        inc     $16a6       ; high byte
```

| Address (bus) | Meaning |
| --- | --- |
| `$7E16A3` | seconds, 0–59 |
| `$7E16A4` | minutes, 0–59 |
| `$7E16A5` | hours, 0–99 |
| `$7E16A6` | hours, high byte (so beyond 999 h) |

The same increment is inlined in three places — `field/field.asm:2271`,
`menu/menu.asm:370`, and `btlgfx/btlgfx.asm:603` (the battle loop) — so the clock runs on
the field, in battle and in menus, which is what "game time" should mean. The battle copy
is gated on `$7EF47E` and `$38D9`, i.e. it stops while a battle menu is open.

The save screen renders it with `DrawTime` (`menu/menu.asm:2155`), which loads
`($16A4, $16A5)` into a 16-bit value and divides by 60 twice to get hours and minutes —
confirming the byte order above.

**Why this is the right source:** it is the number the player sees when they save, it is
unaffected by fast-forward (the app drops frames, not game ticks), and it survives pause
and frame-rate variation. Counting frames or wall-clock milliseconds would report a
4× smaller time under fast-forward — useless for comparing runs.

## What "finished" can mean (measured)

The final battle is battle **`$01B7`** (Zeromus). The disassembly tests it as a 16-bit
value at `$1800`/`$1801`:

```asm
@d849:  lda     $1800
        cmp     #$b7
        bne     @d855
        lda     $1801
        bne     @d862       ; branch if battle $01b7 (zeromus)
```

| Address | Meaning |
| --- | --- |
| `$7E1800` / `$7E1801` | current battle id, little-endian; Zeromus = `B7 01` |

So a finish is detectable without guessing: battle id becomes `B7 01`, and the party wins
it, after which the ending runs. FF4 has no "game cleared" flag of its own to read, so the
victory transition is what we watch.

## Options

### A. Game clock, live, in the pause menu — *recommended source*

Read `$7E16A3`–`$7E16A6` once a second through the same WRAM path the tracker already uses
(`nativeReadWram`), and show `H:MM:SS` on the pause overlay. Cheap: four bytes a second,
next to the key-item poll that already runs.

Pros: authoritative, cheap, immune to fast-forward, no emulator changes.
Cons: nothing yet — the reads and the plumbing both exist.

### B. Wall clock or frame count

Count emulated frames in the core loop and divide by 60.

Rejected as the primary metric: fast-forward multiplies frames without advancing game time,
so the reported time would be wrong exactly when players use the fast-forward button. It is
worth keeping only as a *debug* figure (the `--diag` report already prints fps).

### C. Reading the SRAM save instead

The save screen's own copy of the clock lives in SRAM.

Rejected: it only updates when the player saves, and it would tie reporting to save states
we do not control.

## Finish-time reporting

Detection (recommended):

1. poll the battle id once a second (it only changes at transitions, so this is cheap);
2. when it equals `B7 01`, remember that the final battle started;
3. when the battle id becomes `0` afterwards and the party is not wiped (the ending runs
   from the field, so `$7E1800` clears), freeze the clock reading taken in step 2–3 and
   store it.

Store it with the seed, not in a separate database: `SeedMeta` gains `finishedAt` (game
seconds) and `finishedOn` (local date). The sessions list can then show a check and the
time, and the spoiler/notes screen can show "Finished 12:34:56".

A **manual** "Report finish time" row stays as a fallback, for two cases: a win we fail to
detect (a fork that changes the final battle id), and players importing a seed finished
elsewhere. Manual reporting reads the same clock, so the two paths cannot disagree.

Export: a plain text line in the existing share/export path
(`seed - 12:34:56 - golbez engine`). No server, no accounts, no cost — consistent with the
sync decision already recorded.

## Risks and how they are handled

| Risk | Handling |
| --- | --- |
| Clock keeps running after the win while the ending plays | freeze the reading at victory, not at the ending's end |
| A fork renumbers the final battle | manual report; and check the fork's battle table before assuming `B7 01` |
| Battle/menu time counted twice | it is the game's own counter — nothing for us to dedupe |
| Clock wraps at 1000 hours | `$16A6` exists for that; format `H:MM:SS` and ignore the wrap beyond 999 h |
| Reading WRAM every frame | poll at 1 Hz; the tracker's existing poll already reads WRAM |
| `ff4dump` cannot read RetroArch state containers | noted gap: its `--dump-wram` returned `0x55` fill for two RetroArch states. Needed to verify a savestate's clock offline; fix before relying on it |

## Validation plan

1. Unit tests in `:core` for decode and formatting: seconds wrap at 60, `0x00:00:00`,
   `999:59:59`, and that the four bytes are not mistaken for BCD (they are binary).
2. An invariant that the pause overlay reads the clock through the tracker's WRAM helper
   rather than a second, private path.
3. On-device: compare the overlay against the game's own save screen after a known interval
   — they must agree to the minute. This is the two-way check the sprite matcher needed.
4. Finish detection: run a state immediately before the final battle, win it, and confirm
   exactly one finish is recorded.

## Suggested order

1. Pause-overlay clock (small, and immediately useful).
2. `SeedMeta` fields + sessions-list display.
3. Finish detection for `B7 01`, with the manual row alongside it.
4. Export line in the existing share path.
5. `ff4dump`: read RetroArch states, so steps 3–4 can be verified headlessly.
