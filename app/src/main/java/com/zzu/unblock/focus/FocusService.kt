package com.zzu.unblock.focus

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.zzu.unblock.R
import com.zzu.unblock.data.FocusSessionState
import com.zzu.unblock.data.UnblockDbHelper
import com.zzu.unblock.logic.FocusRecap
import com.zzu.unblock.logic.Promises
import java.util.Locale

/**
 * The focus session. Runs in the foreground so the timer survives the user leaving the app.
 *
 * Owner: Fahim (M2). Tasks T2.2, T2.3, T2.4.
 *
 * Behaviour:
 *  - exactly one database row is opened when a session starts and closed when it ends;
 *  - the ongoing notification is refreshed every second with the countdown and held count;
 *  - a second start while a session is running resumes the existing session instead of creating
 *    a duplicate;
 *  - START_STICKY + [FocusSessionState] let the service recover after the process is recreated;
 *  - swiping the task away finishes the session instead of leaving an orphan timer.
 */
class FocusService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var sessionId: Long = -1L
    private var startedAt: Long = 0L
    private var plannedMinutes: Int = DEFAULT_MINUTES
    private var ticking = false

    private val tick = object : Runnable {
        override fun run() {
            if (!ticking) return
            val snapshot = FocusSessionState.snapshot(this@FocusService)
            if (!snapshot.isRunning || snapshot.sessionId != sessionId) {
                ticking = false
                stopSelf()
                return
            }

            val remaining = snapshot.remainingMs()
            if (remaining <= 0L) {
                finishSession(completed = true)
                return
            }

            val counts = notificationCounts()
            getSystemService(NotificationManager::class.java).notify(
                NOTIF_ID,
                buildNotification(remaining, counts.first, counts.second)
            )
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val requested = intent.getIntExtra(EXTRA_PLANNED_MINUTES, DEFAULT_MINUTES)
                    .coerceIn(MIN_MINUTES, MAX_MINUTES)
                startOrResume(requested)
            }

            ACTION_STOP -> finishSession(completed = false)

            else -> {
                // Android recreated the service with a null intent after killing the process.
                if (!restoreRunningSession()) {
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        // "Stop when the app is swiped away" from the plan's edge cases: close the row cleanly,
        // rather than leaving a session that can never be stopped from the UI.
        finishSession(completed = false)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        ticking = false
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    private fun startOrResume(requestedMinutes: Int) {
        val existing = FocusSessionState.snapshot(this)
        if (existing.isRunning) {
            if (existing.remainingMs() > 0L) {
                sessionId = existing.sessionId
                startedAt = existing.startedAt
                plannedMinutes = existing.plannedMinutes
                publishRunning()
                return
            }
            // The clock ran out while the app was not running. Close the old row first,
            // but do not stop the service before the new session has been started.
            finishSession(completed = true, stopService = false)
        }

        val db = UnblockDbHelper(this)
        startedAt = System.currentTimeMillis()
        plannedMinutes = requestedMinutes
        sessionId = db.startSession(startedAt = startedAt, plannedMinutes = plannedMinutes)
        FocusSessionState.markRunning(this, sessionId, startedAt, plannedMinutes)
        publishRunning()
    }

    private fun restoreRunningSession(): Boolean {
        val snapshot = FocusSessionState.snapshot(this)
        if (!snapshot.isRunning) return false

        if (snapshot.remainingMs() <= 0L) {
            sessionId = snapshot.sessionId
            startedAt = snapshot.startedAt
            plannedMinutes = snapshot.plannedMinutes
            finishSession(completed = true)
            return false
        }

        sessionId = snapshot.sessionId
        startedAt = snapshot.startedAt
        plannedMinutes = snapshot.plannedMinutes
        publishRunning()
        return true
    }

    private fun publishRunning() {
        val counts = notificationCounts()
        val remaining = FocusSessionState.snapshot(this).remainingMs()
        // startForeground must be called quickly after startForegroundService().
        startForeground(NOTIF_ID, buildNotification(remaining, counts.first, counts.second))
        ticking = true
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, TICK_MS)
    }

    private fun finishSession(completed: Boolean, stopService: Boolean = true) {
        ticking = false
        handler.removeCallbacks(tick)

        // The stop action may recreate the process (notification action / task swipe).
        // Recover the ids before closing the row, otherwise the DB would keep it open forever.
        if (sessionId <= 0L) {
            val snapshot = FocusSessionState.snapshot(this)
            if (snapshot.isRunning) {
                sessionId = snapshot.sessionId
                startedAt = snapshot.startedAt
                plannedMinutes = snapshot.plannedMinutes
            }
        }

        if (sessionId > 0L) {
            val db = UnblockDbHelper(this)
            val rows = db.notificationsForSession(sessionId)
            val held = rows.count { it.isHeld }
            val passed = rows.count { !it.isHeld }
            // A session recovered hours later still ended when its timer did, not now;
            // otherwise the average session length in Statistics would be wrong.
            val endedAt = System.currentTimeMillis()
                .coerceAtMost(startedAt + plannedMinutes * 60_000L)
            db.endSession(
                sessionId = sessionId,
                endedAt = endedAt,
                held = held,
                passed = passed
            )
            FocusSessionState.markFinished(this, sessionId, endedAt, held, passed)

            // Stopping by hand happens on the screen, which shows the result itself.
            if (completed && stopService) {
                val quiet = FocusRecap.longestQuietMs(
                    startedAt, endedAt, rows.filter { !it.isHeld }.map { it.postedAt }
                )
                val waiting = Promises.open(db.history().filter { it.sessionId == sessionId }).size
                RecapPoster.post(this, held, passed, FocusRecap.minutesText(quiet), waiting)
            }
        }

        if (stopService) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun notificationCounts(): Pair<Int, Int> {
        if (sessionId <= 0L) return 0 to 0
        val rows = UnblockDbHelper(this).notificationsForSession(sessionId)
        return rows.count { it.isHeld } to rows.count { !it.isHeld }
    }

    private fun buildNotification(remainingMs: Long, held: Int, passed: Int) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(
                getString(R.string.focus_notification_title, formatRemaining(remainingMs))
            )
            .setContentText(getString(R.string.focus_notification_text, held, passed))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(
                        "$plannedMinutes-minute session. Notifications wait quietly until it ends."
                    )
            )
            .setSubText("Unblock is watching")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(openAppIntent())
            .addAction(R.drawable.ic_bell_off, getString(R.string.focus_stop), stopSessionIntent())
            .build()

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, FocusActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun stopSessionIntent(): PendingIntent = PendingIntent.getService(
        this,
        1,
        Intent(this, FocusService::class.java).setAction(ACTION_STOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.focus_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.focus_channel_desc)
            setSound(null, null)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "unblock_focus"
        const val NOTIF_ID = 1001
        const val ACTION_START = "com.zzu.unblock.START_FOCUS"
        const val ACTION_STOP = "com.zzu.unblock.STOP_FOCUS"
        const val EXTRA_PLANNED_MINUTES = "EXTRA_PLANNED_MINUTES"
        const val DEFAULT_MINUTES = 25
        const val MIN_MINUTES = 1
        const val MAX_MINUTES = 24 * 60
        private const val TICK_MS = 1_000L

        fun formatRemaining(remainingMs: Long): String {
            val totalSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1_000L
            return String.format(
                Locale.US,
                "%02d:%02d",
                totalSeconds / 60L,
                totalSeconds % 60L
            )
        }
    }
}
