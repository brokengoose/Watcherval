package com.watcherval.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalTimerEngineTest {

    // User's example: 5:00 run + 10:00 walk x 3 sets = 45:00 total
    private val exampleConfig = WorkoutConfig(
        set1Seconds = 300,
        set2Seconds = 600,
        totalSets = 3,
    )

    @Test
    fun exampleWorkoutTotalsAndRatio() {
        assertEquals(300_000L, exampleConfig.set1DurationMs)
        assertEquals(600_000L, exampleConfig.set2DurationMs)
        assertEquals(900_000L, exampleConfig.cycleDurationMs)
        assertEquals(2_700_000L, exampleConfig.totalWorkoutDurationMs)
        assertEquals(1f / 3f, exampleConfig.set1Fraction, 1e-5f)
        assertTrue(exampleConfig.isValid)
    }

    @Test
    fun exampleWorkoutProgressionAcrossAllSets() {
        // Start (0:00 elapsed): Set 1 of cycle 0, 5:00 remaining
        val start = IntervalTimerEngine.evaluate(exampleConfig, 0L)
        assertEquals(0, start.currentSetIndex)
        assertEquals(IntervalPhase.SET_1, start.currentPhase)
        assertEquals(300_000L, start.intervalRemainingMs)
        assertEquals(0f, start.outerProgress, 1e-5f)
        assertEquals(0f, start.innerCycleProgress, 1e-5f)
        assertEquals(0, start.transitionCount)
        assertEquals(300_000L, start.nextBoundaryElapsedMs)
        assertFalse(start.isCompleted)

        // Mid Set 1 (2:30 elapsed): 2:30 remaining, inner = 1/6, outer = 1/18
        val midSet1 = IntervalTimerEngine.evaluate(exampleConfig, 150_000L)
        assertEquals(0, midSet1.currentSetIndex)
        assertEquals(IntervalPhase.SET_1, midSet1.currentPhase)
        assertEquals(150_000L, midSet1.intervalRemainingMs)
        assertEquals(1f / 18f, midSet1.outerProgress, 1e-5f)
        assertEquals(1f / 6f, midSet1.innerCycleProgress, 1e-5f)
        assertEquals(0, midSet1.transitionCount)

        // Exact Set 1 -> Set 2 boundary (5:00 elapsed): Set 2 starts, 10:00 remaining, transitionCount = 1
        val set1End = IntervalTimerEngine.evaluate(exampleConfig, 300_000L)
        assertEquals(0, set1End.currentSetIndex)
        assertEquals(IntervalPhase.SET_2, set1End.currentPhase)
        assertEquals(600_000L, set1End.intervalRemainingMs)
        assertEquals(1f / 9f, set1End.outerProgress, 1e-5f)
        assertEquals(1f / 3f, set1End.innerCycleProgress, 1e-5f)
        assertEquals(1, set1End.transitionCount)
        assertEquals(900_000L, set1End.nextBoundaryElapsedMs)
        assertFalse(set1End.isCompleted)

        // Cycle 0 -> Cycle 1 boundary (15:00 elapsed): inner ring resets to 0, outer = 1/3, transitionCount = 2
        val cycle1End = IntervalTimerEngine.evaluate(exampleConfig, 900_000L)
        assertEquals(1, cycle1End.currentSetIndex)
        assertEquals(IntervalPhase.SET_1, cycle1End.currentPhase)
        assertEquals(300_000L, cycle1End.intervalRemainingMs)
        assertEquals(1f / 3f, cycle1End.outerProgress, 1e-5f)
        assertEquals(0f, cycle1End.innerCycleProgress, 1e-5f)
        assertEquals(2, cycle1End.transitionCount)
        assertEquals(1_200_000L, cycle1End.nextBoundaryElapsedMs)

        // Cycle 1 Set 2 (25:00 elapsed = 10:00 into cycle 1): 5:00 remaining in Set 2
        val cycle1Set2 = IntervalTimerEngine.evaluate(exampleConfig, 1_500_000L)
        assertEquals(1, cycle1Set2.currentSetIndex)
        assertEquals(IntervalPhase.SET_2, cycle1Set2.currentPhase)
        assertEquals(300_000L, cycle1Set2.intervalRemainingMs)
        assertEquals(25f / 45f, cycle1Set2.outerProgress, 1e-5f)
        assertEquals(10f / 15f, cycle1Set2.innerCycleProgress, 1e-5f)
        assertEquals(3, cycle1Set2.transitionCount)

        // Final second (44:59 elapsed)
        val lastSecond = IntervalTimerEngine.evaluate(exampleConfig, 2_699_000L)
        assertEquals(2, lastSecond.currentSetIndex)
        assertEquals(IntervalPhase.SET_2, lastSecond.currentPhase)
        assertEquals(1_000L, lastSecond.intervalRemainingMs)
        assertEquals(5, lastSecond.transitionCount)
        assertEquals(2_700_000L, lastSecond.nextBoundaryElapsedMs)
        assertFalse(lastSecond.isCompleted)

        // Exact completion (45:00 elapsed)
        val completed = IntervalTimerEngine.evaluate(exampleConfig, 2_700_000L)
        assertEquals(2, completed.currentSetIndex)
        assertEquals(IntervalPhase.SET_2, completed.currentPhase)
        assertEquals(0L, completed.intervalRemainingMs)
        assertEquals(1f, completed.outerProgress, 1e-5f)
        assertEquals(1f, completed.innerCycleProgress, 1e-5f)
        assertEquals(6, completed.transitionCount)
        assertNull(completed.nextBoundaryElapsedMs)
        assertTrue(completed.isCompleted)
    }

    @Test
    fun countdownCeilingFormattingAvoidsSkippingTopSecond() {
        assertEquals("05:00", IntervalTimerEngine.formatCountdownMmSs(300_000L))
        assertEquals("05:00", IntervalTimerEngine.formatCountdownMmSs(299_001L))
        assertEquals("04:59", IntervalTimerEngine.formatCountdownMmSs(299_000L))
        assertEquals("00:01", IntervalTimerEngine.formatCountdownMmSs(1L))
        assertEquals("00:00", IntervalTimerEngine.formatCountdownMmSs(0L))
        assertEquals("00:00", IntervalTimerEngine.formatCountdownMmSs(-500L))
    }

    @Test
    fun compactDurationFormattingForSetup() {
        assertEquals("5:00", IntervalTimerEngine.formatDurationCompact(300))
        assertEquals("10:00", IntervalTimerEngine.formatDurationCompact(600))
        assertEquals("45:00", IntervalTimerEngine.formatDurationCompact(2700))
        assertEquals("0:45", IntervalTimerEngine.formatDurationCompact(45))
    }

    @Test
    fun pauseResumeSnapshotPreservesElapsedContinuity() {
        val running = TimerSnapshot(
            config = exampleConfig,
            status = TimerStatus.RUNNING,
            accumulatedElapsedMs = 0L,
            runningSinceElapsedRealtimeMs = 1_000L,
        )
        assertEquals(120_000L, running.currentElapsedMs(121_000L))

        val paused = running.copy(
            status = TimerStatus.PAUSED,
            accumulatedElapsedMs = running.currentElapsedMs(121_000L),
            runningSinceElapsedRealtimeMs = null,
        )
        // Time advances while paused: elapsed stays frozen at 120_000ms
        assertEquals(120_000L, paused.currentElapsedMs(500_000L))

        val resumed = paused.copy(
            status = TimerStatus.RUNNING,
            runningSinceElapsedRealtimeMs = 500_000L,
        )
        assertEquals(180_000L, resumed.currentElapsedMs(560_000L))
    }

    @Test
    fun elapsedPastWorkoutEndClampsToCompletedState() {
        val clamped = IntervalTimerEngine.evaluate(exampleConfig, 9_999_999L)
        assertTrue(clamped.isCompleted)
        assertEquals(exampleConfig.totalWorkoutDurationMs, clamped.totalElapsedMs)
        assertEquals(1f, clamped.outerProgress, 1e-5f)
        assertEquals(1f, clamped.innerCycleProgress, 1e-5f)
        assertEquals(0L, clamped.intervalRemainingMs)
    }

    @Test
    fun asymmetricIntervalsCalculateAccurateFractions() {
        val tabata = WorkoutConfig(set1Seconds = 20, set2Seconds = 10, totalSets = 8)
        assertEquals(2f / 3f, tabata.set1Fraction, 1e-5f)

        val inRest = IntervalTimerEngine.evaluate(tabata, 25_000L)
        assertEquals(0, inRest.currentSetIndex)
        assertEquals(IntervalPhase.SET_2, inRest.currentPhase)
        assertEquals(5_000L, inRest.intervalRemainingMs)
        assertEquals(25f / 30f, inRest.innerCycleProgress, 1e-5f)
    }

    @Test
    fun set2ZeroIsValidOnlyWhenSet1IsPositive() {
        assertTrue(WorkoutConfig(set1Seconds = 60, set2Seconds = 0, totalSets = 3).isValid)
        assertFalse(WorkoutConfig(set1Seconds = 0, set2Seconds = 60, totalSets = 3).isValid)
        assertFalse(WorkoutConfig(set1Seconds = 0, set2Seconds = 0, totalSets = 3).isValid)
    }

    @Test
    fun set2ZeroRunsSet1OnlyCyclesWithFullInnerRing() {
        val singleInterval = WorkoutConfig(set1Seconds = 60, set2Seconds = 0, totalSets = 3)
        assertFalse(singleInterval.hasSet2)
        assertEquals(1f, singleInterval.set1Fraction, 1e-5f)
        assertEquals(60_000L, singleInterval.cycleDurationMs)
        assertEquals(180_000L, singleInterval.totalWorkoutDurationMs)

        // Start of cycle 0
        val start = IntervalTimerEngine.evaluate(singleInterval, 0L)
        assertEquals(0, start.currentSetIndex)
        assertEquals(IntervalPhase.SET_1, start.currentPhase)
        assertEquals(60_000L, start.intervalRemainingMs)
        assertEquals(0, start.transitionCount)
        assertEquals(60_000L, start.nextBoundaryElapsedMs)

        // Mid cycle 1 (90s elapsed = 30s into cycle 1)
        val midCycle1 = IntervalTimerEngine.evaluate(singleInterval, 90_000L)
        assertEquals(1, midCycle1.currentSetIndex)
        assertEquals(IntervalPhase.SET_1, midCycle1.currentPhase)
        assertEquals(30_000L, midCycle1.intervalRemainingMs)
        assertEquals(0.5f, midCycle1.outerProgress, 1e-5f)
        assertEquals(0.5f, midCycle1.innerCycleProgress, 1e-5f)
        assertEquals(1f, midCycle1.set1Fraction, 1e-5f)
        assertEquals(1, midCycle1.transitionCount)
        assertEquals(120_000L, midCycle1.nextBoundaryElapsedMs)
        assertFalse(midCycle1.isCompleted)

        // Boundary into cycle 2 (120s elapsed)
        val cycle2Start = IntervalTimerEngine.evaluate(singleInterval, 120_000L)
        assertEquals(2, cycle2Start.currentSetIndex)
        assertEquals(IntervalPhase.SET_1, cycle2Start.currentPhase)
        assertEquals(60_000L, cycle2Start.intervalRemainingMs)
        assertEquals(0f, cycle2Start.innerCycleProgress, 1e-5f)
        assertEquals(2, cycle2Start.transitionCount)

        // Completion (180s elapsed)
        val completed = IntervalTimerEngine.evaluate(singleInterval, 180_000L)
        assertEquals(2, completed.currentSetIndex)
        assertEquals(IntervalPhase.SET_1, completed.currentPhase)
        assertEquals(0L, completed.intervalRemainingMs)
        assertEquals(1f, completed.outerProgress, 1e-5f)
        assertEquals(1f, completed.innerCycleProgress, 1e-5f)
        assertEquals(3, completed.transitionCount)
        assertNull(completed.nextBoundaryElapsedMs)
        assertTrue(completed.isCompleted)
    }

    @Test
    fun ambientTickDelayAlignsToTenSecondBoundariesAndCapsAtTenSeconds() {
        assertEquals(2_425L, IntervalTimerEngine.msUntilNextAmbientTick(292_400L))
        assertEquals(10_000L, IntervalTimerEngine.msUntilNextAmbientTick(289_975L))
        assertEquals(10_000L, IntervalTimerEngine.msUntilNextAmbientTick(290_000L))
        assertEquals(5_025L, IntervalTimerEngine.msUntilNextAmbientTick(5_000L))
        assertEquals(10_000L, IntervalTimerEngine.msUntilNextAmbientTick(0L))
    }
}
