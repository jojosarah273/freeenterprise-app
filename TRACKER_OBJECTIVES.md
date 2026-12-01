# Tracker with alternative objectives — research and design

The in-game tracker currently lists key-item checks. Seeds can instead carry **alternative
objectives** ("Defeat Milon", "Complete the Tower of Zot", "Defeat 5 bosses"), and the tracker has
to show those, with a tick when each is met, without the player opening the FE website.

Everything below was measured against the bundled engine and real generated seeds. Nothing here is
inferred from a wiki.

## 1. What was audited, and what each source is good for

| Source | What it covers | Verdict |
| --- | --- | --- |
| **FE engine** — `FreeEnt/scripts/tracker.f4c`, `objectives.f4c`, `rewards.py`, `objective_data.py`, `compile_objective_spec.py` | the tracker RAM map **and** the whole objective system | authoritative; the ROM itself reads these |
| **MaikaTracker** (`sg4e/MaikaTracker`, the most-used community tracker, SNI-based) | key items, used items, reward-slot "checked" bits, key-item locations | validates our addresses exactly; **no objectives** |
| **enewey/ff4fe-tracker** (the FE author's own web tracker) | key items, rewards, locations | same scope; **no objectives** |
| FE's in-game tracker screen (in the ROM) | objectives **and** checks | reads the arrays below — the model to copy |

So objectives are only modelled inside FE itself. Third-party trackers are useful precisely
because they independently confirm the addresses we already use, and because their absence of
objective support tells us there is no competing convention to match.

MaikaTracker's constants, for the record:

```java
FOUND_ADDR = 0x7E1500      // key items found
USED_ADDR  = 0x7E1503      // key items consumed
CHECKED_ADDR = 0x7E1510    // reward-slot "checked" bits
FOUND_LOCATION_ADDR = 0x707080   // key item locations (SRAM)
```

## 2. The map (measured)

### Live state, WRAM

| Address | Meaning | Evidence |
| --- | --- | --- |
| `$7E1500` | key items **found**, bitfield (bit 0 = Package … bit 16 = Crystal) | `tracker.f4c`, MaikaTracker |
| `$7E1503` | key items **used** | `tracker.f4c`, MaikaTracker |
| `$7E1510` | **reward-slot checked** bits, ids `0x00`–`0x60` (13 bytes). `0x20` = first item slot, `0x5D` = "objective reward" | `tracker.f4c`, `rewards.py`, MaikaTracker |
| `$7E1520` | **objective progress**, one byte per objective *slot* `0..31` | `objectives.f4c` |

### Live state, SRAM

| Address | Meaning |
| --- | --- |
| `$7072E0` | objective **staging** (increments not yet applied to `$7E1520`) |
| `$707080` | key-item **locations**, 2 bytes per item — how FE's tracker knows where things are without a spoiler |

### Per-seed configuration, ROM (LoROM bus → file offset)

| Bus | File | Meaning |
| --- | --- | --- |
| `$21F0FC` | `0x10F0FC` | **objective count** (0 = no objectives) |
| `$21F0F9` | `0x10F0F9` | objectives **required** to win |
| `$21F800` | `0x10F800` | objective **codes**, one byte per slot, ≤ 32 slots |
| `$21F840` | `0x10F840` | per-slot **threshold** (how many ticks count as done) |
| `$21F860` | `0x10F860` | boss-slot map (for boss-collector objectives) |
| `$21FA00` | `0x10FA00` | hard-required count |
| `$21FA04` | `0x10FA04` | boss collector id |
| `$21FA0B` / `$21FA0C` | `0x10FA0B` / `0x10FA0C` | gated objective id / required count |

## 3. Measured behaviour, on real seeds

| Flags | ROM `count` | `required` | IDs | thresholds | Spoiler |
| --- | --- | --- | --- | --- | --- |
| `O1:boss_milon/O2:quest_zot/Oreq:2/Owin:game` | 2 | 2 | `0x27`, `0x4C` | 1, 1 | "1. Defeat Milon / 2. Complete the Tower of Zot" |
| `Omode:bosscollector5` | 1 | 1 | `0x6B` | **5** | "1. Defeat 5 bosses" |
| `Onone` | **0** | 0 | all `0x00` | — | no OBJECTIVES section |

Two facts worth stating plainly:

* `0x27` = `boss_milon`, `0x4C` = `quest_zot` in `objective_data.py`, so **codes are stable ids**
  and the name table is the engine's.
* a multi-tick objective is exactly `progress >= threshold`: boss-collector 5 carries threshold 5,
  which is what `Objectives__StageProgress` compares against.

`Objectives__StageProgress` (in `objectives.f4c`) searches `Objectives__IDs` for the code just
achieved, then bumps `Objectives__Staging[slot]` unless `progress + staging >= threshold`. A
separate `Objectives__ApplyStagedProgress` folds staging into `Objectives__Progress`. **Both the
in-game tracker and we read the same `$7E1520`**, so our ticks cannot disagree with the ROM's.

## 4. Which tracker to show — the discriminator

Read the seed's own ROM, not the spoiler and not the flags:

```
count = rom[0x10F0FC]
count > 0  -> objective mode: show objectives first
count == 0 -> classic mode: show key items (today's behaviour)
```

This is a property of the built seed, so it survives renamed seeds, imported saves and seeds made
by an older app version. The spoiler is used only as a *fallback* if a code is missing from our
name table.

## 5. Completion, including the awkward cases

```
done(i)  = progress[i] >= threshold[i]
complete = count of done(i) >= required
counter  = "3/5" when threshold > 1
```

* **Gated objectives** (`Ogated:*`): the ROM stores only one gated id and its required count. We
  show the gate as `locked` until enough other objectives are done, and never claim it is
  completable.
* **Hard-required objectives** (`Ohardreq:*` → `$21FA00`): more than `required` may be needed; the
  footer shows both numbers honestly ("2 of 3 · 1 more required").
* **External objectives** (`Omode:external`): the player satisfies them outside the game, so there
  is no RAM signal. Shown with no tick and the note "manual".
* **Staging lag**: if an increment is still in staging, `progress` lags by that much — exactly as
  the in-game tracker shows, which is the point.
* **Undo**: progress never decreases; nothing to handle.

## 6. Names for the codes

A generated table, not a hand-written one:

* `scripts/make_objective_table.py` reads `FreeEnt/objective_data.py` from the bundled engine and
  writes `app/src/main/assets/objectives.json` (`code → {slug, desc, reward}`);
* an invariant fails if the JSON does not match the engine's current table, so a new objective in a
  future engine cannot silently render as "unknown (0x6C)";
* `internal_` slugs are kept but not displayed.

## 7. Tracker pages afterwards

| Page | When | Contents |
| --- | --- | --- |
| Objectives | `count > 0` | one line per objective: tick, text, `3/5` when a counter; footer "N of M complete · K more required" |
| Key items | always | today's list, from `$7E1500` |
| Checks | always | reward slots from **`$7E1510` bits** rather than the spoiler, so it works for seeds whose spoiler we do not have |

Moving Checks onto `$7E1510` is a small win on its own: it removes the last dependency on the
spoiler for tracking, and matches what every community tracker reads.

## 8. Win condition — and the race clock

`Owin:game` (completing objectives wins) and `Owin:crystal` (completing them awards the Crystal)
mean a run can end **without** fighting Zeromus. The finish detector added for the race clock only
watched battle `$01B7`, so objective runs would never stop their clocks. Add, in the same place:

```
finished = (battle 0x01B7 victory)  OR  (objectiveCount > 0 AND doneCount >= required)
```

`Oreq:N` is readable from `$21F0F9`, so this needs nothing from the flags string.

## 9. Risks

| Risk | Handling |
| --- | --- |
| Engine renumbers or adds objectives | table generated from the engine + invariant; unknown codes printed as `0x6C` rather than hidden |
| Threshold 0 or count > 32 | clamped; slots past `count` ignored |
| Same objective twice in a seed | each slot listed separately, as the ROM does |
| Reading WRAM while the ROM tracker is open | read-only, no interference |
| `$7E1510` extent | 13 bytes for ids `0x00`–`0x60`; read exactly that range |

## 10. Tests

Pure `:core` functions, no emulator:

* `objectivesFromRom(bytes, count, required, ids, thresholds)` → model, with the two measured
  fixtures (Milon+Zot, boss-collector-5);
* tick/counter rendering: `0/5`, `5/5` → done; threshold 1 never shows a counter;
* aggregate: `2 of 3`, `3 of 3` complete, required > count clamped;
* gated objective shows locked until the gate opens;
* unknown code falls back to the spoiler text, then to `0x6C`;
* discriminator: count 0 → no objectives page (the `Onone` fixture).

## 11. Implementation order

1. `scripts/make_objective_table.py` + `objectives.json` + invariant.
2. `:core` objective model and formatting, with the fixtures above.
3. Android tracker: read `count`/`IDs`/`thresholds` from the seed ROM once at session start, read
   `$7E1520` with the existing 1 Hz WRAM poll, show the Objectives page when `count > 0`.
4. Move Checks onto `$7E1510`.
5. Finish detection for `Owin:*` via the objective aggregate.
6. Desktop parity (same `:core` model).

Steps 1–3 are the visible feature; 4–5 close the gaps this research exposed.

## 12. What shipped in `0.1.26-dev.track.1`

* `scripts/make_objective_table.py` generates `app/src/main/assets/objectives.json` from the
  engine's `objective_data.py` (91 objectives) and has a `--check` mode an invariant runs, so a
  future engine cannot render a new objective as "Objective 0x6C".
* `Ff4Objectives` in `:core`: ROM parsing (`$21F0FC`, `$21F0F9`, `$21F800`, `$21F840`,
  `$21FA00`), live progress from `$7E1520`, reward-slot bits from `$7E1510`, tick counters,
  the required-count footer, and the templated texts (`Defeat %d %t`, goldhunter's amount from
  the seed flags). Twelve JVM tests use the measured fixtures: Milon+Zot, boss-collector 5, a
  goldhunter seed, and the `Onone` seed that has no objectives at all.
* Tracker pages are now seed-dependent: **Objectives** appears only when the ROM says the seed
  has any, then **Key items**, then **Checks** only when a spoiler is present.
* Key items no longer need a spoiler: without one the page lists the engine's 17 items with their
  obtained state from `$7E1500`. Locations - the only genuinely spoiler-shaped data - are added
  when a spoiler exists.

## 13. The bug the first tracker build shipped: the two engines disagree

Reported as "objectives listed but completing one did not register". They listed because the
codes at `$21F800` are the same in both engines; they never ticked because **the thresholds are
not**:

| | Gale 4.7 | Golbez 4.6 |
| --- | --- | --- |
| `$21F800` | objective codes | objective codes |
| `$21F820` | hard-required ids | **thresholds** |
| `$21F840` | **thresholds** | boss-slot map |
| `$21F860` | boss-slot map | — |
| `$21FA00` | hard-required count | — |
| `$21FA06` | 24-bit gold-hunt goal | — |
| `$21FA0B`/`0C` | gated id / required | — |

Reading Gale's table on a 4.6 seed compares progress against the boss-slot map, so nothing ever
matches. `Ff4ObjectiveLayout` now holds both layouts and the tracker picks one from the engine
that built the seed (`SeedMeta.engine`).

Two related fixes came out of writing the test for it:

* a **zero threshold now means "no data"** rather than being coerced to 1. Coercing made a wrong
  layout report every objective as already complete - the opposite failure, and worse, because it
  would look like a win;
* the **gold-hunt goal is read from the ROM** (`$21FA06`, 24-bit little-endian: measured
  `D0 90 03` = 250,000 for `Omode:goldhunter250`) with the flags as a fallback, instead of only
  parsing `Omode:goldhunter*`.

## 14. What the numbers on the tracker pages mean

* **Objectives page** - one line per objective: `✓` done, `·` not done, `○` gated/locked. A
  counter objective shows `progress/threshold` (`2/5` for "Defeat 5 bosses"). The footer reads
  `N of M complete · K more required`, with `· H hard` when the seed has hard-required objectives.
* **Key items page** - the engine's 17 key items with `✓`/`·`; the footer `N of 17 key items` is
  how many are in hand or were obtained earlier (items that leave the bag, like the Rat Tail, stay
  ticked). Locations appear only when a spoiler is present.
* **Checks page** - present only when a spoiler exists; it lists reward-slot locations with their
  checked state, which is genuinely spoiler data.

## 15. Names, seed rows, and recording a finish

**Apostrophes.** The engine writes them escaped (`'Return the Pan to Yang\'s wife'`), and the
generator's `[^']*` match stopped at the backslash, so the tracker showed "Return the Pan to
Yang/". The pattern now accepts escaped characters and unescapes them; `objectives.json` carries
"Yang's wife" and "Dark Elf's spell" intact, and `--check` keeps it that way.

**Seed list rows are fixed columns now.** The game font is *fixed-advance* (every glyph 2,099
units, measured from `ff4.ttf`), so padded fields align exactly - but the rows were a flowing
sentence, so a longer engine name pushed everything after it to the right. Worse, the separator
was `·` (U+00B7), which **is not in the font at all** (glyph 0, a different width), so it shifted
its own line.

Each entry is now **one line** of fixed columns - seed code, verification icons, engine, IGT:

```
GOLB3  [icons]   4.6.0-Golbez IGT 1:23:45
ROSAY  [icons]   4.7.0.Gale   IGT -
```

* seed code padded to 11 advances, truncated if longer;
* four icon **slots** of three advances each (two for the icon, one separator), with blank slots
  drawn as spaces - so a seed with one check lines up with one that has four;
* engine padded to 13, IGT to 12.

The save-state field and the ROM size moved off the row: they were the two fields nobody was
comparing, and dropping them is what made a single line fit.

**"last played" is gone**, replaced by the seed's best finish time - which is what people actually
want to see in a library of races.

**Recording the finish.** `SeedMeta` gained `igtSeconds` (`igt_seconds` in the JSON). The player's
1 Hz read widened to `$7E1000`-`$7E18FF` so one read covers the clock, objective progress, reward
bits and the current battle id. A run counts as finished when:

* the final battle (`$01B7`) has been seen and the battle id returns to 0 - a Zeromus win; or
* an objective seed's required objectives are complete (`Owin:game` / `Owin:crystal` end a run
  without Zeromus).

The IGT at that moment is written to the seed **only if it is lower** than the stored time, so
finishing again can never worsen a record; a slower finish is reported ("best stays ...") and the
stored value is left alone.

## 16. When an IGT must not be recorded

A build recorded **1553:56:25** for a two-minute session. That is 5,594,185 seconds, which decodes
to the WRAM bytes `49 5C 55` — the ASCII `I`, `\`, `U`. The clock lives in ordinary WRAM, and
before the game initialises it those bytes hold whatever boot or a text buffer left there; the
finish detector read them and believed a run had ended.

`Ff4IgtSanity` now gates both the detection and the write:

```
plausible(igt, realSeconds, rate, clockIsRunning) =
       clockIsRunning                 // the clock has been seen to advance
   and igt > 0 and igt <= 100 h        // FF4 cannot show more, and no run lasts it
   and igt <= realSeconds * rate + 10 min
```

Game time advances at most `rate` seconds per real second, so anything beyond that is not a
clock. The ten-minute margin covers the gap between the game starting and the first 1 Hz poll.

Two consequences worth knowing:

* the sanity rule runs at detection **and** at the write, because the write is the one place a
  record can be created;
* a stored finish that fails the rule is **not displayed** either — the library shows `IGT -`
  for a seed that already carries a nonsense value from 0.1.26, rather than printing an
  impossible time. Any genuine finish will replace it, being lower.
