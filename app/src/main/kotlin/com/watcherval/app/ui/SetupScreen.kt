package com.watcherval.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.watcherval.app.R
import com.watcherval.app.model.IntervalTimerEngine
import com.watcherval.app.model.WorkoutConfig
import com.watcherval.app.ui.theme.WatchervalColors
import com.watcherval.app.ui.theme.WatchervalTheme

@Composable
fun SetupScreen(
    config: WorkoutConfig,
    onEditSet1: () -> Unit,
    onEditSet2: () -> Unit,
    onEditSets: () -> Unit,
    onStart: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val totalSeconds = (config.set1Seconds + config.set2Seconds) * config.totalSets

    ScreenScaffold(
        scrollState = listState,
        scrollIndicator = {
            if (!LocalScrollCaptureInProgress.current) {
                ScrollIndicator(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    state = listState,
                )
            }
        },
        edgeButton = {
            EdgeButton(
                onClick = onStart,
                enabled = config.isValid,
                modifier = Modifier.scrollable(
                    state = listState,
                    orientation = Orientation.Vertical,
                    reverseDirection = true,
                    overscrollEffect = rememberOverscrollEffect(),
                ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = stringResource(R.string.action_start),
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
            }
        },
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ListHeaderDefaults.minimumTopListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec),
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            item {
                ConfigRowButton(
                    label = stringResource(R.string.label_set_1),
                    value = IntervalTimerEngine.formatDurationCompact(config.set1Seconds),
                    dotColor = WatchervalColors.set1Ring,
                    onClick = onEditSet1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec),
                )
            }

            item {
                ConfigRowButton(
                    label = stringResource(R.string.label_set_2),
                    value = IntervalTimerEngine.formatDurationCompact(config.set2Seconds),
                    dotColor = WatchervalColors.set2Ring,
                    onClick = onEditSet2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec),
                )
            }

            item {
                ConfigRowButton(
                    label = stringResource(R.string.label_sets),
                    value = "${config.totalSets} • ${IntervalTimerEngine.formatDurationCompact(totalSeconds)}",
                    dotColor = WatchervalColors.outerRing,
                    onClick = onEditSets,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec),
                )
            }
        }
    }
}

@Composable
private fun ConfigRowButton(
    label: String,
    value: String,
    dotColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        transformation = transformation,
        icon = {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(dotColor, CircleShape),
            )
        },
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        secondaryLabel = {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@WearPreviewDevices
@Composable
private fun SetupScreenPreview() {
    WatchervalTheme {
        AppScaffold {
            SetupScreen(
                config = WorkoutConfig(set1Seconds = 300, set2Seconds = 600, totalSets = 3),
                onEditSet1 = {},
                onEditSet2 = {},
                onEditSets = {},
                onStart = {},
            )
        }
    }
}
