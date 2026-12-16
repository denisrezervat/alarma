package ro.massive.alarma

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTest {
    private val M = SleepLogic.MOVE

    @Test fun wakesOnlyInsideWindowAndOnMovement() {
        val ring = 1_000_000_000L
        val moving = listOf(0, 0, M)
        assertTrue(SleepLogic.shouldWake(ring - 10 * 60_000L, ring, moving))
        assertFalse(SleepLogic.shouldWake(ring - 20 * 60_000L, ring, moving)) // too early
        assertFalse(SleepLogic.shouldWake(ring - 10 * 60_000L, ring, listOf(M, 0, 0))) // deep sleep now
        assertFalse(SleepLogic.shouldWake(ring + 60_000L, ring, moving)) // already past: regular alarm rings
    }

    @Test fun fallsAsleepAfterTenCalmMinutes() {
        assertEquals(5, SleepLogic.fellAsleepAt(List(5) { M } + List(10) { 0 }))
        assertNull(SleepLogic.fellAsleepAt(List(20) { if (it % 5 == 0) M else 0 }))
    }

    @Test fun summaryCountsOnlyAsleepPart() {
        val moves = List(30) { M } + List(60) { 0 } + List(30) { if (it % 2 == 0) M else 0 }
        val n = SleepLogic.summary(0, 120 * 60_000L, moves)
        assertEquals(90, n.asleepMin)
        assertEquals(83, n.calmPct) // 60 + 15 calm of 90
    }

    @Test fun bedtimeIsEightHoursPlusFallingAsleep() {
        assertEquals(8 * 60 + 15, ((1_000_000_000L - SleepLogic.bedtime(1_000_000_000L)) / 60_000).toInt())
    }
}
