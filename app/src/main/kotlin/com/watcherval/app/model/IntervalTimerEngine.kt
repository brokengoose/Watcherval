package com.watcherval.app.model

import java.util.Locale

/**
 * User-configured interval workout parameters.
 */
data class WorkoutConfig(
    val set1Seconds: Int = DEFAULT_SET_1_SECONDS,
    val set2Seconds: Int = DEFAULT_SET_2_SECONDS,
    val totalSets: Int = DEFAULT_TOTAL_SETS,
) {
    val set1DurationMs: Long get() = set1Seconds.toLong() * 1000L
    val set2DurationMs: Long get() = set2Seconds.toLong() * 1000L
    val cycleDurationMs: Long get() = set1DurationMs + set2DurationMs
    val totalWorkoutDurationMs: Long get() = cycleDurationMs * totalSets.toLong()
    val set1Fraction: Float
        get() = if (cycleDurationMs > 0L) set1DurationMs.toFloat() / cycleDurationMs.toFloat() else 0.5f

    val hasSet2: Boolean get() = set2Seconds > 0

    val isValid: Boolean get() = set1Seconds > 0 && set2Seconds >= 0 && totalSets > 0

    companion object {
        const val DEFAULT_SET_1_SECONDS = 300 // 5:00
        const val DEFAULT_SET_2_SECONDS = 600 // 10:00
        const val DEFAULT_TOTAL_SETS = 3
    }
}

enum class IntervalPhase {
    SET_1,
    SET_2,
}

enum class TimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    COMPLETED,
}

/**
 * Monotonic-clock snapshot shared between the foreground service and the UI.
 */
data class TimerSnapshot(
    val config: WorkoutConfig = WorkoutConfig(),
    val status: TimerStatus = TimerStatus.IDLE,
    val accumulatedElapsedMs: Long = 0L,
    val runningSinceElapsedRealtimeMs: Long? = null,
    val transitionCount: Int = 0,
    val lastTransitionElapsedRealtimeMs: Long? = null,
) {
    fun currentElapsedMs(nowElapsedRealtimeMs: Long): Long {
        val raw = if (status == TimerStatus.RUNNING && runningSinceElapsedRealtimeMs != null) {
            accumulatedElapsedMs + (nowElapsedRealtimeMs - runningSinceElapsedRealtimeMs).coerceAtLeast(0L)
        } else {
            accumulatedElapsedMs
        }
        return raw.coerceIn(0L, config.totalWorkoutDurationMs)
    }
}

/**
 * Derived timer state evaluated at a specific elapsed workout duration.
 */
data class EvaluatedTimerState(
    val totalElapsedMs: Long,
    val currentSetIndex: Int,
    val currentPhase: IntervalPhase,
    val intervalRemainingMs: Long,
    val outerProgress: Float,
    val innerCycleProgress: Float,
    val set1Fraction: Float,
    val transitionCount: Int,
    val nextBoundaryElapsedMs: Long?,
    val isCompleted: Boolean,
)

/**
 * Pure interval timer math and formatting helpers.
 */
object IntervalTimerEngine {

    fun evaluate(config: WorkoutConfig, rawElapsedMs: Long): EvaluatedTimerState {
        require(config.isValid) { "WorkoutConfig must have positive durations and set count" }

        val totalMs = config.totalWorkoutDurationMs
        val elapsed = rawElapsedMs.coerceIn(0L, totalMs)
        val transitionsPerCycle = if (config.hasSet2) 2 else 1

        if (elapsed >= totalMs) {
            return EvaluatedTimerState(
                totalElapsedMs = totalMs,
                currentSetIndex = config.totalSets - 1,
                currentPhase = if (config.hasSet2) IntervalPhase.SET_2 else IntervalPhase.SET_1,
                intervalRemainingMs = 0L,
                outerProgress = 1f,
                innerCycleProgress = 1f,
                set1Fraction = config.set1Fraction,
                transitionCount = config.totalSets * transitionsPerCycle,
                nextBoundaryElapsedMs = null,
                isCompleted = true,
            )
        }

        val cycleMs = config.cycleDurationMs
        val cycleIndex = (elapsed / cycleMs).toInt()
        val elapsedInCycle = elapsed % cycleMs

        val phase: IntervalPhase
        val remainingMs: Long
        val transitionCount: Int
        val nextBoundaryMs: Long

        if (elapsedInCycle < config.set1DurationMs) {
            phase = IntervalPhase.SET_1
            remainingMs = config.set1DurationMs - elapsedInCycle
            transitionCount = cycleIndex * transitionsPerCycle
            nextBoundaryMs = cycleIndex * cycleMs + config.set1DurationMs
        } else {
            phase = IntervalPhase.SET_2
            remainingMs = cycleMs - elapsedInCycle
            transitionCount = cycleIndex * transitionsPerCycle + 1
            nextBoundaryMs = (cycleIndex + 1) * cycleMs
        }

        return EvaluatedTimerState(
            totalElapsedMs = elapsed,
            currentSetIndex = cycleIndex,
            currentPhase = phase,
            intervalRemainingMs = remainingMs,
            outerProgress = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f),
            innerCycleProgress = (elapsedInCycle.toFloat() / cycleMs.toFloat()).coerceIn(0f, 1f),
            set1Fraction = config.set1Fraction,
            transitionCount = transitionCount,
            nextBoundaryElapsedMs = nextBoundaryMs,
            isCompleted = false,
        )
    }

    /**
     * Formats remaining milliseconds as a steady mm:ss countdown using ceiling rounding
     * so 5:00 -> 0:00 counts down naturally without skipping the top second.
     */
    fun formatCountdownMmSs(remainingMs: Long): String {
        val totalSeconds = ((remainingMs.coerceAtLeast(0L) + 999L) / 1000L).toInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    /**
     * Compact m:ss format for setup buttons and summaries (e.g. 5:00, 10:00, 45:00).
     */
    fun formatDurationCompact(totalSeconds: Int): String {
        val safeSeconds = totalSeconds.coerceAtLeast(0)
        val minutes = safeSeconds / 60
        val seconds = safeSeconds % 60
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    /**
     * Delay until the next [stepMs] countdown boundary (with a small 25ms cushion to clear
     * ceiling-second rounding), bounded to at most [stepMs] so Ambient Mode refreshes at least
     * every 10 seconds.
     */
    fun msUntilNextAmbientTick(intervalRemainingMs: Long, stepMs: Long = 10_000L): Long {
        if (intervalRemainingMs <= 0L) return stepMs
        val remainder = intervalRemainingMs % stepMs
        val rawDelay = if (remainder == 0L) stepMs else remainder
        return (rawDelay + 25L).coerceAtMost(stepMs)
    }
}
