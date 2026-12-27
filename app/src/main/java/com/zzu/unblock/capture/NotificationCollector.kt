package com.zzu.unblock.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import com.zzu.unblock.data.FocusSessionState
import com.zzu.unblock.data.HeldNotification
import com.zzu.unblock.data.UnblockDbHelper
import com.zzu.unblock.logic.CrowdSignal
import com.zzu.unblock.logic.Knock
import com.zzu.unblock.logic.People
import com.zzu.unblock.logic.QuietHours
import com.zzu.unblock.logic.UrgencyEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Captures every notification the phone receives and stores it while a focus session is active.
 *
 * Owner: Siam (M1). Tasks T1.2, T1.4.
 *
 * T1.2 (done): group summaries, media notifications and messaging styles are filtered so one real
 *               message becomes one row instead of three.
 * T1.4 (done): app labels are cached in memory instead of resolved on every notification.
 * T4.3 (NK, done): when decision.urgent is true the message is reposted through [UrgentPoster]
 *                   on the unblock_urgent channel with sound, and stored with isHeld = false.
 * M2 (Fahim, done): outside a focus session the phone behaves normally, so nothing is stored —
 *                   unless the user's quiet hours are running, which hold in the same way.
 * v1.8 fix: a listener only *sees* a notification, it does not stop it. A held notification is
 *           therefore cancelled here, after its row is safely stored; before this fix it was
 *           copied to the digest but still stayed in the shade.
 */
class NotificationCollector : NotificationListenerService() {

    private val labelCache = mutableMapOf<String, String>()

    /** Groups that had a child removed, so their "3 new messages" summary can go with them. */
    private val clearedGroups = mutableSetOf<String>()

    /** Newest message already handled per conversation, so an update is not counted twice. */
    private val lastHandled = mutableMapOf<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        if (posted.packageName == packageName) return          // never capture ourselves

        val n = posted.notification ?: return

        // T1.4 (NK, 2 Dec): the digest must show people, not the system talking to itself.
        if (posted.packageName in IGNORED_PACKAGES) return
        if (posted.isOngoing) return                                    // foreground services
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) {          // "3 new messages"
            clearOrphanSummary(posted.groupKey)
            return
        }
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        // Media/progress/system cards are not interruptions the user wants digested.
        if (n.category in IGNORED_CATEGORIES) return

        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (
            n.extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            )?.toString().orEmpty().take(200)
        if (title.isBlank() && body.isBlank()) return

        val postedAt = posted.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        val label = labelCache.getOrPut(posted.packageName) {
            runCatching {
                val pm = packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(posted.packageName, 0)).toString()
            }.getOrDefault(posted.packageName)
        }

        // M2 integration: notifications are held during a focus session or inside the user's
        // quiet hours. At any other time the phone behaves normally, so there is nothing to
        // digest (and storing them would inflate the stats with system noise).
        val db = UnblockDbHelper(this)
        val sessionId = FocusSessionState.activeSessionId(this)
        val quietHours = db.rules(UnblockDbHelper.RULE_QUIET_HOURS).firstOrNull()
        val quietNow = QuietHours.isActive(quietHours, postedAt)
        if (sessionId <= 0L && !quietNow) {
            clearedGroups.clear()
            return
        }

        // A messaging app posts the conversation again after a reply (ours or the user's) and
        // sometimes just to refresh it. Neither is a new message.
        val newest = NotificationCompat.MessagingStyle
            .extractMessagingStyleFromNotification(n)?.messages?.lastOrNull()
        if (newest != null &&
            (newest.person == null || newest.timestamp <= (lastHandled[posted.key] ?: 0L))
        ) {
            cancelNotification(posted.key)
            return
        }

        val history = db.recentFromSender(
            title, System.currentTimeMillis() - UrgencyEngine.REPEAT_WINDOW_MS
        )
        val allowed = db.rules(UnblockDbHelper.RULE_ALLOWED_APP).contains(posted.packageName)
        // The focus service + report count exactly the rows of this session, and the digest's
        // "This session" filter uses the same id.
        val customKeywords = db.rules(UnblockDbHelper.RULE_KEYWORD)

        val realBody = if (Knock.isAutoReply(body)) "" else body
        // Only a chat message can complete a crowd: three shops with a "discount" are not one.
        val isChat = newest != null || n.category == Notification.CATEGORY_MESSAGE ||
            KnockSender.canReply(n) || posted.packageName in CHAT_PACKAGES
        val crowdWord = if (isChat && db.rules(UnblockDbHelper.RULE_CROWD_OFF).isEmpty()) {
            CrowdSignal.find(
                title, realBody, postedAt,
                db.notificationsBetween(postedAt - CrowdSignal.WINDOW_MS, postedAt)
            )
        } else {
            null
        }
        val personWaits = People.matches(db.rules(UnblockDbHelper.RULE_PERSON_WAIT), title)
        val decision = UrgencyEngine.decide(
            title = title,
            // Another phone's auto-reply contains the word URGENT without meaning it.
            body = realBody,
            postedAt = postedAt,
            senderHistory = history,
            extraKeywords = customKeywords,
            isAppAllowed = allowed,
            isQuietHours = quietNow,
            personPasses = People.matches(db.rules(UnblockDbHelper.RULE_PERSON_PASS), title),
            personWaits = personWaits,
            crowdWord = crowdWord
        )

        val told = knock(db, posted, title, body, sessionId, !decision.urgent, personWaits)
        val reason = if (told) "${decision.reason} · ${Knock.MARKER}" else decision.reason

        val rowId = db.insertNotification(
            HeldNotification(
                packageName = posted.packageName,
                appLabel = label,
                title = title,
                body = body,
                postedAt = postedAt,
                isUrgent = decision.urgent,
                isHeld = !decision.urgent,
                sessionId = sessionId,
                reason = reason,
                notifKey = posted.key
            )
        )
        // T4.3: held means silence; urgent means the user gets it now, with sound.
        val handled = if (decision.urgent) {
            UrgentPoster.post(
                context = this,
                id = 31 * posted.packageName.hashCode() + posted.id,
                appLabel = label,
                title = title,
                body = body,
                reason = decision.reason,
                openOriginal = n.contentIntent
            )
        } else {
            rowId > 0L
        }
        // Remove the original only when nothing can be lost: a held message must already be in
        // the database, an urgent one must already have been reposted.
        if (handled) {
            newest?.let { lastHandled[posted.key] = it.timestamp }
            posted.groupKey?.let { clearedGroups += it }
            cancelNotification(posted.key)
        }
        Log.d(TAG, "captured ${posted.packageName} urgent=${decision.urgent} ($reason)")
    }

    /** Tells the sender once per session how to get through. Off until the user turns it on. */
    private fun knock(
        db: UnblockDbHelper,
        posted: StatusBarNotification,
        title: String,
        body: String,
        sessionId: Long,
        held: Boolean,
        personWaits: Boolean
    ): Boolean {
        val n = posted.notification
        val isGroup = n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) ||
            n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null
        val alreadyTold = sessionId > 0L && db.notificationsForSession(sessionId).any {
            it.packageName == posted.packageName &&
                People.matches(listOf(it.title), title) &&
                it.reason.orEmpty().contains(Knock.MARKER)
        }
        val reply = Knock.shouldReply(
            enabled = db.rules(UnblockDbHelper.RULE_KNOCK).isNotEmpty(),
            inSession = sessionId > 0L,
            held = held,
            isGroup = isGroup,
            alwaysWaits = personWaits,
            alreadyTold = alreadyTold,
            sender = title,
            body = body
        )
        if (!reply) return false
        val until = SimpleDateFormat("HH:mm", Locale.getDefault())
            .format(Date(FocusSessionState.snapshot(this).plannedEndAt))
        return KnockSender.send(this, n, Knock.text(until))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        // The row stays, so the digest proves what was silenced.
        clearOrphanSummary(sbn?.groupKey)
    }

    /**
     * Messaging apps post one summary per group next to the real messages. Once every message
     * of a group we touched is gone, the summary would sit alone in the shade: remove it too.
     */
    private fun clearOrphanSummary(groupKey: String?) {
        if (groupKey == null || groupKey !in clearedGroups) return
        val group = runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { it.groupKey == groupKey }
        val (summaries, messages) = group.partition {
            it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        }
        if (messages.isEmpty()) summaries.forEach { cancelNotification(it.key) }
    }

    companion object {
        private const val TAG = "Unblock"

        /** Apps whose notifications are the phone talking to itself, not people. */
        private val IGNORED_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.google.android.apps.wellbeing",
            "com.google.android.gms",
        )

        /** Chat apps whose notifications may not say that they are messages. */
        private val CHAT_PACKAGES = setOf("com.tencent.mm", "com.tencent.mobileqq")

        private val IGNORED_CATEGORIES = setOf(
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_PROGRESS,
            // Held now means removed, so a ringing call or alarm must never be touched.
            Notification.CATEGORY_CALL,
            Notification.CATEGORY_ALARM
        )
    }
}
