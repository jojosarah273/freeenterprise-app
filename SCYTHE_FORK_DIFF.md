# ScytheMarshall's fork vs our 4.7.0-Gale bundle

Everything I could measure, so the question "is there anything new in his branch" has a concrete
answer rather than an impression. Sources: `ScytheMarshall/FreeEnterprise4All` (17 branches) and
the `scythe-changes` branch at 2025-05-25; ours is the engine shipped in the app.

## Headline

* His branch is **not a superset**. It is a parallel fork built on a **4.6-era base**: 1,281 flag
  tokens against our 1,822. It **lacks 619 flags we ship** (no `-doorsrando`, no
  `Orandom2/3`, no `Oreq`, no `Tplayable`, and so on).
* It has **78 flags we do not**, in 6 real families (the rest are internal slugs and variants of
  things we already have).
* Gale's `galeswift-470` integration branch, which merges his work with Gale, has **0 flags we
  lack** - our bundle is exactly that surface plus Gale's own later work.
* **`zsickday` does not exist anywhere**: not in any of the 17 branches' `flagspec.txt`, not in a
  full checkout of `scythe-changes`, and zero hits in GitHub code search. If it exists, it has not
  been pushed.

## The Zeromus work is already inside the engine we ship

His branch adds `-z:` flags and four scripts behind them. Our bundle **already contains those
scripts** - `zeromus_chaosscript.f4c`, `zeromus_mimicscript.f4c`, `zeromus_replacescript.f4c`,
`zeromus_trigger_reassign.f4c`, plus `zeromus_changestats`, `zeromus_etscript`, `zeromus_jscript`
that his branch does not have. What our 4.7.0 spec lacks is only the **flag definitions** that
expose them. So the machinery for randomized Zeromus phases and scripts is sitting in the app,
inert.

### Flags only in `scythe-changes`

78 flags, in 14 families:

| Family | Count | Flags |
| --- | --- | --- |
| `Bremove` | 2 | Bremove:kaipo_slot, Bremove:kqe_slot |
| `Cj` | 2 | Cj:abilities, Cj:spells |
| `Omode` | 1 | Omode:dkmatter |
| `agility` | 15 | -agility:750formula, -agility:anchor27, -agility:anchor28, -agility:anchor41, -agility:anchor42, -agility:anchor7, -agility:average, -agility:fastest, -agility:flat, -agility:median, -agility:monster, -agility:scale1, -agility:scale10, -agility:slowest, -agility:vanilla |
| `exp` | 30 | -exp:crystalbonus, -exp:geometric0, -exp:geometric10, -exp:geometric20, -exp:geometric30, -exp:geometric40, -exp:geometric50, -exp:geometric60, -exp:geometric70, -exp:geometric80, -exp:geometric90, -exp:kicheckbonus10, -exp:kicheckbonus2, -exp:kicheckbonus5, -exp:kicheckbonus_num, -exp:maxlevelbonus, -exp:miabbonus100, -exp:miabbonus50, -exp:moonbonus100, -exp:moonbonus200, -exp:noboost, -exp:nokeybonus, -exp:objectivebonus10, -exp:objectivebonus25, -exp:objectivebonus5, -exp:objectivebonus_num, -exp:split, -exp:zonkbonus10, -exp:zonkbonus2, -exp:zonkbonus5 |
| `fusoya` | 11 | -fusoya:location, -fusoya:maybe, -fusoya:nerfed, -fusoya:omnimage, -fusoya:randomhp, -fusoya:sequential_p, -fusoya:sequential_r, -fusoya:slowstart, -fusoya:uncapped, -fusoya:unlearn, -fusoya:vanilla |
| `no_kq_eblan_slot` | 1 | no_kq_eblan_slot |
| `objective_mode_dkmatter` | 1 | objective_mode_dkmatter |
| `vanilla` | 2 | -vanilla:growup, -vanilla:hobs |
| `z` | 9 | -z:chaos, -z:lavosshell, -z:mustnerf, -z:nonerfs, -z:phaseshift, -z:physical, -z:physmag, -z:vanillasprite, -z:whichbang |
| `z_chaos_script` | 1 | z_chaos_script |
| `z_physical_or_magical_script` | 1 | z_physical_or_magical_script |
| `z_physical_script` | 1 | z_physical_script |
| `z_random_scripts` | 1 | z_random_scripts |

### Flags only in ours (his branch is built on a 4.6-era base)

619 flags in 276 families. The largest:

| Family | Count | Examples |
| --- | --- | --- |
| `Omode` | 46 | Omode:bosscollector1, Omode:bosscollector10, Omode:bosscollector15, Omode:bosscollector2 … |
| `Orandom2` | 24 | Orandom2:1, Orandom2:2, Orandom2:3, Orandom2:4 … |
| `Orandom3` | 24 | Orandom3:1, Orandom3:2, Orandom3:3, Orandom3:4 … |
| `Oreq` | 21 | Oreq:11, Oreq:12, Oreq:13, Oreq:14 … |
| `Kstart` | 19 | Kstart:adamant, Kstart:baron, Kstart:crystal, Kstart:darkness … |
| `Ogated` | 18 | Ogated:1, Ogated:10, Ogated:11, Ogated:12 … |
| `Ohardreq` | 18 | Ohardreq:1, Ohardreq:10, Ohardreq:11, Ohardreq:12 … |
| `t8scramble` | 16 | -t8scramble:0, -t8scramble:1, -t8scramble:10, -t8scramble:11 … |
| `tweak` | 13 | -tweak:chocobosummon, -tweak:cidpeep, -tweak:edgedart, -tweak:edwardsing … |
| `Orandom` | 12 | Orandom:onlycecil, Orandom:onlycid, Orandom:onlyedge, Orandom:onlyedward … |
| `wacky` | 10 | -wacky:mirrormirror, -wacky:moneygains, -wacky:random2, -wacky:random3 … |
| `Salways` | 10 | Salways:apples, Salways:bacchus, Salways:coffin, Salways:cure3 … |
| `Sprice` | 10 | Sprice:120, Sprice:140, Sprice:160, Sprice:180 … |
| `Xgeometric` | 10 | Xgeometric:0, Xgeometric:10, Xgeometric:20, Xgeometric:30 … |
| `kit2` | 8 | -kit2:adamant, -kit2:cursed, -kit2:egg, -kit2:exit … |
| `kit3` | 8 | -kit3:adamant, -kit3:cursed, -kit3:egg, -kit3:exit … |
| `kit` | 8 | -kit:adamant, -kit:cursed, -kit:egg, -kit:exit … |
| `Etable` | 8 | Etable:chaos, Etable:relocated, Etable:relocatedish, Etable:shuffle7 … |
| `Sno` | 8 | Sno:bacchus, Sno:coffin, Sno:cure3, Sno:damage_items … |
| `Brestrict` | 7 | Brestrict:giant, Brestrict:hook, Brestrict:moon, Brestrict:package … |

## File-level difference (`FreeEnt` only)

| | Count |
| --- | --- |
| Files only in his branch | **2** (`dp_custom_weapon_103_description.bin`, `server/`) |
| Files only in ours | **208** |
| Files that differ | **145** |

The 208 are Gale's later work (doors/entrances, boss slot rankings, zot rando, `tweak_rando`,
`golbez_rando`, and many scripts). The 145 differing files are mostly the same code at different
ages: `boss_rando.py`, `character_rando.py`, `core_rando.py`, `fusoya_rando.py`, `generator.py`,
`keyitem_rando.py`, `kit_rando.py`, `objective_rando.py`, `encounter_rando.py`, `csvdb.py`,
`flagsetcore.py`, plus data tables.

## His recent commits, in his words

```
2025-05-25 Updating harm_spell and the home page
2025-05-17 Adding -tweak:harmspell
2025-05-17 Adding -smith:omni
2025-05-16 Adding -tweak:cidairship
2025-05-08 Updates to -tweak:kainmagic and -fusoya:omnimage
2025-05-04 Making Etoggle the default Encounters option
2025-04-27 Adding -fusoya:omnimage
2025-04-26 Fixing -z:phaseshift gen issue
2025-04-10 Adding more FuSoYa flags
2025-04-07 Making smith:alt obey Tplayable under Omni/etc.
2025-03-18 Fixing Kick/Dark Wave miss issues
2025-03-15 Fixing KeyError thrown in fusoya_rando
2025-03-08 Adding Splayable
2025-01-29 Softlock fix for -z:chaos wrt Black Hole
2025-01-15 Removing Disrupt from Zeromus Chaos options
2025-01-15 Actually fixing -exp:moonbonus
2025-01-14 Fixing a small bug in -fusoya:location
2025-01-14 Fixing an overflow bug with -exp:maxlevelbonus
2025-01-12 Adding -prng: flags (and updating main_info.md)
```

Several of those are bug fixes worth having regardless of flags: the `-z:chaos` Black Hole
softlock, the `-exp:maxlevelbonus` overflow, the `fusoya_rando` KeyError, and the Kick/Dark Wave
miss issue.

## What could actually be adopted

1. **Not his engine wholesale.** Dropping it in would lose 619 flags, including every door and
   entrance option and the whole objective syntax we now track.
2. **Port individual pieces onto 4.7.0.** The Zeromus flags are the best candidate: the scripts are
   already present, so it is a spec-and-plumbing job rather than a merge. The agility and XP
   families are self-contained modules too.
3. **Ask him to rebase onto Gale 4.7.** He maintains `galeswift-470` as the integration branch
   already; a rebase of `scythe-changes` onto it would make all 78 adoptable in one move - and
   would surface the `zsickday` work if it exists.

## Why his flags must not be added to our Gale engine

The first diff compared spellings, and that was too generous. Comparing by **internal slug** - the
name the engine code actually tests - shows most of his "new" flags are our flags under their old
names, because `scythe-changes` predates Gale's family renames.

| His flag | Ours | Slug |
| --- | --- | --- |
| `-agility:750formula` | `A750formula` | `formula_agility` |
| `-agility:vanilla` | `Avanilla` | `vanilla_agility` |
| `-exp:crystalbonus` | `Xcrystalbonus` | `experience_crystal_bonus` |
| `-exp:noboost` | `Xnoboost` | `experience_no_boost` |
| `-exp:split` | `Xsplit` | `experience_split` |
| `-fusoya:omnimage` | `Fomnimage` | `add_spells_fusoya` |
| `-fusoya:sequential_p` | `Fsequential:p` | `sequential_p_fusoya` |
| `-z:phaseshift` | `Zphaseshift` | `z_random_phases` |
| `-z:vanillasprite` | `Znocosplay` | `vanilla_z` |
| `-z:whichbang` | `Zwhichbang` | `z_random_bigbangs` |
| `Cj:abilities` | `Cabilities:j` | `japanese_abilities` |
| `Cj:spells` | `Cspells:j` | `japanese_spells` |
| `-vanilla:growup` | `-call:vanillagrowup` | `vanilla_dwarf_summons` |
| `Bremove:kaipo_slot` | `Bremove:officer_slot` | `no_officer_slot` |

Counting the rest the same way - `-exp:geometric0` is our `Xgeometric:0`, `-agility:anchor27` is our
`Aanchor:27`, and so on - **65 of his 72 differing flags already exist in our spec**. Adding them
would define the same slugs twice.

### The seven that are not duplicates

| Flag | State in our engine |
| --- | --- |
| `-z:chaos` | the `.f4c` script ships, but the Python that would select it does not: slug `z_chaos_script` appears nowhere in our bundle |
| `-z:lavosshell` | same, `z_random_scripts` absent |
| `-z:physical` | same, `z_physical_script` absent |
| `-z:physmag` | same, `z_physical_or_magical_script` absent |
| `Bremove:kqe_slot` | slug `no_kq_eblan_slot` not in our spec (we expose boss restriction differently) |
| `Omode:dkmatter` | a variant spelling of our `Omode:dkmatter5..45` |
| `-exp:objectivebonus:num` (and friends) | our `Xobjectivebonus:num` |

So the only capability genuinely absent is **selecting a randomized Zeromus script** - and even
there, the script bodies are already in our bundle and only the plumbing to choose them is missing.

### Why "just add them" would break Gale

1. **Duplicate slugs.** 65 definitions would collide with existing ones. The spec compiler is strict
   about collisions, and silently taking one of two definitions is worse than failing.
2. **The binary flag layout changes.** Flags are encoded into a bitfield whose assignments come from
   the compiled spec. Recompiling - which any flag change requires - reassigns bits, so every
   existing seed's `binary_flags` string stops describing the same thing. Seeds are reproduced from
   those strings; a stale one would generate a different ROM.
3. **Our engine is bundled, not versioned per seed.** A seed records the *engine id* (`gale`), not a
   version. Changing the bundled Gale spec therefore changes what "regenerate this seed" means for
   seeds already in someone's library - the exact thing the app promises to keep stable.
4. **The lock verification assumes reproducibility.** The Golbez lock compares built ROMs against a
   manifest of regions; anything that shifts the compiled patch layout has to be re-verified and the
   manifest regenerated.

So the port is not a port. If Zeromus script randomization is wanted, it is a **new engine version**:
add the four selectors and their plumbing, recompile the spec, bump the engine's version, regenerate
and re-verify the lock, and ship it as a separate engine that old seeds do not silently inherit.

## If it is ever built, what to call it

**Not 4.6.3 or 4.6.4.** Those are not Scythe's version - they are **existing Gale releases**. The
wiki says plainly: "Galeswift's fork is currently versioned as 4.6.4, and this page is mostly up to
date with 4.6.3", and the tracker tables list `4.6.3-gale` as a supported version. Scythe's branch
*being based on* 4.6.3-era code is probably why the numbers come up on Discord, but a merged engine
built on Gale's 4.7.0 flag surface wearing a 4.6.x label would be wrong twice over: it would
misreport its own base, and it would collide with real builds in every version comparison a tracker
or a seed makes.

### Recommendation

| | Value | Why |
| --- | --- | --- |
| Engine **id** | `scythe` | Stored in seed metadata and never renamed; short, stable, lowercase. |
| Engine **display** | `4.7.0-Scythe` | Mirrors `4.7.0-Gale`: same base version, different fork. 12 characters, inside the app's 13-character engine column and the engine's own 14-character version limit. |
| Manifest | base `4.7.0-Gale` + `scythe-changes@<commit>` | Provenance where it belongs, not in the name. |

`4.8.0-Scythe` would follow FE's own rule that a new flag family bumps MINOR, and it fits the column
too - but it invents a number above Gale's releases, which is theirs to spend. `4.7.0-Gale+Scythe`
overflows the 13-character column and the `+` reads like a build tag.

### The rule behind it

A version number belongs to whoever publishes the engine. Where a fork author publishes their own
version, we adopt it verbatim - that is why the Golbez engine is `4.6.0-Golbez`, his own numbering.
Where we do the merging ourselves, the honest label is `<base version>-<whose work>`. If Scythe ever
rebases `scythe-changes` onto `galeswift-470` and publishes it, we take whatever he calls it.
