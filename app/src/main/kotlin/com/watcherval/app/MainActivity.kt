package com.watcherval.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import androidx.wear.compose.material3.AppScaffold
import com.watcherval.app.data.WorkoutPreferencesRepository
import com.watcherval.app.model.TimerStatus
import com.watcherval.app.model.WorkoutConfig
import com.watcherval.app.service.IntervalTimerService
import com.watcherval.app.service.TimerStateHolder
import com.watcherval.app.ui.DurationPickerScreen
import com.watcherval.app.ui.SetsPickerScreen
import com.watcherval.app.ui.SetupScreen
import com.watcherval.app.ui.TimerScreen
import com.watcherval.app.ui.theme.WatchervalColors
import com.watcherval.app.ui.theme.WatchervalTheme
import kotlinx.coroutines.launch

private enum class SetupRoute {
    MAIN,
    EDIT_SET_1,
    EDIT_SET_2,
    EDIT_SETS,
}

class MainActivity : ComponentActivity() {

    private lateinit var repository: WorkoutPreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = WorkoutPreferencesRepository(applicationContext)

        setContent {
            val ambientModeManager = rememberAmbientModeManager()
            CompositionLocalProvider(LocalAmbientModeManager provides ambientModeManager) {
                WatchervalTheme {
                    AppScaffold {
                        WatchervalApp(repository = repository)
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchervalApp(repository: WorkoutPreferencesRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val savedConfig by repository.savedConfig.collectAsStateWithLifecycle(initialValue = WorkoutConfig())
    val timerSnapshot by TimerStateHolder.state.collectAsStateWithLifecycle()

    var setupRoute by rememberSaveable { mutableStateOf(SetupRoute.MAIN) }
    var pendingStartConfig by remember { mutableStateOf<WorkoutConfig?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        val toStart = pendingStartConfig
        pendingStartConfig = null
        if (toStart != null) {
            IntervalTimerService.start(context, toStart)
        }
    }

    fun startWorkout(config: WorkoutConfig) {
        scope.launch {
            repository.saveConfig(config)
        }
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED

        if (needsPermission) {
            pendingStartConfig = config
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            IntervalTimerService.start(context, config)
        }
    }

    if (timerSnapshot.status != TimerStatus.IDLE) {
        TimerScreen(
            snapshot = timerSnapshot,
            onPause = { IntervalTimerService.pause(context) },
            onResume = { IntervalTimerService.resume(context) },
            onRestart = { IntervalTimerService.restart(context) },
            onStop = {
                setupRoute = SetupRoute.MAIN
                IntervalTimerService.stop(context)
            },
        )
        return
    }

    when (setupRoute) {
        SetupRoute.MAIN -> {
            SetupScreen(
                config = savedConfig,
                onEditSet1 = { setupRoute = SetupRoute.EDIT_SET_1 },
                onEditSet2 = { setupRoute = SetupRoute.EDIT_SET_2 },
                onEditSets = { setupRoute = SetupRoute.EDIT_SETS },
                onStart = { startWorkout(savedConfig) },
            )
        }
        SetupRoute.EDIT_SET_1 -> {
            DurationPickerScreen(
                title = stringResource(R.string.label_set_1),
                initialSeconds = savedConfig.set1Seconds,
                accentColor = WatchervalColors.set1Ring,
                allowZero = false,
                onConfirm = { seconds ->
                    scope.launch {
                        repository.saveConfig(savedConfig.copy(set1Seconds = seconds))
                    }
                    setupRoute = SetupRoute.MAIN
                },
                onCancel = { setupRoute = SetupRoute.MAIN },
            )
        }
        SetupRoute.EDIT_SET_2 -> {
            DurationPickerScreen(
                title = stringResource(R.string.label_set_2),
                initialSeconds = savedConfig.set2Seconds,
                accentColor = WatchervalColors.set2Ring,
                allowZero = true,
                onConfirm = { seconds ->
                    scope.launch {
                        repository.saveConfig(savedConfig.copy(set2Seconds = seconds))
                    }
                    setupRoute = SetupRoute.MAIN
                },
                onCancel = { setupRoute = SetupRoute.MAIN },
            )
        }
        SetupRoute.EDIT_SETS -> {
            SetsPickerScreen(
                initialSets = savedConfig.totalSets,
                cycleDurationSeconds = savedConfig.set1Seconds + savedConfig.set2Seconds,
                accentColor = WatchervalColors.outerRing,
                onConfirm = { sets ->
                    scope.launch {
                        repository.saveConfig(savedConfig.copy(totalSets = sets))
                    }
                    setupRoute = SetupRoute.MAIN
                },
                onCancel = { setupRoute = SetupRoute.MAIN },
            )
        }
    }
}
