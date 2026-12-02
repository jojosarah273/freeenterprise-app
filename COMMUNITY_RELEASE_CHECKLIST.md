# Community release checklist — 0.2 beta (Android)

Written for the first public release of the objective-aware tracker, and as the audit trail for it.
Tick items as they are done; anything unticked is a known gap, not an oversight.

## Audit run

| Check | Result |
| --- | --- |
| `scripts/check_invariants.sh` | **pass** — the behaviours this project has broken before |
| `scripts/selftest.sh` (invariants + `:core` + `:desktop`) | **pass** — 139 unit tests |
| `scripts/make_objective_table.py --check` | **pass** — 91 objectives, naming matches the engine |
| `scripts/update_readme.py --check` | **pass** — README's generated block is current |
| TODO/FIXME in our code | none (only in the vendored f4c/lark tree, which is upstream's) |
| Debug logging | one `Log.e` left, on the copy-to-library failure path — kept for bug reports |
| Engine labels | `4.7.0-Gale` and `4.6.0-Golbez`, consistent; verified in the dex |
| Golbez lock verification | 22/22 manifest regions, checked from the engine extracted out of the APK |
| Key-length fix present in bundle | verified in the shipped APK |
| Version | `0.2-beta` / versionCode `58` (dev builds override both) |
| No ROM in the app | verified — the user supplies their own FF2 (US) dump |
| Licences | MIT (code, icon, cursor), CC0 (font), Snes9x and SDL2 notices retained |

## Bug reports without telemetry

There is no telemetry, and app-private storage is invisible without Shizuku or root, so the app
writes a plain-text log where the player can find it:

```
FF4_FE/logs/freeenterprise.log        (rotates at 512 KB to freeenterprise.1.log)
```

It records the app build, device, storage mode, active engine and extracted build, each
generation (engine, seed, flags, and the engine's own error text), finishes (IGT/FTA/RTA, how it
was detected, resets), clock resets, and any ignored impossible clock with the numbers that made it
implausible. It records no game data, no personal data and no ROM contents. **Settings → Share
diagnostics log** hands the file to any share target through the existing FileProvider, so a
tester can attach it to a GitHub issue without a cable.

What to ask for in a report: the log, the seed, the engine, and what they expected to happen.

## Before publishing

1. `git checkout main && git merge --no-ff dev`
2. `./scripts/selftest.sh`
3. `./gradlew :app:assembleRelease` — signed with `~/keystores/freeenterprise-release.jks`
4. `aapt dump badging` the APK: `versionCode 58`, `versionName 0.2-beta`, **not** debuggable
5. Install over 0.1.26 on a device and confirm: an existing seed still plays, the library keeps its
   rows, and the tracker shows objectives for an objective seed
6. Tag `v0.2-beta`, publish the APK plus `RELEASE_NOTES_0.2-beta.md`
7. Confirm the in-app "Check for updates" finds it from any 0.1.x install

## Known gaps, stated plainly

- **Desktop** is not published at all — it stays on the dev branch. It shares `:core` and the
  menus, has no clock overlay yet, and no AppImage/tarball is built for this release.
- **5.0.0 alpha** seeds are not supported: the engine is a hosted service and its source is not
  published. The tracker is structured for a third layout when that changes (`Ff4ObjectiveLayout`).
- A party wipe after the final battle has been seen would also record a finish time.
- Seeds made before 0.1.27 show RTA where later ones show FTA, because the old value has no
  fast-forward expansion in it.

## The 5.0.0 ask

This release is public partly in the hope of a conversation about the 5.0.0 alpha. What we know,
for anyone who can answer:

- `alpha.ff4fe.com/make` runs **5.0.0-a.3**; `ff4fe.com/make` still runs 4.6.0
- the alpha serves a thin client and a 2 MB `uispec.js`, and generates server-side
  (`/generate`, `/api/generate` accept POST only)
- the official repository, `HungryTenor/FreeEnterprise4`, is 4.x only: one branch, no tags, no
  releases, last push January 2024
- 5.0's tracker layout is documented by a third-party tool (`Kyuuden/Companion`,
  `Games/FreeEnterprise/5.0.0/`), and the wiki lists the values we already read

We would like to support 5.0 seeds properly: generating them offline, and tracking their objectives
and victory indicator. Anything — a branch, a zip, a description of the intended public path — is
enough to start. This app is MIT, ships no game data, and would carry the same provenance notes it
carries for 4.7.0-Gale and the Golbez fork.

## What was published, and what was removed

`v0.2-beta` is the **official first release**. Every earlier GitHub release (v0.1.0 through
v0.1.27, plus the dev snapshot) and its tag was deleted, so the project presents one version to a
newcomer instead of a changelog they never saw. The git history is untouched — the old commits and
the audit trail in `GOLBEZ_STATUS.md`, `TRACKER_OBJECTIVES.md` and `RACE_CLOCK_THEORY.md` are all
still there.

Anyone still on a 0.1.x install is moved forward, not stranded: `0.2-beta` compares newer than
`0.1.27`, the signature is the same key, so "Check for updates" installs over it and keeps seeds,
saves, flagsets and settings.
