package com.watcherval.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Picker
import androidx.wear.compose.material3.PickerGroup
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.rememberPickerState
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.watcherval.app.R
import com.watcherval.app.data.WorkoutPreferencesRepository
import com.watcherval.app.model.IntervalTimerEngine
import com.watcherval.app.ui.theme.WatchervalColors
import com.watcherval.app.ui.theme.WatchervalTheme
import java.util.Locale

@Composable
fun DurationPickerScreen(
    title: String,
    initialSeconds: Int,
    accentColor: Color,
    allowZero: Boolean = false,
    onConfirm: (Int) -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)

    val secondStep = 10
    val secondOptionsCount = 60 / secondStep
    val minTotalSeconds = if (allowZero) 0 else secondStep
    val safeInitial = initialSeconds.coerceIn(minTotalSeconds, WorkoutPreferencesRepository.MAX_DURATION_SECONDS)
    val roundedTotalSeconds = ((safeInitial + secondStep / 2) / secondStep) * secondStep
    val clampedTotalSeconds = roundedTotalSeconds.coerceIn(minTotalSeconds, WorkoutPreferencesRepository.MAX_DURATION_SECONDS)
    val initialMin = (clampedTotalSeconds / 60).coerceIn(0, 59)
    val initialSecIndex = ((clampedTotalSeconds % 60) / secondStep).coerceIn(0, secondOptionsCount - 1)

    val minutesState = rememberPickerState(
        initialNumberOfOptions = 60,
        initiallySelectedIndex = initialMin,
        shouldRepeatOptions = true,
    )
    val secondsState = rememberPickerState(
        initialNumberOfOptions = secondOptionsCount,
        initiallySelectedIndex = initialSecIndex,
        shouldRepeatOptions = true,
    )
    var selectedPickerIndex by remember { mutableIntStateOf(0) }

    val totalSelectedSeconds =
        minutesState.selectedOptionIndex * 60 + secondsState.selectedOptionIndex * secondStep
    val minutesContentDesc = stringResource(R.string.picker_minutes)
    val secondsContentDesc = stringResource(R.string.picker_seconds)

    ScreenScaffold(timeText = {}) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 18.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = accentColor,
            )

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                PickerGroup(
                    selectedPickerState = if (selectedPickerIndex == 0) minutesState else secondsState,
                    autoCenter = true,
                ) {
                    PickerGroupItem(
                        pickerState = minutesState,
                        selected = selectedPickerIndex == 0,
                        onSelected = { selectedPickerIndex = 0 },
                        option = { optionIndex, isSelected ->
                            Text(
                                text = String.format(Locale.US, "%02d", optionIndex),
                                style = MaterialTheme.typography.displaySmall,
                                color = if (isSelected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        contentDescription = { minutesContentDesc },
                        modifier = Modifier.size(width = 64.dp, height = 96.dp),
                    )

                    PickerGroupItem(
                        pickerState = secondsState,
                        selected = selectedPickerIndex == 1,
                        onSelected = { selectedPickerIndex = 1 },
                        option = { optionIndex, isSelected ->
                            Text(
                                text = String.format(Locale.US, "%02d", optionIndex * secondStep),
                                style = MaterialTheme.typography.displaySmall,
                                color = if (isSelected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        contentDescription = { secondsContentDesc },
                        modifier = Modifier.size(width = 64.dp, height = 96.dp),
                    )
                }
            }

            EdgeButton(
                onClick = { onConfirm(totalSelectedSeconds) },
                enabled = allowZero || totalSelectedSeconds > 0,
                buttonSize = EdgeButtonSize.Small,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = stringResource(R.string.action_confirm),
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
            }
        }
    }
}

@Composable
fun SetsPickerScreen(
    initialSets: Int,
    cycleDurationSeconds: Int,
    accentColor: Color,
    onConfirm: (Int) -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)

    val maxSets = WorkoutPreferencesRepository.MAX_SETS
    val safeInitial = initialSets.coerceIn(1, maxSets)
    val pickerState = rememberPickerState(
        initialNumberOfOptions = maxSets,
        initiallySelectedIndex = safeInitial - 1,
        shouldRepeatOptions = true,
    )

    ScreenScaffold(timeText = {}) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 18.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.label_sets),
                style = MaterialTheme.typography.titleMedium,
                color = accentColor,
            )

            Picker(
                state = pickerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                contentDescription = {
                    val selectedSets = pickerState.selectedOptionIndex + 1
                    "$selectedSets, ${IntervalTimerEngine.formatDurationCompact(selectedSets * cycleDurationSeconds)}"
                },
            ) { optionIndex ->
                val isSelected = optionIndex == pickerState.selectedOptionIndex
                val sets = optionIndex + 1
                val totalSeconds = sets * cycleDurationSeconds
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "$sets",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (isSelected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = IntervalTimerEngine.formatDurationCompact(totalSeconds),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        },
                    )
                }
            }

            EdgeButton(
                onClick = { onConfirm(pickerState.selectedOptionIndex + 1) },
                buttonSize = EdgeButtonSize.Small,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = stringResource(R.string.action_confirm),
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
            }
        }
    }
}

@WearPreviewDevices
@Composable
private fun DurationPickerPreview() {
    WatchervalTheme {
        AppScaffold {
            DurationPickerScreen(
                title = "Set 1",
                initialSeconds = 300,
                accentColor = WatchervalColors.set1Ring,
                onConfirm = {},
                onCancel = {},
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun SetsPickerPreview() {
    WatchervalTheme {
        AppScaffold {
            SetsPickerScreen(
                initialSets = 3,
                cycleDurationSeconds = 900,
                accentColor = WatchervalColors.outerRing,
                onConfirm = {},
                onCancel = {},
            )
        }
    }
}
