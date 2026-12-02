# Golbez engine — what is established, what is disproven, what remains

Everything below is evidence from this machine, not theory. Each claim names how it
was measured, so it can be re-checked instead of re-argued.

## 1. The app runs your engine correctly (proven, repeatedly)

| claim | how measured | result |
|---|---|---|
| App bundle == your local tree | md5 of every `FreeEnt/` source file and all 19 `golbez_reference` blobs | identical (only the compile cache differs) |
| App ROM == your CLI ROM | `fe_bridge` vs `python -m FreeEnt … make`, same seed/flags/env | **byte-identical**: `6c723b5d` (CFGDUO), `4216e9bb` (CHECK2), `4e2970ee` (old engine CFGDUO) |
| Engine switch is isolated | gale generation → switch → golbez generation, one process | identical to a clean golbez build, once per-engine caches and native env were added |

So "the app produces different ROMs than your tool" is **disproven**.

## 2. The emulator is not the difference (proven by you)

You ran `golbez_exact_playable.sfc` (your canonical) in the app: both Golbez
instances rendered **correct battle sprites**. That is the same Snes9x core we ship,
so the renderer is exonerated.

## 3. The graphics data in our builds equals the canonical (measured)

Nine regions compared to `golbez_exact_playable.sfc` on two independent seeds —
battle sheet `0xD6800`, battle palette `0xE7EA0`, map sheet `0xDA700`, map palette
`0x68030`, portrait `0xEE740`, portrait palette `0x687A0`, standing block
`0x117840`, palette selector `0xAB307`, character records `0x79070`: **all "same"**.

Also: FuSoYa's sheet really is at `0xD6800` — the fork's Golbez art has 79.6%
silhouette overlap with it, the highest of all 24 character slots, so that address is
correct.

## 4. What has been tried and REVERTED (each made things worse)

| attempt | why it failed |
|---|---|
| Force `quickstart` (golbez.5–.9) | skips the pregame screen, and the fork initialises its character expansion there → every slot fell back to vanilla actor data |
| Write `0x13` into all 24 axtor-table entries (golbez.10) | the table is FE's own assignment output; overwriting it decoupled table from assignment → **every** party member broke |
| Copy Golbez's character record into all 24 slots (golbez.12) | would make Cecil, Rosa, Yang, Rydia all render as Golbez |
| Replace FE's `standing_characters.bin` FuSoYa block with Golbez tiles (golbez.14) | the canonical **working** ROM keeps that block vanilla, so the patch made us differ from the reference, and the field sprite got worse |

## 5. Where the remaining difference actually is

Two facts that matter together:

* your canonical ROM and our builds have identical sprite data and consistent tables;
* the canonical ROM **also** shows the "mini" sprite for an out-of-party Golbez.

That second one means the mini sprite is **not** an app bug at all: it reproduces in
the build you certify. It is a gap in the fork, and it is the only sprite problem that
survives every test.

FE writes only two binary patches (`generator.py`):

```
0x117000 : binary_patches/standing_characters.bin     <- standing / out-of-party graphics
0x10da00 : assets/encounters/formation_average_levels.bin
```

Battle sheets are not patched by FE at all — they come from the base ROM, which is why
patching `0xD6800` works for in-party battle sprites but cannot affect the standing /
out-of-party sprite.

The remaining task is therefore: **find which data the "mini" out-of-party sprite is
drawn from and make it Golbez's**, in the fork, not in the app.

## 6. Tools built for this investigation (kept)

* `desktop --dump-frame F` — the core's native 256×224 pixels, unscaled;
* `desktop --dump-every DIR` — one native frame every 60 frames;
* `desktop --script "frame:button,…"` — headless input, so a screen that needs a
  keypress can be reproduced without a window;
* `desktop --state FILE` — load raw or RetroArch (`#RZIP`/`RASTATE`) savestates;
* `fe_bridge` `FE_DUMP_SCRIPT=out.script` — the engine's full patch listing.

## 7. Method note

The sprite matcher used in this investigation has been wrong before (broken 4bpp
decoder, index-vs-rank mismatch, overlapping sample positions, sparse-tile filter).
It is only trusted now that it passes a two-way self-test: rendering Golbez's sheet
detects Golbez (109 hits, 0 FuSoYa) and rendering FuSoYa's sheet detects FuSoYa
(129, 0 Golbez). Any future claim about "no FuSoYa tiles" should require that test
first.

## 8. Audit of the shipped APK (0.1.26-dev.golbez.15, versionCode 69)

Tested the **artefact's own bundled engine**, extracted from the APK, not the repo copy.

* Engine code clean: no `AXTOR_TABLE`, no `CHAR_RECORD_ADDRESS`, no replicate helper,
  no standing-character replacement — all four reverted experiments are absent.
* Files match the fork tree: `standing_characters.bin`, `charitem_G.bin`,
  `battle_sheet_G.bin`, `battle_pal_G.bin`, `version.py`. The two that differ
  (`golbez_lock.py` by one blank line, `LOCKED_MANIFEST.json` by JSON indentation)
  are semantically identical — the manifests parse to equal dicts.
* Three configurations generated from the APK's engine (duo, solo, mixed):
  **9/9 graphics regions equal to the canonical ROM**, the fork's verifier **PASS** on
  all three, 24 distinct character records (mixed seeds unaffected), exactly one sheet
  carrying Golbez art (same as canonical).
* The canonical's own seed (GOLBEZ1) rebuilt with the APK engine: **7/7 sprite regions
  identical** and the **axtor table identical** to the canonical
  `[0,19,1,1,1,19,1,1,1,19,1,0,0,1,19,1,1,19,19,1,1,0,0,0]`.
* Runtime: title frames are pixel-identical between the canonical and our build; both
  reach the pregame screen (ours later, because the current flag vocabulary adds a line
  that shifts the pacing). No FuSoYa-sheet tiles appear in any captured native frame,
  measured with the matcher that passes its two-way self-test.

Verdict: worth testing. The ROMs are equivalent to the canonical build in every region
that determines character appearance.

## 9. Upstream fix 78e5323, bundled as 0.1.26-dev.golbez.16

The fork's commit `78e5323` ("Fix Golbez NPC field sprite and remove White magic menu
entry") addresses exactly the two issues that survived every earlier round. What it
changes, and what the app bundle now carries:

| patch | address | vanilla | now | purpose |
|---|---|---|---|---|
| `job_0d_spellset_white` | `0x09FE04` | `0A` | `FF` | clears job 0x0D's white spellset link |
| `job_0d_menu_white` | `0x0A7FC9` | `0A` | `FF` | removes White from job 0x0D's menu |
| `actor_family_golbez` | `0x108A64` | — | `0D FF` | actor 0x13's dynamic field sprite uses job 0x0D |

plus `FreeEnt/scripts/characters.f4c`: actor 0x13's playable job switched from
`#job.Golbez` to `#job.Fusoya`. The lock grew a `patches` list (small non-blob writes)
and the verifier checks them.

**Audit of the shipped APK** (engine extracted from the APK, not the repo):

* every key file matches fork `78e5323` — `golbez_lock.py`, `characters.f4c`,
  `LOCKED_MANIFEST.json`, `charitem_G.bin`, `battle_sheet_G.bin`,
  `standing_characters.bin`; manifests parse equal and declare all three patches;
* generating from the APK's own engine, in three configurations (duo, solo, mixed):
  **3/3 patches applied, the fork's verifier PASS, 7/7 sprite regions equal to the
  canonical ROM**;
* `versionCode` 70 > 69, so `SeedEngine.ensureExtracted` wipes and re-extracts the
  engine rather than keeping the stale one on the phone.

Note for the record: the White entry lives at `0x0A7FC9` (job command table) — not in
any of the candidate tables I had guessed at (`0x06FF4x`), which is why that change was
not shipped blind.

## 10. "Invalid key size" - the embedded-report key

Symptom: generation fails with `ValueError: Invalid key size` from pyaes.

Cause: `FE_EMBEDDED_REPORT_KEY` was read straight from the environment by
`FreeEnt/rescript.py` and passed to `pyaes.AESModeOfOperationCTR`, which only accepts
16, 24 or 32 byte keys. Any other value in the shell - a short string left over from a
test, for instance - aborts generation with a message that names neither the variable
nor the real problem. `generator.py` had the same read (it fell back to a default only
when the variable was *unset*, so a bad value still failed).

Fix: a single validated `report_key()` in `rescript.py`, used by both call sites there,
and the same length check in `generator.py`; an unusable value falls back to the
default. Reproduced before and after: with `FE_EMBEDDED_REPORT_KEY=shortkey` the build
failed, and now succeeds.

Verified: unset key, bad key and a valid 32-byte key all build a 2 MB ROM and pass the
fork's verifier; the key only changes the encrypted embedded report (241,709 bytes),
while every sprite region is identical across the three.

Audited in the shipped APK (.17): `generator.py`, `rescript.py`, `golbez_lock.py`,
`characters.f4c` and the manifest all match the fixed tree, and generating from the
APK's own engine with a deliberately invalid key builds, passes the verifier, applies
3/3 patches and matches the canonical in 7/7 sprite regions.

Workaround if an older build is in use: `unset FE_EMBEDDED_REPORT_KEY`.

## 11. Upstream 5bdf951 - one battle palette for every Golbez slot (bundled as .18)

The remaining battle-sprite problem was FE's **fashion** system: it gives each duplicate
slot a different palette code so duplicates can be told apart. Golbez must not vary.

The fix special-cases him in `character_rando.py`:

```python
FIXED_FASHION_CODES = { 'golbez' : 0 }
```

Code 0 selects the normal CHR bank and the normal job palette, which for job 0x0D is
exactly the locked sheet at `0x0D6800` and the locked palette at `0x0E7EA0`. The RNG draw
is still consumed for Golbez slots, so every other character's variants and the name
distinguishers are unchanged.

**Audited here, not taken on trust.** Same seed and flags, pre-fix vs post-fix engine,
fashion enabled:

```
pre-fix  fashion table: [0,10,0,9,3,12,5,6,2,5,9,0,0,8,4,6,7,11,8,2,3,...]
post-fix fashion table: [0, 0,0,9,3,12,5,6,0,0,0,0,0,8,4,0,0,11,0,2,0,...]
Golbez actor slots [1,2,8,9,10,15,16,18,20] -> codes [0,0,0,0,0,0,0,0,0]
other slots keep their variants: [9,3,12,5,6,8,4,11,2]
```

Only 8 bytes of the fashion table changed; the remaining 159,458 differing bytes are FE
re-flowing its compiled patch area (its own spec documents that any change to a script's
content re-baselines that area), not a randomisation change.

Three configurations generated from the bundle - duo, fashion-enabled (10 Golbez slots),
solo (18 slots): the fork's verifier **PASS**, 3/3 small patches applied, **every Golbez
fashion code zero**, 7/7 sprite regions equal to the canonical.

APK audit (.18, versionCode 72): `character_rando.py`, `golbez_lock.py` and the manifest
match fork `5bdf951`; the invalid-key fix is still present in `generator.py` and
`rescript.py` (it is not upstream yet); generating from the APK's own engine with fashion
enabled gives 8 Golbez slots all at code 0 and non-Golbez slots keeping their variants.

## 12. "Invalid key size" after switching engines - an app-only bug (fixed in .19)

Reported as affecting **Gale as well**, which made it an app bug rather than a fork one.

Reproduced in one process: a Golbez generation runs with `native_env`, which clears
`FE_EMBEDDED_REPORT_KEY` so the fork's own environment applies. `fe_bridge._ensure_env()`
then used `os.environ.setdefault(...)`, which never overwrites an existing value - so the
*next* Gale generation inherited the empty string, and pyaes reports that only as
"Invalid key size". Gale had no fallback of its own (`os.getenv(...).encode()`), so the
whole process stayed broken until restart. That is exactly why it looked
engine-specific: whichever engine ran second failed.

Fixes:

* `_ensure_env()` assigns instead of `setdefault`, so Gale's key and salts are restored on
  every entry; the Golbez path clears them again afterwards, in that order;
* both engines now validate the key length and fall back to the default - the Gale
  bundle (`generator.py`, `rescript.py`) as well as Golbez.

Verified: golbez → gale → golbez in one process all succeed, with the key restored to
`EMBEDDED_REPORT_KEY---------GALE` between runs; Golbez generation remains deterministic
for a given seed and still passes the fork's verifier with 3/3 patches, every Golbez
fashion code zero, and 7/7 sprite regions equal to the canonical.

## 13. The solo-Golbez warning is gone (5bdf951 made it obsolete)

`FF4GenerateActivity` used to warn when a Golbez pool was `only:golbez`, because that
configuration rendered the wrong battle sprite. With 5bdf951 every Golbez slot uses
fashion code 0, so there is nothing left to warn about; the guard and its dialog are
removed and the invariant now forbids the message from coming back.

## 14. Engine bundle updated to upstream c0898af (build .24, versionCode 78)

Two upstream commits since `5bdf951`:

* **b7db53e** — Golbez can equip the Strength Ring and Zeus Gauntlet (`items.csvdb`: job
  `0x0D` added to both shared equip rows; `charitem_G.bin` re-cut, new sha256).
* **c0898af** — Paladin Cecil repointed to a vanilla palette slot. This commit carries no
  engine code: it *asserts* two more regions in `LOCKED_MANIFEST.json` —
  `player_palette_pcecil` (`0x0AB303` = `04`) and `palette4_pcecil` (`0x068040`, the vanilla
  `pc3` colours) — so it is verification of a property rather than a new patch.

Synced `items.csvdb`, `charitem_G.bin` and `LOCKED_MANIFEST.json`, and re-checked by hand that
the invalid-key fix is still in our `generator.py` and `rescript.py` (upstream does not have
it, so a blind rsync would drop it).

`GolbezLock` had a gap: it verified `blobs` and `locked_vanilla` but not the `patches` group,
where both new assertions live. It now checks patches too, so on-device verification covers
all 23 regions instead of 3 of the 5 patches.

Verified end to end **with the engine extracted from the APK**: generation succeeds, 23/23
manifest regions match, `0x0AB303 = 04`, palette 4 = `000000001f3f5b26bd108f6d7b339412`, and
the strength-ring / Zeus-gauntlet rows list `golbez`. VersionCode 78 means `.engine_version`
no longer matches, so every install re-extracts the new engine.

## 15. Engine bundle updated to upstream aee28dc — the palette fix rides in the manifest

`aee28dc` ("Repoint Paladin Cecil to spare palette and restore Enterprise palette") changes
**only** `LOCKED_MANIFEST.json`, the spec and the verifier — no engine code. That is enough,
because `FreeEnt/golbez_lock.py` applies the manifest's `patches` group to the ROM during
generation (`patch_list()`), so the manifest *is* the fix.

What moved:

| Region | Before (c0898af) | Now (aee28dc) |
| --- | --- | --- |
| `player_palette_pcecil` `0x0AB303` | `04` | **`07`** |
| Paladin Cecil colours | `0x068040` | **`0x068070`** (vanilla `pc3`) |
| `0x068040` | pc3 colours | **Enterprise airship palette** |

Verified by generating from the **engine extracted out of the finished APK**: status ok, no
dropped flags, **24/24** manifest regions match, `0x0AB303 = 07`, palette 7 =
`000000001f3f5b26bd108f6d7b339412`, palette 4 = `00000000ff7f7f027f027901ff2f4a29`.

The earlier rounds' finding still holds: check by hand that the invalid-key fix survived, since
upstream does not carry it. It did (`generator.py` length check, `rescript.py` `report_key`),
as did the equipment rows from `b7db53e`.

VersionCode 79 so `.engine_version` mismatches and every install re-extracts.

## 16. Engine bundle updated to upstream 59d09a1 — the palette slot was reverted

Upstream walked the Paladin Cecil palette back again: `e27125b` reverted the slot-7
experiment as unsafe and `59d09a1` settled on **pc0**. Both commits touch only the manifest,
the spec and the verifier; the generator applies the manifest's `patches` group
(`golbez_lock.patch_list()`), so the manifest remains the whole change.

| Region | aee28dc | 59d09a1 |
| --- | --- | --- |
| `player_palette_pcecil` `0x0AB303` | `07` | **`00`** (pc0 — closest existing palette) |
| `palette7_pcecil` | pc3 colours | removed (palette 7 back to vanilla) |
| `palette4_enterprise` | Enterprise colours | removed (palette 4 back to vanilla) |
| Patches verified | 6 | 4 |

Verified as before, with the base ROM as the oracle for the palettes: status ok, no dropped
flags, **22/22** manifest regions match, `0x0AB303 = 00`, and palettes 0, 4 and 7 are byte-for-byte
identical to the base ROM — so Enterprise, Big Whale and the rest are untouched.

The only map-palette bytes that still differ from the base ROM are palette 3 at `0x068030` and
palette 14 at `0x0680E0` — the two locked `working_map_pal` blobs, i.e. Golbez's own field
palette. That is the lock working, not a leak.

Also confirmed in the shipped APK: engine `59d09a1`, 4 patches, `items.csvdb` still carries the
`b7db53e` equipment rows, and the invalid-key fix is still in `rescript.py`.

## 17. Engine bundle updated to upstream 4476c93 — custom Golbez level curve

Unlike the palette rounds, this one changes real data: `golbez_reference/levelptr_G.bin`
(pointer `0x7B524`, now `6F C3`) and `golbez_reference/levelup_G.bin` (256 bytes at `0x7C400`,
the custom table for the upper levels), both blobs that `golbez_lock.apply()` writes into every
generated ROM. The manifest's sha256s and the spec moved with them.

Previous bundles pointed Golbez at FuSoYa's level-50 table and left `0x7C400` as `FF` (unused).
Measured on this build:

| Check | Result |
| --- | --- |
| Manifest regions | **22/22** match |
| Level pointer `0x7B524` | `6F C3` (was `67 C2`) |
| `0x7C400` contents | populated; base ROM there is all `FF` |
| Custom rows drawn from vanilla records | **39 of 64** rows appear verbatim in the base ROM's level-data area |
| First twelve rows | consecutive vanilla rows at `0x7C0A1`, `0x7C0A5`, … (character index 11's table) |

So the table demonstrably reuses existing character records rather than invented numbers, which
is what the spec means by "Cecil's records for levels 30–49 and FuSoYa's for 50–69". Honest
limitation: the EXP column's byte layout was not decoded independently here — the row-layout
guesses (LE24/BE24/LE32) were all non-monotonic, so full validation of the EXP thresholds would
need the disassembly's table format. The bytes themselves are upstream's, verified by sha.

Verified with the engine extracted from the finished APK: generation succeeds, 22/22 regions,
`0x7B524 = 6FC3`.

## 18. Engine bundle updated to upstream 2f22726 — equipment sets, and a real code sync

Five upstream commits since 4476c93, and unlike the palette rounds these are mostly code:

* `bcfce96` shows 4.6.0-Golbez in the in-game title and ending (`version.py` gains
  `DISPLAY_VERSION_STR`, with `VERSION_STR` deliberately unchanged so seed/flag mappings stay
  compatible);
* `812991d` swaps Golbez's Meteo/Nuke levels and denies the White Robe;
* `d4a8cd0` curates his weapon and dark-armor access (`custom_weapons.csvdb`, `shops.csvdb`);
* `6ac6a94` gives him a modest Darkness base kit;
* `2f22726` adds the Void and Abyss equipment sets with tiered treasure loot
  (`items.csvdb`, `treasure.csvdb`).

Changed engine files synced: `core_rando.py`, `generator.py`, `golbez_rando.py`,
`scripts/characters.f4c`, `scripts/default.consts`, `scripts/japanese_drops.f4c`,
`version.py`, four `.csvdb` tables, `LOCKED_MANIFEST.json` and `charitem_G.bin`.

**The invalid-key fix needed re-applying again.** Upstream's `generator.py` now substitutes the
default key for an *empty* value (`os.getenv(...) or 'default_...'`), which is half of the fix;
a value of the wrong length still reaches pyaes and still fails as "Invalid key size". The
length check was re-applied, and `rescript.py`'s `report_key()` is untouched because upstream
never adopted it.

Verified: three generations from the bundle — canonical, treasure-randomised and a mixed pool —
all succeed with no dropped flags and no warnings; the canonical ROM matches **22/22** manifest
regions, level pointer `6FC3`, Cecil on pc0; `items.csvdb` carries 8 Void/Abyss rows and 6
Darkness rows. Then the same generation from the **engine extracted out of the APK**: ok,
22/22 regions.

## 19. "'NoneType' object has no attribute 'code'" — a dangling item name (fixed)

Reported after the 2f22726 update. Not caused by it: the fork has carried this since its first
commit (830edf6), and this build happened to place the reward that triggers it.

`core_rando.py` keys the moon-boss rewards by `ItemReward`, which compares by item, so the two
Ribbon slots need **distinct** names to stay distinct dictionary keys:

```python
ItemReward('#item.Ribbon_1') : RewardSlot.lunar_boss_4_item_1
ItemReward('#item.Ribbon_2') : RewardSlot.lunar_boss_4_item_2
```

Neither name has ever existed in `items.csvdb` — only `#item.Ribbon` does. `ItemReward.encode()`
called `find_one(...).code` on the result, so the moment one of those two rewards was placed the
build died with `'NoneType' object has no attribute 'code'`, naming neither the item nor the
reason. Reachable through `Kmoon` ("Mix with moon boss rewards"), and seed-dependent: eight
consecutive `Kmoon` seeds pass before one places them, which is why it looked intermittent.

Fixed in `rewards.py` with an alias table that resolves the two pseudo-consts to `#item.Ribbon`
(ROM code 124) while keeping the dictionary keys distinct, plus a named error for any future
dangling name:

```
RuntimeError: item database has no entry for '#item.NoSuchThing'
```

A scan of every `#namespace.name` reference against every `.csvdb` confirms these two were the
only dangling names in the whole engine.

Verified: `Ribbon_1`/`Ribbon_2` encode to `[124, 0]`; the two `ItemReward` objects remain
distinct dict keys; `Kmoon` seeds generate cleanly with Ribbon in both pillar slots; the canonical
build still matches 22/22 manifest regions. Checked again with the engine extracted from the
shipped APK.

Patch for upstream: `GOLBEZ_MOON_RIBBON_FIX.patch`.

## 20. Engine bundle updated to upstream 213b001 — and upstream took the Ribbon fix

Four commits: `c6e615f` puts the Darkness base kit into Golbez's initial-equipment table,
`d4dd34e` cleans repurposed gear out of every actor's initial equipment, `213b001` adds Warp to
his starting black magic, and `3344669` is **our Ribbon patch** (`GOLBEZ_MOON_RIBBON_FIX.patch`)
applied upstream almost verbatim — so `rewards.py` now arrives with the fix natively and our
local copy was replaced rather than re-patched.

Synced `golbez_rando.py`, `rewards.py`, `LOCKED_MANIFEST.json` and `charitem_G.bin`.
`generator.py` did not change this round, so the invalid-key length check is still in place
(verified in the shipped APK along with the Ribbon fix and `#Warp`).

Verified: canonical and `Kmoon` generations both clean with no dropped flags, and the canonical
ROM matches **22/22** manifest regions (level pointer `6FC3`, Cecil on pc0).

## 21. Engine bundle updated to upstream 429bff8 — Venom and Warp

One commit: `429bff8` adds **Venom** to Golbez's starting black magic alongside the Warp added in
`213b001`, and updates the spell table blob that the lock writes (`spells_G.bin`, `0x07C700`,
544 bytes).

Synced `golbez_rando.py`, `golbez_reference/spells_G.bin` and `LOCKED_MANIFEST.json`. No change
to `generator.py`, so the invalid-key length check survives, and `rewards.py` keeps upstream's
own Ribbon fix.

Verified: canonical generation clean with no dropped flags, **22/22** manifest regions, and the
`spells_G.bin` region in the built ROM hashes to the manifest's value — in the bundle and in the
engine extracted from the finished APK. Both `#Venom` and `#Warp` are in the kit.
