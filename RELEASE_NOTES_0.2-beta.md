# Free Enterprise for Android — 0.2.1 beta

The randomizer, the game and a tracker, all on your phone — **offline**.

Free Enterprise is a Final Fantasy IV randomizer: the airship from the start, any quest in any
order, and the Pass opens the road to Zeromus whenever you're ready. This app puts the whole thing
in your pocket. You bring your own Final Fantasy II (US) ROM; nothing is downloaded, uploaded or
tracked.

**This is 0.2.1-beta**, the first release meant for everyone. If something misbehaves, the log
explains what it saw: **Settings → Share diagnostics log**.

*Fixed in this build:* a finished seed sometimes refused to record its time, because the app
judged it against how long you had actually been playing — and those two numbers drift apart when
you reset the clock, close the app, or come back to an old save. A finish is now recorded on the
game's own time alone. If it is ever missed again, the in-game menu has **Record finish**.

## Make a seed

Pick a flagset, choose a seed, generate. It runs on the device, in seconds, with no server and no
account. There are presets for a quick start, and a full flag editor if you want to dig.

Two randomizer versions are included:

- **4.7.0-Gale** — the standard Free Enterprise randomizer, and the default.
- **4.6.0-Golbez** — a fork that lets you *play as Golbez*, with his own weapons and armour. It's
  there if you go looking; plain seeds never use it.

## Play it

The game runs in the app with a bundled emulator — on-screen controls, or a controller if you have
one. Seeds, saves and save states all live in one place, and a save can be exported or imported.

## Follow your run

- **The tracker** shows your key items, which chests and quests you've already done, and — for
  seeds with objectives — each objective and how many are left. It reads the game's own memory, so
  it's always right, and it never spoils item locations unless you ask it to.
- **Three clocks** in the corner: **IGT** is the game's own play timer, **RTA** is real time (a
  pause doesn't stop it), and **FTA** is what your time would be without fast-forward. Each seed
  remembers how long you've spent and your best finish.

## Updates

**Check for updates** from the menu: the new version downloads and installs right there, and your
seeds and saves are kept.

## Thank you

Free Enterprise is the work of its own community — the randomizer, the wiki, the flags and the
racing. This app is a front end for it, shares no game data, and ships with no ROM.
