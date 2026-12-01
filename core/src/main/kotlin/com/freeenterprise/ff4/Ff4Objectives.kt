package com.freeenterprise.ff4

/**
 * Alternative objectives, read the way the ROM itself reads them.
 *
 * Each seed's objective list is baked into the ROM at build time and its progress lives in
 * WRAM, so the tracker needs no spoiler file for any of this. Measured against real seeds
 * (see `TRACKER_OBJECTIVES.md`):
 *
 *   ROM  $21F0FC  objective count          (0 = this seed has none: classic key-item run)
 *   ROM  $21F0F9  objectives required to win
 *   ROM  $21F800  objective codes, one byte per slot, at most 32 slots
 *   ROM  $21F840  per-slot threshold (a "defeat 5 bosses" objective carries 5)
 *   WRAM $7E1520  progress per slot, one byte each, compared against the threshold
 *
 * The ROM's own tick routine compares `progress >= threshold`, so a tracker reading these
 * two arrays cannot disagree with the in-game display.
 */
/** One row of the engine's objective table: a slug and a (sometimes templated) text. */
data class Ff4ObjectiveDef(val slug: String, val template: String)

data class Ff4Objective(
    val slot: Int,
    val code: Int,
    val text: String,
    val threshold: Int,
    val progress: Int,
    /** Gated behind other objectives; not completable until the gate opens. */
    val gated: Boolean = false,
    /** Satisfied outside the game (`Omode:external`); no RAM signal exists. */
    val external: Boolean = false,
) {
    val done: Boolean get() = threshold > 0 && progress >= threshold

    /** "3/5" for a counter objective, nothing for a simple one. */
    val counter: String? get() = if (threshold > 1) "$progress/$threshold" else null

    /** Leading mark for a tracker line. */
    val mark: String get() = if (done) "\u2713" else "\u00b7"
}

/** A seed's whole objective list plus the counts that decide when the run is won. */
data class Ff4ObjectiveSet(
    val objectives: List<Ff4Objective>,
    val required: Int,
    val hardRequired: Int = 0,
) {
    val doneCount: Int get() = objectives.count { it.done }
    val hasObjectives: Boolean get() = objectives.isNotEmpty()

    /** Completing the required number wins the seed under `Owin:game` / `Owin:crystal`. */
    val complete: Boolean
        get() = hasObjectives && doneCount >= required.coerceAtLeast(1)

    fun footer(): String {
        val need = required.coerceAtLeast(1)
        val more = (need - doneCount).coerceAtLeast(0)
        val tail = if (more > 0) "$more more required" else "requirement met"
        val hard = if (hardRequired > 0) " \u00b7 $hardRequired hard" else ""
        return "$doneCount of ${objectives.size} complete \u00b7 $tail$hard"
    }
}

object Ff4Objectives {

    const val MAX_SLOTS = 32L

    /** Where the progress bytes sit inside a WRAM bank-`$7E` buffer read from `$7E1000`. */
    const val PROGRESS_IN_BUFFER = 0x520

    /** Reward-slot "checked" bits, same buffer base: `$7E1510`. */
    const val CHECKED_IN_BUFFER = 0x510

    /** LoROM bus address to file offset, e.g. `$21F0FC` -> `0x10F0FC`. */
    fun romOffset(bus: Long): Int =
        (((bus shr 16) and 0x7F).toInt() * 0x8000) + ((bus and 0xFFFF).toInt() - 0x8000)

    const val BUS_COUNT = 0x21F0FCL
    const val BUS_REQUIRED = 0x21F0F9L
    const val BUS_IDS = 0x21F800L
    const val BUS_THRESHOLDS = 0x21F840L
    const val BUS_HARD_REQUIRED = 0x21FA00L
    const val BUS_GATED_ID = 0x21FA0BL
    const val BUS_GATED_REQUIRED = 0x21FA0CL

    /**
     * The seed's objective configuration, or null when it has none.
     *
     * [labels] maps an objective code to its description; an unknown code is shown by
     * number so a future engine's objective never silently disappears.
     */
    fun fromRom(
        rom: ByteArray,
        defs: Map<Int, Ff4ObjectiveDef> = emptyMap(),
        flags: String = "",
    ): Ff4ObjectiveSet? {
        if (rom.size < 0x110000) return null
        val count = rom[romOffset(BUS_COUNT)].toInt() and 0xFF
        if (count == 0) return null
        val slots = count.coerceAtMost(MAX_SLOTS.toInt())
        val required = rom[romOffset(BUS_REQUIRED)].toInt() and 0xFF
        val hard = rom[romOffset(BUS_HARD_REQUIRED)].toInt() and 0xFF
        val idsAt = romOffset(BUS_IDS)
        val thrAt = romOffset(BUS_THRESHOLDS)

        val list = ArrayList<Ff4Objective>(slots)
        for (slot in 0 until slots) {
            val code = rom[idsAt + slot].toInt() and 0xFF
            if (code == 0) continue
            val threshold = (rom[thrAt + slot].toInt() and 0xFF).coerceAtLeast(1)
            list.add(
                Ff4Objective(
                    slot = slot,
                    code = code,
                    text = textFor(code, threshold, defs, flags),
                    threshold = threshold,
                    progress = 0,
                    external = code == 0x05 && threshold == 0,
                )
            )
        }
        return if (list.isEmpty()) null else Ff4ObjectiveSet(list, required, hard)
    }

    /**
     * A code's text, with the two templated objectives filled in.
     *
     * `objective_rando.py` formats these when it writes the spoiler: the boss and key-item
     * counts come from the objective itself, while the gold amount comes from the seed's
     * flags (`Omode:goldhunter250` -> 250,000 GP). An unknown code is shown by number so a
     * future engine's objective never silently disappears.
     */
    fun textFor(
        code: Int,
        threshold: Int,
        defs: Map<Int, Ff4ObjectiveDef>,
        flags: String,
    ): String {
        val def = defs[code] ?: return "Objective 0x%02X".format(code)
        var text = def.template
        when (def.slug) {
            "internal_bosscollector" -> {
                text = text.replace("%d", threshold.toString())
                text = text.replace("%t", if (threshold > 1) "bosses" else "boss")
            }
            "internal_ki" -> {
                text = text.replace("%d", threshold.toString())
                text = text.replace("%t", if (threshold > 1) "items" else "item")
            }
            "internal_goldhunter" -> {
                val thousands = Regex("Omode:goldhunter(\\d+)")
                    .find(flags)?.groupValues?.get(1)?.toIntOrNull()
                val amount = thousands?.times(1000) ?: threshold
                text = text.replace("%d", "%,d".format(amount))
            }
            "internal_dkmatter" -> {
                val count = Regex("Omode:dkmatter(\\d+)")
                    .find(flags)?.groupValues?.get(1)?.toIntOrNull()
                if (count != null) text = "Bring $count DkMatters to Kory in Agart"
            }
        }
        return text
    }

    /** Progress byte for [slot] in a WRAM buffer that starts at `$7E1000`. */
    fun progress(wram: ByteArray, slot: Int): Int {
        val at = PROGRESS_IN_BUFFER + slot
        if (at < 0 || at >= wram.size) return 0
        return wram[at].toInt() and 0xFF
    }

    /** Apply live progress to the configured list. */
    fun withProgress(set: Ff4ObjectiveSet, wram: ByteArray?): Ff4ObjectiveSet {
        if (wram == null) return set
        return set.copy(
            objectives = set.objectives.map { it.copy(progress = progress(wram, it.slot)) }
        )
    }

    /** Bit [id] of the reward-slot checked bitfield at `$7E1510`. */
    fun checked(wram: ByteArray, id: Int): Boolean {
        val at = CHECKED_IN_BUFFER + (id shr 3)
        if (at < 0 || at >= wram.size) return false
        return (wram[at].toInt() and (1 shl (id and 7))) != 0
    }

    /** One line per objective, for the tracker page. */
    fun lines(set: Ff4ObjectiveSet): List<String> = set.objectives.map { o ->
        val mark = if (o.gated && !o.done) "\u25cb" else o.mark
        val note = when {
            o.gated && !o.done -> "  (locked)"
            o.external -> "  (manual)"
            else -> ""
        }
        val counter = o.counter?.let { "  $it" } ?: ""
        " $mark ${o.text}$counter$note"
    }
}
