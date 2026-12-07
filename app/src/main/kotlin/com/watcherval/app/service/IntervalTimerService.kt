package com.watcherval.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.watcherval.app.MainActivity
import com.watcherval.app.R
import com.watcherval.app.alert.WorkoutAlertPlayer
import com.watcherval.app.model.EvaluatedTimerState
import com.watcherval.app.model.IntervalPhase
import com.watcherval.app.model.IntervalTimerEngine
import com.watcherval.app.model.TimerSnapshot
import com.watcherval.app.model.TimerStatus
import com.watcherval.app.model.WorkoutConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Foreground service that owns the active workout timer, wake lock, Wear OS Ongoing Activity,
 * and interval/completion audio+haptic cues when the watch screen dims or turns off.
 */
class IntervalTimerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var alertPlayer: WorkoutAlertPlayer
    private var wakeLock: PowerManager.WakeLock? = null
    private var watcherJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        alertPlayer = WorkoutAlertPlayer(this)
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val config = WorkoutConfig(
                    set1Seconds = intent.getIntExtra(EXTRA_SET_1_SECONDS, WorkoutConfig.DEFAULT_SET_1_SECONDS),
                    set2Seconds = intent.getIntExtra(EXTRA_SET_2_SECONDS, WorkoutConfig.DEFAULT_SET_2_SECONDS),
                    totalSets = intent.getIntExtra(EXTRA_TOTAL_SETS, WorkoutConfig.DEFAULT_TOTAL_SETS),
                )
                if (config.isValid) {
                    startNewWorkout(config)
                }
            }
            ACTION_PAUSE -> pauseWorkout()
            ACTION_RESUME -> resumeWorkout()
            ACTION_RESTART -> {
                val currentConfig = TimerStateHolder.state.value.config
                if (currentConfig.isValid) {
                    startNewWorkout(currentConfig)
                }
            }
            ACTION_STOP -> stopWorkout()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        watcherJob?.cancel()
        releaseWakeLock()
        alertPlayer.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startNewWorkout(config: WorkoutConfig) {
        val now = SystemClock.elapsedRealtime()
        val snapshot = TimerSnapshot(
            config = config,
            status = TimerStatus.RUNNING,
            accumulatedElapsedMs = 0L,
            runningSinceElapsedRealtimeMs = now,
        )
        TimerStateHolder.update(snapshot)
        startOrUpdateForeground(snapshot, now)
        acquireWakeLock(config.totalWorkoutDurationMs)
        startBoundaryWatcher()
    }

    private fun pauseWorkout() {
        val current = TimerStateHolder.state.value
        if (current.status != TimerStatus.RUNNING) return

        val now = SystemClock.elapsedRealtime()
        val elapsed = current.currentElapsedMs(now)
        val paused = current.copy(
            status = TimerStatus.PAUSED,
            accumulatedElapsedMs = elapsed,
            runningSinceElapsedRealtimeMs = null,
        )
        TimerStateHolder.update(paused)
        watcherJob?.cancel()
        releaseWakeLock()
        val evaluated = IntervalTimerEngine.evaluate(paused.config, elapsed)
        updatePausedNotification(evaluated, paused.config.totalSets)
    }

    private fun resumeWorkout() {
        val current = TimerStateHolder.state.value
        if (current.status != TimerStatus.PAUSED) return

        val now = SystemClock.elapsedRealtime()
        val resumed = current.copy(
            status = TimerStatus.RUNNING,
            runningSinceElapsedRealtimeMs = now,
        )
        TimerStateHolder.update(resumed)
        val remainingTotalMs = (resumed.config.totalWorkoutDurationMs - resumed.accumulatedElapsedMs).coerceAtLeast(0L)
        acquireWakeLock(remainingTotalMs)
        startOrUpdateForeground(resumed, now)
        startBoundaryWatcher()
    }

    private fun stopWorkout() {
        watcherJob?.cancel()
        releaseWakeLock()
        val current = TimerStateHolder.state.value
        TimerStateHolder.update(
            TimerSnapshot(
                config = current.config,
                status = TimerStatus.IDLE,
                accumulatedElapsedMs = 0L,
                runningSinceElapsedRealtimeMs = null,
            )
        )
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startBoundaryWatcher() {
        watcherJob?.cancel()
        watcherJob = serviceScope.launch {
            val initialSnapshot = TimerStateHolder.state.value
            if (initialSnapshot.status != TimerStatus.RUNNING) return@launch

            val initialEval = IntervalTimerEngine.evaluate(
                initialSnapshot.config,
                initialSnapshot.currentElapsedMs(SystemClock.elapsedRealtime()),
            )
            var lastTransitionCount = initialEval.transitionCount

            while (true) {
                val snapshot = TimerStateHolder.state.value
                if (snapshot.status != TimerStatus.RUNNING) break

                val now = SystemClock.elapsedRealtime()
                val elapsed = snapshot.currentElapsedMs(now)
                val evaluated = IntervalTimerEngine.evaluate(snapshot.config, elapsed)

                if (evaluated.transitionCount > lastTransitionCount) {
                    lastTransitionCount = evaluated.transitionCount
                    if (evaluated.isCompleted) {
                        onWorkoutCompleted(snapshot)
                        break
                    } else {
                        var stillRunning = false
                        TimerStateHolder.update { current ->
                            if (current.status == TimerStatus.RUNNING) {
                                stillRunning = true
                                current.copy(
                                    transitionCount = evaluated.transitionCount,
                                    lastTransitionElapsedRealtimeMs = now,
                                )
                            } else {
                                stillRunning = false
                                current
                            }
                        }
                        if (stillRunning) {
                            alertPlayer.playIntervalAlert()
                            updateRunningNotification(evaluated, snapshot.config.totalSets, now)
                        }
                    }
                }

                val nextBoundary = evaluated.nextBoundaryElapsedMs
                if (nextBoundary == null) {
                    onWorkoutCompleted(snapshot)
                    break
                }

                val remainingToBoundaryMs = (nextBoundary - elapsed).coerceAtLeast(1L)
                delay(remainingToBoundaryMs.coerceAtMost(500L))
            }
        }
    }

    private suspend fun onWorkoutCompleted(snapshot: TimerSnapshot) {
        val transitionsPerCycle = if (snapshot.config.hasSet2) 2 else 1
        TimerStateHolder.update(
            snapshot.copy(
                status = TimerStatus.COMPLETED,
                accumulatedElapsedMs = snapshot.config.totalWorkoutDurationMs,
                runningSinceElapsedRealtimeMs = null,
                transitionCount = snapshot.config.totalSets * transitionsPerCycle,
                lastTransitionElapsedRealtimeMs = SystemClock.elapsedRealtime(),
            )
        )
        alertPlayer.playWorkoutCompleteAlertAndWait()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startOrUpdateForeground(snapshot: TimerSnapshot, nowElapsedRealtimeMs: Long) {
        val evaluated = IntervalTimerEngine.evaluate(
            snapshot.config,
            snapshot.currentElapsedMs(nowElapsedRealtimeMs),
        )
        val intervalEndRealtime = nowElapsedRealtimeMs + evaluated.intervalRemainingMs
        val notification = buildForegroundNotification(
            contentText = formatStatusText(evaluated.currentPhase, evaluated.currentSetIndex, snapshot.config.totalSets),
            ongoingStatus = buildRunningOngoingStatus(evaluated.currentPhase, intervalEndRealtime),
        )
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
    }

    private fun updateRunningNotification(
        evaluated: EvaluatedTimerState,
        totalSets: Int,
        nowElapsedRealtimeMs: Long,
    ) {
        val intervalEndRealtime = nowElapsedRealtimeMs + evaluated.intervalRemainingMs
        val notification = buildForegroundNotification(
            contentText = formatStatusText(evaluated.currentPhase, evaluated.currentSetIndex, totalSets),
            ongoingStatus = buildRunningOngoingStatus(evaluated.currentPhase, intervalEndRealtime),
        )
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
    }

    private fun updatePausedNotification(
        evaluated: EvaluatedTimerState,
        totalSets: Int,
    ) {
        val pausedLabel = getString(R.string.status_paused)
        val pausedStatus = Status.Builder()
            .addTemplate("#state#")
            .addPart("state", Status.TextPart(pausedLabel))
            .build()
        val statusText = formatStatusText(evaluated.currentPhase, evaluated.currentSetIndex, totalSets)
        val notification = buildForegroundNotification(
            contentText = "$pausedLabel • $statusText",
            ongoingStatus = pausedStatus,
        )
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
    }

    private fun buildForegroundNotification(
        contentText: String,
        ongoingStatus: Status,
    ): Notification {
        val pendingIntent = createMainActivityPendingIntent()
        val notificationBuilder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_timer_ongoing)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)

        val ongoing = OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, notificationBuilder)
            .setStaticIcon(R.drawable.ic_timer_ongoing)
            .setTouchIntent(pendingIntent)
            .setStatus(ongoingStatus)
            .build()

        ongoing.apply(applicationContext)
        return notificationBuilder.build()
    }

    private fun buildRunningOngoingStatus(phase: IntervalPhase, intervalEndElapsedRealtimeMs: Long): Status {
        val label = when (phase) {
            IntervalPhase.SET_1 -> getString(R.string.label_set_1)
            IntervalPhase.SET_2 -> getString(R.string.label_set_2)
        }
        return Status.Builder()
            .addTemplate("#phase# #time#")
            .addPart("phase", Status.TextPart(label))
            .addPart("time", Status.TimerPart(intervalEndElapsedRealtimeMs))
            .build()
    }

    private fun formatStatusText(phase: IntervalPhase, setIndex: Int, totalSets: Int): String {
        val label = if (phase == IntervalPhase.SET_1) getString(R.string.label_set_1) else getString(R.string.label_set_2)
        return "$label • ${setIndex + 1}/$totalSets"
    }

    private fun createMainActivityPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock(remainingWorkoutMs: Long) {
        releaseWakeLock()
        val powerManager = getSystemService(PowerManager::class.java) ?: return
        val lock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG).apply {
            setReferenceCounted(false)
            acquire(remainingWorkoutMs + 60_000L)
        }
        wakeLock = lock
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    companion object {
        private const val CHANNEL_ID = "watcherval_active_timer"
        private const val NOTIFICATION_ID = 1001
        private const val WAKELOCK_TAG = "watcherval:timer_wakelock"

        private const val ACTION_START = "com.watcherval.app.action.START"
        private const val ACTION_PAUSE = "com.watcherval.app.action.PAUSE"
        private const val ACTION_RESUME = "com.watcherval.app.action.RESUME"
        private const val ACTION_RESTART = "com.watcherval.app.action.RESTART"
        private const val ACTION_STOP = "com.watcherval.app.action.STOP"

        private const val EXTRA_SET_1_SECONDS = "extra_set1_seconds"
        private const val EXTRA_SET_2_SECONDS = "extra_set2_seconds"
        private const val EXTRA_TOTAL_SETS = "extra_total_sets"

        fun start(context: Context, config: WorkoutConfig) {
            val intent = Intent(context, IntervalTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SET_1_SECONDS, config.set1Seconds)
                putExtra(EXTRA_SET_2_SECONDS, config.set2Seconds)
                putExtra(EXTRA_TOTAL_SETS, config.totalSets)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pause(context: Context) {
            val intent = Intent(context, IntervalTimerService::class.java).apply {
                action = ACTION_PAUSE
            }
            context.startService(intent)
        }

        fun resume(context: Context) {
            val intent = Intent(context, IntervalTimerService::class.java).apply {
                action = ACTION_RESUME
            }
            context.startService(intent)
        }

        fun restart(context: Context) {
            val intent = Intent(context, IntervalTimerService::class.java).apply {
                action = ACTION_RESTART
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, IntervalTimerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
