# Free Enterprise — Android 0.1.27

The first release with an objective-aware tracker and recorded finish times. Everything below was
measured against real seeds and the bundled engines; the audits are in the repo (`GOLBEZ_STATUS.md`,
`TRACKER_OBJECTIVES.md`, `RACE_CLOCK_THEORY.md`).

## Trackers for alternative objectives

The in-game tracker now covers seeds that use **alternative objectives** instead of classic
key-item play, and it needs no spoiler file to do it:

- the objective list, thresholds and required count are read from the **seed's own ROM**
  (`$21F0FC`, `$21F0F9`, `$21F800`, `$21F840`);
- live progress comes from **WRAM `$7E1520`** — the same array the ROM's own tick routine
  compares, so a tick here cannot disagree with the game;
- counter objectives read as `3/5` ("Defeat 5 bosses"), with a required-count footer
  ("2 of 3 complete · 1 more required");
- gated objectives show as locked, external objectives as manual, because neither has a RAM
  signal that could be trusted.

Pages are seed-dependent: **Objectives** only when the seed has them, then **Key items**, then
**Checks** only when a spoiler is present. Key items no longer need a spoiler at all — the
engine's 17 items with their obtained state, from `$7E1500`.

Both engine layouts are supported. They are **not** the same, and that was a real bug: Gale 4.7
keeps objective thresholds at `$21F840` while the Golbez fork 4.6 keeps them at `$21F820`. Reading
one with the other's layout lists the objectives and never ticks them.

## Three clocks, and recorded times

Top-left of the play screen, in the game font:

```
IGT  0:12:34
FTA  0:58:16
RTA  0:41:02
```

- **IGT** is the ROM's own clock (`$16A4`–`$16A6`, a 24-bit count of seconds; `$16A3` is a frame
  counter, which is what the first build got wrong). It shows `-` until the clock actually runs.
- **RTA** is real time, and **pausing does not stop it** — pausing to think must not buy free time.
  Only leaving the app freezes it, and it resumes where it left off.
- **FTA** is RTA with fast-forward expanded to its real rate (3× on Android), which is the honest
  "how long would this have taken without fast-forward" figure.

Each seed's row in the library shows its **FTA** and its **best IGT finish**, and both survive
leaving and reopening the seed. A win writes the IGT — a Zeromus win, or for objective seeds
completing the required objectives — and **only a faster finish replaces it**, so finishing again
can never worsen a record. Session time is written on every exit, finished or not.

## Seed rows

One line per seed, using the whole row: the name in the row's own style, then smaller grey
metadata — seed code, verification glyphs, engine, FTA, IGT. Columns are padded to fixed widths,
which aligns exactly because the FF4 font is fixed-advance (every glyph 2,099 units, measured) and
each glyph slot is one advance. The old `·` separator was removed: it is not in the font at all.

## Menus

- **Back goes where the hierarchy says**, not one step back through history: Generate and Play both
  return to the seed list, so `seeds → actions → generate → play` no longer has to be unwound step
  by step.
- **A fresh seed always starts on Gale**; choosing Golbez is a deliberate act, the base menu resets
  the choice, and generation refuses to fall back to another engine.
- The Generate screen shows a **loading note with no cursor** while the engine and flags arrive —
  and the flag check is started regardless of that state, so it cannot deadlock itself.
- Late engine answers never rebuild a menu you have opened, which is what used to reset the list
  under you.
- A rebuilt menu keeps the cursor where it was instead of jumping to the top.
- **The flag editor reports what an engine cannot apply.** Some flags are accepted and silently
  dropped (`Cstart:not_*` on 4.6, for instance); that is now named on screen and on the result.

## Engines

- **4.7.0-Gale** — the upstream 4.7.0 release, in every build.
- **4.6.0-Golbez** — also bundled, but **never chosen for you**: it is a fork, offered as a row in
  the Generate screen and skipped entirely unless you open that row and pick it. One battle sprite
  and palette for every Golbez slot, Paladin Cecil on `pc0` with all map palettes vanilla, a custom
  level curve on Cecil's EXP thresholds, curated weapon and dark-armor access with a Darkness base
  kit, the Void and Abyss sets with tiered treasure loot, Venom and Warp in the starting magic, and
  the fork's name in the title and ending. New seeds always start on Gale again, and every seed
  records the engine that built it.

Two upstream bugs are patched in our bundle and reported upstream: the AES key length crash, and
the duplicate-Ribbon reward crash (`Kmoon`), which the fork has since adopted.

## Fixes worth naming

- An **"Invalid key size"** error that hit Gale was **app-side**: the bridge never restored Gale's
  report key after a Golbez run cleared it.
- A just-enabled flag could be lost before it was saved, because the session flags were only written
  after a debounced engine round-trip.
- The objective **name table** trimmed anything after an apostrophe (`Yang/`), because the engine
  writes those escapes.
- `ff4dump`'s state reading, the Rust-free engine bundle checks, and the invariant suite all grew
  tests for the above.

## Known limits

- The Android build is the published one; the desktop build shares `:core` and the menus but ships
  as a tarball/AppImage and has no clock overlay yet.
- Zeromus victory and objective completion are the two finish signals; a party wipe after the final
  battle has been seen would also record a time.
- Seeds generated before 0.1.27 have no FTA recorded, so their rows keep the RTA label rather than
  passing an unexpanded time off as FTA.

---

**Published** as a pre-release (public beta) on `main`, tag `v0.1.27`, versionCode 57.

- APK `freeenterprise-app-0.1.27.apk` — sha256 `5112435ec5b0d6893537e1e663a18c052dff789586ca1a46ad8855247ffcf4cc`
- Signed with the same key as 0.1.26 (cert SHA-256 `ffb5a6e0…`), so in-app updates from 0.1.26
  will install over it rather than refusing.
- Published as a pre-release on purpose: `releases/latest` still resolves to v0.1.26, so nobody on
  the stable channel is moved onto a beta. Testers install from the release page directly.

To promote it once the beta has found no new bugs: edit the release and clear "pre-release", which
moves `releases/latest` onto it and lets every 0.1.26 install find it through "Check for updates".
