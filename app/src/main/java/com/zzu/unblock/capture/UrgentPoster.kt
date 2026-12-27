package com.zzu.unblock.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.zzu.unblock.MainActivity
import com.zzu.unblock.R

/**
 * The other half of the promise: a **held** message waits quietly, but an **urgent** one is
 * handed back to the user straight away — on its own high-importance channel, with sound.
 *
 * Owner: NK (M4, task T4.3).
 *
 * Why a separate channel and not [com.zzu.unblock.focus.FocusService.CHANNEL_ID]:
 * that one is the ongoing low-importance session timer. If urgent messages used it, either the
 * timer would start interrupting the user with sound, or the urgent message would arrive silently
 * — both defeat the point. So: one silent channel for the timer, one loud channel for urgency.
 *
 * Called from [NotificationCollector] only when UrgencyEngine already decided `urgent = true`.
 */
object UrgentPoster {

    const val CHANNEL_ID = "unblock_urgent"
    private const val TAG = "Unblock"

    /** Idempotent: creating an existing channel is a no-op, so callers need no bookkeeping. */
    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_urgent),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_urgent_desc)
            enableVibration(true)
            setShowBadge(true)
        }
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    /**
     * Reposts a captured notification so it actually reaches the screen.
     *
     * @param id      a stable id per original notification, so two different messages never
     *                overwrite each other (the platform reuses the same id for the same post)
     * @param reason  the engine's reason string, kept as a short sub-text — it is what makes the
     *                demo believable: the phone says *why* it interrupted you
     * @param openOriginal  what a tap on the original did; reused so a tap still opens the chat
     * @return true when the notification was handed to the system, false when it was not — the
     *         collector then leaves the original alone, so an urgent message is never lost
     */
    fun post(
        context: Context,
        id: Int,
        appLabel: String,
        title: String,
        body: String,
        reason: String,
        openOriginal: PendingIntent? = null
    ): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) {
            // Permission revoked (API 33+). The row is already stored as passed-through,
            // so the digest still shows the truth; we just cannot interrupt.
            Log.d(TAG, "urgent not reposted: notifications disabled for the app")
            return false
        }
        ensureChannel(context)

        val open = openOriginal ?: PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(title.ifBlank { appLabel })
            .setContentText(body.ifBlank { title })
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.ifBlank { title }))
            .setSubText(shortReason(reason))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()

        return try {
            manager.notify(URGENT_ID_BASE + id, notification)
            true
        } catch (e: SecurityException) {
            Log.d(TAG, "urgent not reposted: ${e.message}")
            false
        }
    }

    /**
     * The engine's reason strings are written for the log and the report ("same sender repeated
     * 3x with reason: keyword: urgent"). A notification sub-text gets one short line, so it is
     * translated here instead of being truncated mid-word by the system.
     */
    private fun shortReason(reason: String): String = when {
        reason.startsWith("keyword") -> "Urgent · keyword"
        reason.contains("repeated") -> "Urgent · same sender 3×"
        reason.contains("allow-list") -> "Allowed app"
        reason.startsWith("person") -> "Always passes"
        reason.contains("people mention") -> "Several people, one topic"
        else -> "Urgent"
    }

    /** Keeps our ids away from FocusService's ongoing-session id. */
    private const val URGENT_ID_BASE = 100_000
}
