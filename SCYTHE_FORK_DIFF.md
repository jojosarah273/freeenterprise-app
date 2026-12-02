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
