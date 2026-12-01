package com.freeenterprise.ff4

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The objective model, using the fixtures measured from real seeds in
 * `TRACKER_OBJECTIVES.md`: Milon + Tower of Zot (two simple objectives), boss-collector 5
 * (one counter objective), and a `Onone` seed that has none at all.
 */
class Ff4ObjectivesTest {

    private val labels = mapOf(
        0x27 to Ff4ObjectiveDef("boss_milon", "Defeat Milon"),
        0x4C to Ff4ObjectiveDef("quest_zot", "Complete the Tower of Zot"),
        0x6B to Ff4ObjectiveDef("internal_bosscollector", "Defeat %d %t"),
        0x6C to Ff4ObjectiveDef("internal_goldhunter", "Bring %d GP to Tory in Agart"),
    )

    /** A ROM-sized buffer with the objective tables written where the engine puts them. */
    private fun rom(
        count: Int,
        required: Int,
        ids: List<Int>,
        thresholds: List<Int> = ids.map { 1 },
        hard: Int = 0,
        layout: Ff4ObjectiveLayout = Ff4ObjectiveLayout.GALE,
    ): ByteArray {
        val rom = ByteArray(0x200000)
        rom[Ff4Objectives.romOffset(Ff4Objectives.BUS_COUNT)] = count.toByte()
        rom[Ff4Objectives.romOffset(Ff4Objectives.BUS_REQUIRED)] = required.toByte()
        layout.hardRequired?.let { rom[Ff4Objectives.romOffset(it)] = hard.toByte() }
        ids.forEachIndexed { i, code ->
            rom[Ff4Objectives.romOffset(Ff4Objectives.BUS_IDS) + i] = code.toByte()
        }
        thresholds.forEachIndexed { i, t ->
            rom[Ff4Objectives.romOffset(layout.thresholds) + i] = t.toByte()
        }
        return rom
    }

    /** A WRAM buffer as the app reads it: `$7E1000` onwards. */
    private fun wram(progress: Map<Int, Int> = emptyMap(), checked: Set<Int> = emptySet()): ByteArray {
        val buf = ByteArray(0x800)
        progress.forEach { (slot, value) ->
            buf[Ff4Objectives.PROGRESS_IN_BUFFER + slot] = value.toByte()
        }
        checked.forEach { id ->
            val at = Ff4Objectives.CHECKED_IN_BUFFER + (id shr 3)
            buf[at] = (buf[at].toInt() or (1 shl (id and 7))).toByte()
        }
        return buf
    }

    @Test
    fun readsTheMeasuredMilonAndZotSeed() {
        val set = Ff4Objectives.fromRom(rom(2, 2, listOf(0x27, 0x4C)), labels)!!
        assertEquals(2, set.objectives.size)
        assertEquals(listOf("Defeat Milon", "Complete the Tower of Zot"), set.objectives.map { it.text })
        assertEquals(2, set.required)
        assertFalse(set.complete)
        assertEquals("0 of 2 complete \u00b7 2 more required", set.footer())
    }

    @Test
    fun templatedObjectivesAreFilledInTheWayTheSpoilerDoesIt() {
        // Measured: Omode:bosscollector5 -> id 0x6B, threshold 5, spoiler "Defeat 5 bosses".
        val boss = Ff4Objectives.fromRom(rom(1, 1, listOf(0x6B), listOf(5)), labels)!!
        assertEquals("Defeat 5 bosses", boss.objectives.single().text)
        // Measured: Omode:goldhunter250 -> id 0x6C, threshold 1, spoiler "Bring 250,000 GP".
        val gold = Ff4Objectives.fromRom(
            rom(1, 1, listOf(0x6C)), labels, "Omode:goldhunter250/req:all/win:game"
        )!!
        assertEquals("Bring 250,000 GP to Tory in Agart", gold.objectives.single().text)
    }

    @Test
    fun readsTheBossCollectorCounter() {
        val set = Ff4Objectives.fromRom(rom(1, 1, listOf(0x6B), listOf(5)), labels)!!
        val counter = set.objectives.single()
        assertEquals(5, counter.threshold)
        val simple = Ff4Objectives.fromRom(rom(1, 1, listOf(0x27)), labels)!!
        assertNull("a simple objective shows no counter", simple.objectives.single().counter)

        val three = Ff4Objectives.withProgress(set, wram(mapOf(0 to 3)))
        assertEquals("3/5", three.objectives.single().counter)
        assertFalse(three.objectives.single().done)
        assertFalse(three.complete)

        val five = Ff4Objectives.withProgress(set, wram(mapOf(0 to 5)))
        assertTrue(five.objectives.single().done)
        assertTrue(five.complete)
    }

    @Test
    fun theGolbezLayoutIsReadFromItsOwnThresholdBlock() {
        // 4.6 puts thresholds at $21F820, where 4.7 keeps hard-required ids. Reading Gale's
        // address on a 4.6 seed is what made objectives list but never tick.
        val golbez = Ff4Objectives.fromRom(
            rom(1, 1, listOf(0x6B), listOf(5), layout = Ff4ObjectiveLayout.GOLBEZ_46),
            labels, "", Ff4ObjectiveLayout.GOLBEZ_46,
        )!!
        assertEquals(5, golbez.objectives.single().threshold)
        val done = Ff4Objectives.withProgress(golbez, wram(mapOf(0 to 5)))
        assertTrue("with the right layout the objective ticks", done.objectives.single().done)

        // ...and the same ROM read with Gale's layout must not silently tick.
        val wrong = Ff4Objectives.fromRom(
            rom(1, 1, listOf(0x6B), listOf(5), layout = Ff4ObjectiveLayout.GOLBEZ_46),
            labels, "", Ff4ObjectiveLayout.GALE,
        )!!
        assertFalse(Ff4Objectives.withProgress(wrong, wram(mapOf(0 to 5))).objectives.single().done)
    }

    @Test
    fun goldGoalComesFromTheRomAndFallsBackToFlags() {
        val r = rom(1, 1, listOf(0x6C), listOf(1))
        // 24-bit little-endian at $21FA06, measured as 0x03D090 for 250,000.
        val at = Ff4Objectives.romOffset(0x21FA06L)
        r[at] = 0x90.toByte(); r[at + 1] = 0xD0.toByte(); r[at + 2] = 0x03.toByte()
        val fromRom = Ff4Objectives.fromRom(r, labels, "")!!
        assertEquals("Bring 250,000 GP to Tory in Agart", fromRom.objectives.single().text)
        val fromFlags = Ff4Objectives.fromRom(
            rom(1, 1, listOf(0x6C), listOf(1)), labels, "Omode:goldhunter250"
        )!!
        assertEquals("Bring 250,000 GP to Tory in Agart", fromFlags.objectives.single().text)
    }

    @Test
    fun aSeedWithoutObjectivesHasNoModel() {
        // The measured Onone seed: count 0, every id zero, no objectives in the spoiler.
        assertNull(Ff4Objectives.fromRom(rom(0, 0, List(4) { 0 }), labels))
    }

    @Test
    fun completionNeedsTheRequiredNumber() {
        val set = Ff4Objectives.fromRom(rom(3, 2, listOf(0x27, 0x4C, 0x6B), listOf(1, 1, 5)), labels)!!
        val one = Ff4Objectives.withProgress(set, wram(mapOf(0 to 1)))
        assertEquals(1, one.doneCount)
        assertFalse("one of three is not enough when two are required", one.complete)
        val two = Ff4Objectives.withProgress(set, wram(mapOf(0 to 1, 1 to 1)))
        assertEquals(2, two.doneCount)
        assertTrue(two.complete)
        assertEquals("2 of 3 complete \u00b7 requirement met", two.footer())
    }

    @Test
    fun hardRequiredCountIsShownButDoesNotFakeCompletion() {
        val set = Ff4Objectives.fromRom(rom(2, 1, listOf(0x27, 0x4C), hard = 2), labels)!!
        val one = Ff4Objectives.withProgress(set, wram(mapOf(0 to 1)))
        assertTrue(one.complete)
        assertEquals("1 of 2 complete \u00b7 requirement met \u00b7 2 hard", one.footer())
    }

    @Test
    fun unknownCodeIsNamedByNumberRatherThanDropped() {
        val set = Ff4Objectives.fromRom(rom(1, 1, listOf(0x6F)), labels)!!
        assertEquals("Objective 0x6F", set.objectives.single().text)
    }

    @Test
    fun progressPastTheThresholdStillReadsAsDone() {
        val set = Ff4Objectives.fromRom(rom(1, 1, listOf(0x6B), listOf(5)), labels)!!
        val done = Ff4Objectives.withProgress(set, wram(mapOf(0 to 9)))
        assertTrue(done.objectives.single().done)
        assertEquals("9/5", done.objectives.single().counter)
    }

    @Test
    fun checkedBitsComeFromTheRewardSlotField() {
        val buf = wram(checked = setOf(0x20, 0x5D, 0x60))
        assertTrue(Ff4Objectives.checked(buf, 0x20))
        assertTrue("0x5D is the objective reward slot", Ff4Objectives.checked(buf, 0x5D))
        assertTrue(Ff4Objectives.checked(buf, 0x60))
        assertFalse(Ff4Objectives.checked(buf, 0x21))
        assertFalse("reads must stay in bounds", Ff4Objectives.checked(ByteArray(3), 0x60))
    }

    @Test
    fun linesMarkDoneAndCountersWithTheRomsGlyphs() {
        val set = Ff4Objectives.fromRom(rom(2, 2, listOf(0x27, 0x6B), listOf(1, 5)), labels)!!
        val live = Ff4Objectives.withProgress(set, wram(mapOf(0 to 1, 1 to 2)))
        val lines = Ff4Objectives.lines(live)
        assertEquals(" \u2713 Defeat Milon", lines[0])
        assertEquals(" \u00b7 Defeat 5 bosses  2/5", lines[1])
    }
}
