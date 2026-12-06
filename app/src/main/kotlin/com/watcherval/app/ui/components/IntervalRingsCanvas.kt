package com.watcherval.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.watcherval.app.ui.theme.WatchervalColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the two concentric clockwise-emptying workout rings:
 * - Outer ring: total workout time remaining.
 * - Inner ring: single Set 1 + Set 2 cycle with two proportional colors, draining clockwise.
 */
@Composable
fun IntervalRingsCanvas(
    outerProgress: Float,
    innerCycleProgress: Float,
    set1Fraction: Float,
    isAmbient: Boolean,
    modifier: Modifier = Modifier,
) {
    val outerColor = if (isAmbient) WatchervalColors.AmbientStrokeActive else WatchervalColors.outerRing
    val outerTrackColor = if (isAmbient) WatchervalColors.AmbientStrokeTrack else WatchervalColors.outerRing.copy(alpha = 0.20f)

    val set1ActiveColor = if (isAmbient) WatchervalColors.AmbientStrokeActive else WatchervalColors.set1Ring
    val set1TrackColor = if (isAmbient) WatchervalColors.AmbientStrokeTrack else WatchervalColors.set1Ring.copy(alpha = 0.22f)

    val set2ActiveColor = if (isAmbient) WatchervalColors.AmbientStrokeSecondary else WatchervalColors.set2Ring
    val set2TrackColor = if (isAmbient) WatchervalColors.AmbientStrokeTrack else WatchervalColors.set2Ring.copy(alpha = 0.22f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val minDim = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)

        val outerStrokePx = (if (isAmbient) 2.5.dp else 7.dp).toPx()
        val innerStrokePx = (if (isAmbient) 3.dp else 11.dp).toPx()
        val edgeMarginPx = 6.dp.toPx()
        val ringGapPx = 6.dp.toPx()

        val outerRadius = (minDim / 2f) - edgeMarginPx - (outerStrokePx / 2f)
        val innerRadius = outerRadius - (outerStrokePx / 2f) - ringGapPx - (innerStrokePx / 2f)
        if (innerRadius <= 0f) return@Canvas

        val outerTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
        val outerSize = Size(outerRadius * 2f, outerRadius * 2f)
        val clampedOuter = outerProgress.coerceIn(0f, 1f)
        val outerElapsedSweep = 360f * clampedOuter
        val outerRemainingSweep = (360f - outerElapsedSweep).coerceAtLeast(0f)

        // Outer ring track + clockwise drain (starts full, empties clockwise from 12 o'clock)
        drawArc(
            color = outerTrackColor,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = outerTopLeft,
            size = outerSize,
            style = Stroke(width = outerStrokePx),
        )
        if (outerRemainingSweep > 0f) {
            drawArc(
                color = outerColor,
                startAngle = -90f + outerElapsedSweep,
                sweepAngle = outerRemainingSweep,
                useCenter = false,
                topLeft = outerTopLeft,
                size = outerSize,
                style = Stroke(width = outerStrokePx, cap = StrokeCap.Butt),
            )
        }

        // Inner ring proportional tracks + clockwise drain
        val innerTopLeft = Offset(center.x - innerRadius, center.y - innerRadius)
        val innerSize = Size(innerRadius * 2f, innerRadius * 2f)
        val clampedSet1Fraction = set1Fraction.coerceIn(0f, 1f)
        val set1Sweep = 360f * clampedSet1Fraction
        val set2Sweep = (360f - set1Sweep).coerceAtLeast(0f)

        if (set1Sweep > 0f) {
            drawArc(
                color = set1TrackColor,
                startAngle = -90f,
                sweepAngle = set1Sweep,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = innerStrokePx, cap = StrokeCap.Butt),
            )
        }
        if (set2Sweep > 0f) {
            drawArc(
                color = set2TrackColor,
                startAngle = -90f + set1Sweep,
                sweepAngle = set2Sweep,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = innerStrokePx, cap = StrokeCap.Butt),
            )
        }

        val cycleElapsedSweep = 360f * innerCycleProgress.coerceIn(0f, 1f)
        val set1Elapsed = cycleElapsedSweep.coerceAtMost(set1Sweep)
        val set1Remaining = (set1Sweep - set1Elapsed).coerceAtLeast(0f)
        val set2Elapsed = (cycleElapsedSweep - set1Sweep).coerceAtLeast(0f)
        val set2Remaining = (set2Sweep - set2Elapsed).coerceAtLeast(0f)

        if (set1Remaining > 0f) {
            drawArc(
                color = set1ActiveColor,
                startAngle = -90f + set1Elapsed,
                sweepAngle = set1Remaining,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = innerStrokePx, cap = StrokeCap.Butt),
            )
        }
        if (set2Remaining > 0f) {
            drawArc(
                color = set2ActiveColor,
                startAngle = -90f + set1Sweep + set2Elapsed,
                sweepAngle = set2Remaining,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = innerStrokePx, cap = StrokeCap.Butt),
            )
        }

        // Crisp black separator notches at 12 o'clock and the Set 1 -> Set 2 boundary
        if (clampedSet1Fraction > 0f && clampedSet1Fraction < 1f) {
            val tickWidth = (if (isAmbient) 1.5.dp else 2.5.dp).toPx()
            drawRingDivider(center, innerRadius, innerStrokePx, -90.0, tickWidth)
            drawRingDivider(center, innerRadius, innerStrokePx, -90.0 + set1Sweep, tickWidth)
        }
    }
}

private fun DrawScope.drawRingDivider(
    center: Offset,
    ringRadius: Float,
    strokeWidth: Float,
    angleDegrees: Double,
    dividerWidth: Float,
) {
    val rad = angleDegrees * (PI / 180.0)
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()
    val rInner = ringRadius - strokeWidth / 2f - 1f
    val rOuter = ringRadius + strokeWidth / 2f + 1f
    drawLine(
        color = Color.Black,
        start = Offset(center.x + rInner * cosA, center.y + rInner * sinA),
        end = Offset(center.x + rOuter * cosA, center.y + rOuter * sinA),
        strokeWidth = dividerWidth,
    )
}
