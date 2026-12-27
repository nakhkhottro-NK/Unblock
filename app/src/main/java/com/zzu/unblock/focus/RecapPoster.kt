package com.zzu.unblock.focus

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.zzu.unblock.R
import com.zzu.unblock.digest.DigestActivity

/** One notification when the timer runs out: what waited, and how long the quiet lasted. */
object RecapPoster {

    private const val CHANNEL_ID = "unblock_recap"
    private const val NOTIF_ID = 1002

    fun post(context: Context, held: Int, passed: Int, quietText: String, promises: Int) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.recap_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val open = PendingIntent.getActivity(
            context, 2,
            Intent(context, DigestActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = context.getString(R.string.recap_text, held, passed, quietText) +
            if (promises == 0) "" else " " + context.resources
                .getQuantityString(R.plurals.recap_promises, promises, promises)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(context.getString(R.string.recap_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            manager.notify(NOTIF_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call: the digest still has it all.
        }
    }
}
