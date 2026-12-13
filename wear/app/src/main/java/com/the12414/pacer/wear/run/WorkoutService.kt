package com.the12414.pacer.wear.run

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.the12414.pacer.wear.MainActivity
import com.the12414.pacer.wear.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps the process (and CPU) alive for the length of a workout so the
 * Handler-scheduled cues fire on time with the screen off, and shows the
 * workout as an Ongoing Activity (watch face icon / recents) so a tap or
 * wrist raise brings you straight back to it.
 */
class WorkoutService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var stopJob: Job? = null
    private var shownKey: String? = null
    private var inForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_workout), NotificationManager.IMPORTANCE_LOW)
        )
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Pacer:workout")
            .apply { acquire(4 * 60 * 60 * 1000L) }

        scope.launch {
            Workout.state.collect { s ->
                when (s.phase) {
                    Phase.IDLE -> if (inForeground) stopSelfNow()
                    Phase.FINISHED -> {
                        update(s)
                        if (stopJob == null) stopJob = scope.launch {
                            delay(8_000)          // let "Pace complete" finish speaking
                            if (Workout.state.value.phase != Phase.RUNNING) stopSelfNow()
                        }
                    }
                    Phase.RUNNING -> { stopJob?.cancel(); stopJob = null; update(s) }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val s = Workout.state.value
        startForeground(NOTIF_ID, buildNotification(s), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        inForeground = true
        if (s.phase == Phase.IDLE) stopSelfNow()
        return START_NOT_STICKY
    }

    private fun update(s: RunState) {
        val key = "${s.phase}|${s.index}|${s.segStart}|${s.paused}"
        if (key == shownKey) return
        shownKey = key
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(s))
    }

    private fun buildNotification(s: RunState): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val live = Workout.live(s)
        val stepName = when {
            s.phase == Phase.FINISHED -> "Complete"
            s.paused -> "Paused · ${live.segment?.name ?: ""}"
            else -> live.segment?.name ?: ""
        }
        val title = s.pace?.name ?: "Pacer"
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pacer)
            .setContentTitle(title)
            .setContentText(stepName)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        val status = Status.Builder().apply {
            val seg = live.segment
            if (s.phase == Phase.RUNNING && !s.paused && seg != null && !seg.isManual) {
                // Counts down to the end of the current step (elapsedRealtime timebase).
                val endAt = Workout.now() + live.remainingMs
                addTemplate("#name# #time#")
                addPart("name", Status.TextPart(stepName))
                addPart("time", Status.TimerPart(endAt))
            } else {
                addTemplate("#name#")
                addPart("name", Status.TextPart(stepName))
            }
        }.build()

        OngoingActivity.Builder(applicationContext, NOTIF_ID, builder)
            .setStaticIcon(R.drawable.ic_stat_pacer)
            .setTouchIntent(open)
            .setStatus(status)
            .build()
            .apply(applicationContext)

        return builder.build()
    }

    private fun stopSelfNow() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "workout"
        private const val NOTIF_ID = 42
    }
}
