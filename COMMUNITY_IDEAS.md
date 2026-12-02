# Where this app fits, and what to build next

Written after reading the FF4FE wiki (Useful Tools, Community Races, Racing Clubs, Forks, Streams,
Volunteering, Developer Integrations) and comparing it with what the app already does. Every claim
about the community below is from the wiki; every claim about us is from the code.

## What Free Enterprise and its community are

Free Enterprise is a Final Fantasy IV randomizer with a *weekly league around it*. The wiki is
the hub: a getting-started path for beginners, a flag glossary, game-mechanics pages, data tables
(items, equipment, bosses, encounters, treasure curves), a Changelog and an **Alpha Changelog**,
and a **Forks** page (the Golbez fork is listed there).

The playing side is organised:

- **Community races**: every Friday, 9pm ET, coordinated on Discord, run on **racetime.gg**,
  restreamed on the official Twitch channel;
- **Racing clubs**: regular times and flagsets between tournaments, each focused on one style of
  play;
- **Tournaments**, including RPGLimitBreak events, with VODs on the official YouTube channel;
- **Volunteer roles**: restreamers, commentators, and **trackers** — people whose job is to watch
  racers and record their progress so viewers can follow along.

The tooling side is a whole ecosystem: flag **drafting** (ff4fedraft.com), **mystery seeds** and
seed-rolling bots on Discord, spreadsheets and calculators (boss scaling, agility, encounter
manip), and a curated list of **"race-legal" auto-trackers** — Companion, Wrexsoul's, Durendx's,
Gilmok's, FESight, fftracker. Every one of them requires a **desktop emulator plus a connector**
(BizHawk, Snes9x-rr, QUsb2Snes/SNI).

## What we already do that nobody else does

| | The ecosystem | This app |
| --- | --- | --- |
| Generation | web service or Discord bot | **offline, on the phone** |
| Playing | your own emulator | **bundled Snes9x core** |
| Tracking | desktop emulator + SNI/BizHawk | **in-app, same process, no connector** |
| Timers | stopwatch in FESight, web tracker timers | **IGT from the ROM + FTA + RTA, persisted per seed** |
| Objectives | supported by the PC trackers | supported, read from the ROM, both engine layouts |
| Engines | one | **Gale + the Golbez fork, isolated, selectable per seed** |
| Records | none local | **best IGT per seed, FTA spent, resets** |

That is a genuinely new position: **the first race-legal-shaped tracker on a phone**, with no PC,
no connector, and no network.

## Ideas, in the order I would do them

### 1. Publish the tracker as race-legal, and prove it

The wiki curates that list, and being on it is how players find a tracker. Our tracker reads only
what the ROM's own tracker reads (`$7E1500`, `$7E1510`, `$7E1520`) and never looks at a spoiler
unless the player supplies one. A short **race-legality attestation** in the repo — what is read,
when, what is shown, what is deliberately *not* done (no spoilers by default, no automation, no
input) — plus a submission to the wiki/Discord is the single highest-value thing available.

### 2. Race mode, and a result card worth posting

Everything a race needs is already recorded: seed, flags, engine, resets, FTA, best IGT. Add a
**Race mode** that (a) locks the flags and engine for the seed, (b) disables fast-forward and the
"reset clock" action, (c) records resets with their IGT/FTA, and (d) emits a **result card** —
text, and ideally an image in the FF4 window style — with seed, engine, FTA, IGT, resets and a
hash of the event log. Paste it into racetime.gg or a race channel. Pair it with an
`racetime.gg` deep link so a seed's flags can be shared as a join-able race seed.

### 3. Live tracker output for the restreamers

The community *employs* people to manually track racers for the stream. The app can do that
mechanically: a small **local broadcast** (JSON over LAN, or a text file the phone shares) with
found key items, checks, objectives and the three clocks — exactly what an OBS overlay or a
restream tracker needs. Off by default, explicit opt-in, no cloud.

### 4. Mystery seeds, offline

The Discord bots roll mystery seeds; nothing does it on a phone. A **Mystery seed** mode would
generate a seed with its flags hidden behind a sealed card, revealed on first open — plus a
"generate four, keep one" deal. Same engine, same provenance, no server, and it works on a plane.

### 5. Flag drafting, offline

ff4fedraft.com is a web tool. An offline **card draft** (pick from dealt flag cards, with the
constraints the engine itself validates) would make the app useful *before* a seed exists, and
would pair naturally with mystery seeds: draft in a group, generate from the resulting set.

### 6. A third engine — but for reproduction, not features

I had this wrong in the first draft and checked it: **4.6.3-gale is not a separate feature set.**
It is an earlier release of Galeswift's fork, the community-recommended one that absorbed most
community flags. Their live site currently reports `4.7.0.Gale`, which is exactly what we bundle,
and the wiki page listing "4.6.3" is simply stale (it also says the fork is "currently 4.6.4").
One lineage, later version: 4.7.0 has everything 4.6.3 had and more — our spec carries 1,697 flag
controls against the 4.6.0 Golbez fork's 1,093.

So there is no *feature* reason to ship 4.6.3-gale. The real reason is **reproduction**: a seed or
spoiler rolled on 4.6.3-gale will not necessarily regenerate identically on 4.7.0, because the
fork changed defaults between releases (its own flag documentation records behaviour changing
"prior to v4.6.3.Gale" and "before v4.6.4.Gale"). For a racing community that keeps old seeds and
tournament logs, an engine *version* picker — one pack per version, each with provenance and lock
verification — is a genuinely useful archival feature. It is also cheap for us: an engine is a
directory, a manifest and a lock check.

### 7. Doors and entrances — shipped

Offered as its own **DOORS** section since 0.2.9 (`Ff4FlagEditor.DOORS_ENABLED = true`). It is the
smallest surface we had hidden: two selectors, five values each.

What is still open is *tracking*: the ecosystem has dedicated door trackers because shuffled
connections are hard to keep straight, and we have no page for "the door you are standing next to".
That is worth doing, and it is the last piece of doors support rather than the first.

### 8. MSU-1 audio packs

FE supports MSU-1, and Snes9x can play it. An optional, user-supplied MSU-1 directory per seed
(a setting, not a bundle) would be a big quality-of-life win for streamers, and costs almost
nothing when unused.

### 9. Spoiler handling worth the name

Right now the spoiler is used for key-item locations and checks. It deserves first-class
treatment: an in-app **spoiler viewer** with reveal-on-purpose sections, a **stream-safe mode**
that hides anything spoiler-shaped on screen while broadcasting, and import from the FE site or
the Discord's log file — plus export, so a season's seeds survive a phone change.

### 10. Onboarding for the wiki's own audience

The wiki has an "Info For Beginners" path. Our first run should mirror it: import your ROM →
pick a preset (with one-line explanations of what it changes) → generate → play, with a
**"What do these flags do?"** search over the engine's own descriptions, which we already render.
A glossary page drawn from the wiki's terms would finish it, offline.

### 11. Small things that punch above their weight

- **Flagset import by paste and by link**: players copy flag strings out of Discord all day.
- **Seed transfer**: export a generated ROM + metadata as one file, or a QR for the flags alone.
- **Library stats**: seeds played, hours by engine, best FTA per flagset — local only, no
  leaderboard, no upload.
- **Accessibility**: a colour-blind-safe palette for the FF4 blues, larger text, pad remapping,
  and screen-reader labels on the menus.
- **Diagnostics bundle**: one tap to export the app version, engine commit, build stamp and last
  generation's log — for bug reports, with no telemetry.

## What I would deliberately not do

- **No online leaderboards or accounts.** Moderation burden, and it would contradict the
  offline promise.
- **No automation of play.** Anything that reads future state or presses buttons for the player is
  not race-legal, and it would poison the tracker listing.
- **No ROM, no spoiler sharing by default.** Both are community norms for a reason.
- **No 5.0 support until there is a source or a licence to build against** — but keep the layout
  table ready, which `Ff4ObjectiveLayout` already is.

## If I had to pick three

1. **Race-legality attestation + wiki submission** — cheap, and it is how the community finds us.
2. **Race mode and the result card** — turns the clocks we already have into something players
   can post and compare.
3. **Live tracker broadcast** — the single feature the community already pays attention to
   manually, and nobody offers from a phone.

## Addendum: the exotic-fork flag audit

Asked whether any fork has flags we do not offer. I diffed the `flagspec.txt` of every public
fork in the network against our bundled 4.7.0-Gale spec, then grep-verified each candidate against
`assets/spec/ui_spec.json` (the tokeniser alone produces false positives: internal slug names, and
`-doorsrando` style flags whose `[category]` tails it strips).

**What we already have** (and the wiki does not always say so): `-doorsrando`, `-entrancesrando`,
`-exp:noboost`, `-exp:kicheckbonus`, `Tmintier`, `Kstart:*`, `Sno:*`, `Kmiab`, `Smixed`. Doors and
entrances ship in the spec and are offered with everything else.

**Genuinely absent**, verified by `grep` returning zero:

| Flags | Where they live | What they are |
| --- | --- | --- |
| `-exp:geometric`, `-exp:geometric0`…`90`, `-exp:boost50/100`, `-exp:objectivebonus*`, `-exp:miabbonus*`, `-exp:moonbonus*`, `-exp:zonkbonus*`, `-exp:crystalbonus`, `-exp:maxlevelbonus`, `-exp:split` | jayp12323's fork (the wiki's "beta site") and Galeswift's unreleased `main` | an experience-bonus system: XP awarded for key items, objectives, zonks, MIABs and progress |
| `Cj:spells`, `Cj:abilities` | jayp12323, Galeswift `main` — **and our own 4.6.0-Golbez bundle** | randomize job spells / job commands |
| `-fusoya:{location,maybe,nerfed,sequential_p,sequential_r,vanilla}` | Galeswift `main` | FuSoYa placement and power options |
| `Obosscollector:N`, `Ogoldhunter:N`, `Omode:{bosscollector,dkmatter,goldhunter}` | Galeswift `main` | a newer, structured objective syntax |
| `-vanilla:{agility,growup,hobs,z}` | jayp12323 and Galeswift `main` | vanilla locks for individual subsystems |
| `Klstmiab`, `Kstart:darkcrystal` | Galeswift `main` | key item in the last MIAB; start with the Dark Crystal |
| `-calmness` | jayp12323 | unattributed; needs reading before it is worth offering |

**The conclusion is more interesting than the list.** There is no truly alien fork: the extras
cluster into exactly two buckets — **Galeswift's own unreleased `main`** (the next Gale release,
ahead of the 4.7.0 snapshot we bundle) and **jayp12323's beta fork**, which shares much of the
same experience work. "4.6.3-gale" is not one of them; it is an older release of the lineage we
already ship.

And a flag is not a checkbox: each of these changes ROM patches, so offering one means shipping
*that engine*, not extending our menus. Which is precisely what the engine-pack idea in §6 is
for — a directory, a manifest, a lock check, and provenance in the UI.
