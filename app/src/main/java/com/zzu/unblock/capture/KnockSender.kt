package com.zzu.unblock.capture

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log

/**
 * Sends the Knock text through the reply action that the messaging app put on its own
 * notification: the same action the user would use from the notification shade.
 */
object KnockSender {

    private const val TAG = "Unblock"

    /** @return true when the messaging app accepted the reply. */
    fun send(context: Context, notification: Notification, text: String): Boolean {
        val action = replyAction(notification) ?: return false
        val inputs = action.remoteInputs ?: return false
        val results = Bundle().apply {
            inputs.filter { it.allowFreeFormInput }.forEach { putCharSequence(it.resultKey, text) }
        }
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, results)
        return try {
            action.actionIntent.send(context, 0, intent)
            true
        } catch (e: PendingIntent.CanceledException) {
            Log.d(TAG, "auto-reply not sent: ${e.message}")
            false
        }
    }

    fun canReply(notification: Notification): Boolean = replyAction(notification) != null

    private fun replyAction(notification: Notification): Notification.Action? {
        val candidates = notification.actions.orEmpty().filter { action ->
            action.actionIntent != null &&
                action.remoteInputs.orEmpty().any { it.allowFreeFormInput }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            candidates.firstOrNull {
                it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY
            }?.let { return it }
        }
        return candidates.firstOrNull()
    }
}
