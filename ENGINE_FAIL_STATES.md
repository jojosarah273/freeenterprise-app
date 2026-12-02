# Engine fail states, and how they are communicated

Written after reproducing a real failure: a seed built with **4.6.0-Golbez** that had
"possible starting characters" set, where the game did not honour them. Everything below
was measured against the bundled engine, not inferred.

## The failure this started from

`Crelaxed/Cstart:golbez/Cstart:not_cecil` — one inclusion and one exclusion:

```
status : ok
flags  : Onone Kmain Pnone Crelaxed/start:golbez Tvanilla ...
dropped: []            ← before the fix
starts : Starting character 1 ....... Golbez
```

The seed was built **without** `not_cecil`, with no error and no warning. The engine's own
`character_rando.apply()` never saw it: instrumenting the pipeline showed it receiving only
`Cstart:golbez`, while the same string parsed by hand into a fresh `FlagSet` kept both.

Why: the flag spec is a **pickle inside the engine** (`FreeEnt/flagspec.pickle`), and it is
the only authority on what the engine can represent. A string may parse, round-trip through
`to_string()` and even through the binary form while the generator's own flag object ends up
holding less than was asked for. Source-level support for a form (`Cstart:not_{ch}` exists in
`character_rando.py`) does not mean the spec models it.

**Silently ignored flags are the dangerous class**, and they are invisible from outside
except by comparing the request with the result.

## The fix: compare the request with the built ROM

`fe_bridge.generate()` now diffs the canonical requested names against the flag string the
**built ROM itself** reports (`build_output.flags`), and folds in anything the sanitiser
removed first. That list travels back as `dropped_flags`, plus a warning:

```
dropped: ['Cstart:not_cecil']
warning: This engine ignored 1 flag(s) it cannot represent: Cstart:not_cecil.
         The seed was built WITHOUT them.
```

Measured, after the fix:

| Flags | `dropped_flags` |
| --- | --- |
| `Crelaxed/Cstart:golbez` | `[]` — no false alarm |
| `Crelaxed/Cstart:cecil/Cstart:golbez` | `[]` — several possible starts survive |
| `Crelaxed/Cstart:golbez/Cstart:not_cecil` | `['Cstart:not_cecil']` |
| `Crelaxed/Conly:cecil,nosuchchar` | `[]` (see the caveat below) |

The editor runs the same comparison on every edit, so the problem is visible **before** a
seed is built; the generate screen repeats it on the result and turns the status pink.

## Every fail state found, and where it surfaces

| Fail state | Example | How it reaches the player |
| --- | --- | --- |
| Flag accepted but not representable | `Cstart:not_cecil` + inclusion | editor: "⚠ this engine cannot apply: …"; result: "⚠ engine ignored: …" (was: nothing) |
| Unknown *value* silently filtered | `Conly:cecil,nosuchchar` | **still silent** — the spec drops the value during `set()`, so the request and the result match. Noted, not fixed |
| Contradictory character flags | inclusions + exclusions (correct syntax) | engine raises "Cannot specify both inclusions and exclusions for starting character pool" |
| No possible starting character | every character excluded | "No character can be chosen as the starting character under these flags" |
| No possible assignment | impossible slot/pool constraints | "Unable to find a possible character assignment after max iterations" |
| Objective character missing | vanilla characters + objective needing one | "Objective required character is not present in vanilla character assignment" |
| Unparsable flag string | malformed token | "Invalid flags: X" / "Parse error around 'X'" |
| Wrong engine version | 4.7 string into 4.6 | "Version mismatch: flag string is v…" |
| Engine not extracted / bad key | missing dir, empty AES key | "The selected engine is not ready"; "Invalid key size" |
| Treasure table uninitialised | fork regression | result warning: "…every chest would be empty. Do not play this ROM" |
| Golbez sprite lock broken | bad patch | "Golbez lock: verified (N regions)" or the failing region in pink |

All engine `error` strings are shown verbatim, prefixed with "Generation failed: ", so a
player reporting a problem quotes something searchable.

## Two engine differences worth knowing

* **`Cstart:` does not exist in 4.7.0.Gale's parser** — `FlagSet('Crelaxed/Cstart:golbez')`
  raises "Invalid flags: Cstart:golbez". The editor only offers each engine's own spec, so
  this only bites when hand-editing a string or regenerating across engines; the dropped-flag
  and engine-mismatch messages now cover it.
* **The fork's spec is narrower than its source.** That is the root of the original report:
  the code supports exclusions, the spec does not model them next to an inclusion. Fixing it
  properly belongs upstream in the fork's flag spec; the app now cannot be fooled by it.

## Editor fixes made alongside

* The category list no longer draws before the engine has decoded the flag string — it used
  to show "0 on" for every category until a section was entered and exited, which is what
  made "New seed with these flags" look empty. It now says "Loading flags…", and a 12 s
  timer replaces a permanent blank screen with "✗ flags did not load — go back and reopen".
* The validity line carries a total: "Flags OK · N actuated".
* Category counts refresh when a toggle changes them, without rebuilding the list.

## The editor lost a just-enabled flag (fixed)

Reported as: enable "Include Golbez" alongside Cecil and Rosa, go back, and his row is off
again; the seed then has no Golbez. Reproduced as a **race in the app**, not the engine:

* `FlagSession` — what generation reads, and what the editor decodes when it reopens — was
  written **only** inside `updateStatus()`, which runs when the debounced (300 ms) and then
  asynchronous `flagsFromList` round-trip answers.
* Toggling a row and leaving the screen inside that window wrote nothing, so the session kept
  the previous flags. Generation used them (no Golbez), and reopening the editor decoded them
  (his row rendered off).

The engine was innocent throughout. Measured with the same flags:

| Flags | Result |
| --- | --- |
| `Crelaxed/Conly:cecil,rosa,golbez` | 18 slots: Cecil 5, Rosa 7, **Golbez 6** |
| `Crelaxed/Conly:golbez` | 18 slots: **Golbez 18** |

Fixes: the model publishes its requested list **synchronously** on every edit (the engine
still canonicalises later, and generation canonicalises again, so the requested form is
always valid), `onPause` republishes, pending syncs are cancelled on destroy, and a late
answer from a finished screen is ignored. Verified that the flat published form
(`Crelaxed Conly:cecil Conly:rosa Conly:golbez …`) both generates the right pool and decodes
back to all three `Conly:` flags.

Also fixed: the category count said "+2" for one toggle. Each "Include X" control exists
twice in the tree — once under the standard branch and once under the relaxed one — and the
count was counting *controls*. It now counts distinct flag names.

## "Weighted" characters and free slots

From the fork's `character_rando.py`:

* `EASY_SLOTS` = Yang's two joins, `FREE_SLOTS` = Tellah/Edward/Palom/Porom/Tellah,
  `HARD_SLOTS` = every other join (Baron, Zot, Dwarf Castle, Cave Eblan, Lunar Palace,
  Giant of Bab-il).
* `restricted_characters` defaults to **`golbez` and `edge`**, and restricting is opt-in.
* Under **`Cstandard`** those characters are steered away from easy/free slots and excluded
  from the starting pool.
* Under **`Crelaxed`** every one of those checks is behind
  `if not characters_relaxed`, so the weighting is **off** — a relaxed pool puts Golbez
  anywhere, free slots included. That is why the measured runs above show him appearing
  freely.

So: weighted characters are not available for free slots *only* with `Cstandard`; with
`Crelaxed` there is no weighting at all.
