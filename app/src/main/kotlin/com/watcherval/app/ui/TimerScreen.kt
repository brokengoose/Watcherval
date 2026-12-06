package com.watcherval.app.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.AmbientTickEffect
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.watcherval.app.R
import com.watcherval.app.model.IntervalTimerEngine
import com.watcherval.app.model.TimerSnapshot
import com.watcherval.app.model.TimerStatus
import com.watcherval.app.model.WorkoutConfig
import com.watcherval.app.ui.components.IntervalRingsCanvas
import com.watcherval.app.ui.theme.WatchervalColors
import com.watcherval.app.ui.theme.WatchervalTheme
import kotlinx.coroutines.delay

@Composable
fun TimerScreen(
    snapshot: TimerSnapshot,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onStop: () -> Unit,
) {
    val ambientModeManager = LocalAmbientModeManager.current
    val ambientMode = ambientModeManager?.currentAmbientMode
    val isAmbient = ambientMode is AmbientMode.Ambient
    val view = LocalView.current

    var nowElapsedRealtimeMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var showStopConfirmation by remember { mutableStateOf(false) }

    ambientModeManager?.AmbientTickEffect {
        nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
        view.postInvalidate()
    }

    LaunchedEffect(
        snapshot.status,
        snapshot.runningSinceElapsedRealtimeMs,
        snapshot.transitionCount,
        snapshot.lastTransitionElapsedRealtimeMs,
        isAmbient,
    ) {
        nowElapsedRealtimeMs = maxOf(
            SystemClock.elapsedRealtime(),
            snapshot.lastTransitionElapsedRealtimeMs ?: 0L,
        )
        if (isAmbient) {
            view.postInvalidate()
            if (snapshot.status == TimerStatus.RUNNING) {
                while (true) {
                    val elapsed = snapshot.currentElapsedMs(nowElapsedRealtimeMs)
                    val evaluated = IntervalTimerEngine.evaluate(snapshot.config, elapsed)
                    if (evaluated.isCompleted) break
                    val delayMs = IntervalTimerEngine.msUntilNextAmbientTick(evaluated.intervalRemainingMs)
                    delay(delayMs)
                    nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
                    view.postInvalidate()
                }
            }
        } else if (snapshot.status == TimerStatus.RUNNING) {
            while (true) {
                withFrameMillis {
                    nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
                }
            }
        }
    }

    BackHandler(enabled = !showStopConfirmation) {
        if (snapshot.status == TimerStatus.COMPLETED) {
            onStop()
        } else {
            showStopConfirmation = true
        }
    }

    TimerScreenContent(
        snapshot = snapshot,
        nowElapsedRealtimeMs = maxOf(
            nowElapsedRealtimeMs,
            snapshot.lastTransitionElapsedRealtimeMs ?: 0L,
        ),
        isAmbient = isAmbient,
        showStopConfirmation = showStopConfirmation,
        onShowStopConfirmation = { showStopConfirmation = true },
        onDismissStopConfirmation = { showStopConfirmation = false },
        onPause = onPause,
        onResume = onResume,
        onRestart = onRestart,
        onStop = {
            showStopConfirmation = false
            onStop()
        },
    )
}

@Composable
private fun TimerScreenContent(
    snapshot: TimerSnapshot,
    nowElapsedRealtimeMs: Long,
    isAmbient: Boolean,
    showStopConfirmation: Boolean,
    onShowStopConfirmation: () -> Unit,
    onDismissStopConfirmation: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onStop: () -> Unit,
) {
    val elapsedMs = snapshot.currentElapsedMs(nowElapsedRealtimeMs)
    val evaluated = IntervalTimerEngine.evaluate(snapshot.config, elapsedMs)
    val countdownText = IntervalTimerEngine.formatCountdownMmSs(evaluated.intervalRemainingMs)

    ScreenScaffold(timeText = {}) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            IntervalRingsCanvas(
                outerProgress = evaluated.outerProgress,
                innerCycleProgress = evaluated.innerCycleProgress,
                set1Fraction = evaluated.set1Fraction,
                isAmbient = isAmbient,
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = countdownText,
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isAmbient) {
                        WatchervalColors.AmbientText
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    maxLines = 1,
                )

                if (!isAmbient) {
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when (snapshot.status) {
                            TimerStatus.RUNNING -> {
                                FilledIconButton(
                                    onClick = onPause,
                                    modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_pause),
                                        contentDescription = stringResource(R.string.action_pause),
                                        modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
                                    )
                                }
                            }
                            TimerStatus.PAUSED -> {
                                FilledIconButton(
                                    onClick = onResume,
                                    modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_play),
                                        contentDescription = stringResource(R.string.action_resume),
                                        modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
                                    )
                                }
                            }
                            TimerStatus.COMPLETED, TimerStatus.IDLE -> {
                                FilledIconButton(
                                    onClick = onRestart,
                                    modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_replay),
                                        contentDescription = stringResource(R.string.action_restart),
                                        modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
                                    )
                                }
                            }
                        }

                        if (snapshot.status == TimerStatus.COMPLETED) {
                            FilledTonalIconButton(
                                onClick = onStop,
                                modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = stringResource(R.string.action_done),
                                    modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
                                )
                            }
                        } else {
                            FilledTonalIconButton(
                                onClick = onShowStopConfirmation,
                                modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_stop),
                                    contentDescription = stringResource(R.string.action_stop),
                                    modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    AlertDialog(
        visible = showStopConfirmation && !isAmbient,
        onDismissRequest = onDismissStopConfirmation,
        title = { Text(stringResource(R.string.stop_dialog_title)) },
        text = { Text(stringResource(R.string.stop_dialog_text)) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = onStop)
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(onClick = onDismissStopConfirmation)
        },
    )
}

@WearPreviewDevices
@Composable
private fun TimerScreenSet1Preview() {
    WatchervalTheme {
        AppScaffold {
            TimerScreenContent(
                snapshot = TimerSnapshot(
                    config = WorkoutConfig(300, 600, 3),
                    status = TimerStatus.PAUSED,
                    accumulatedElapsedMs = 150_000L, // 2:30 into Set 1
                ),
                nowElapsedRealtimeMs = 0L,
                isAmbient = false,
                showStopConfirmation = false,
                onShowStopConfirmation = {},
                onDismissStopConfirmation = {},
                onPause = {},
                onResume = {},
                onRestart = {},
                onStop = {},
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun TimerScreenSet2Preview() {
    WatchervalTheme {
        AppScaffold {
            TimerScreenContent(
                snapshot = TimerSnapshot(
                    config = WorkoutConfig(300, 600, 3),
                    status = TimerStatus.PAUSED,
                    accumulatedElapsedMs = 1_500_000L, // 25:00 total -> Set 2 of round 2
                ),
                nowElapsedRealtimeMs = 0L,
                isAmbient = false,
                showStopConfirmation = false,
                onShowStopConfirmation = {},
                onDismissStopConfirmation = {},
                onPause = {},
                onResume = {},
                onRestart = {},
                onStop = {},
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun TimerScreenAmbientPreview() {
    WatchervalTheme {
        AppScaffold {
            TimerScreenContent(
                snapshot = TimerSnapshot(
                    config = WorkoutConfig(300, 600, 3),
                    status = TimerStatus.PAUSED,
                    accumulatedElapsedMs = 600_000L,
                ),
                nowElapsedRealtimeMs = 0L,
                isAmbient = true,
                showStopConfirmation = false,
                onShowStopConfirmation = {},
                onDismissStopConfirmation = {},
                onPause = {},
                onResume = {},
                onRestart = {},
                onStop = {},
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun TimerScreenCompletedPreview() {
    WatchervalTheme {
        AppScaffold {
            TimerScreenContent(
                snapshot = TimerSnapshot(
                    config = WorkoutConfig(300, 600, 3),
                    status = TimerStatus.COMPLETED,
                    accumulatedElapsedMs = 2_700_000L,
                ),
                nowElapsedRealtimeMs = 0L,
                isAmbient = false,
                showStopConfirmation = false,
                onShowStopConfirmation = {},
                onDismissStopConfirmation = {},
                onPause = {},
                onResume = {},
                onRestart = {},
                onStop = {},
            )
        }
    }
}
