package com.zzu.unblock.data

/**
 * One captured notification. This class is the contract between all five modules —
 * do not rename fields without telling the whole team (see TEAM_PLAN.md §4).
 *
 * Owner: Siam (M1)
 */
data class HeldNotification(
    val id: Long = 0,
    val packageName: String,
    val appLabel: String = "",
    val title: String = "",
    val body: String = "",
    val postedAt: Long = 0L,
    val isUrgent: Boolean = false,
    val isHeld: Boolean = true,
    val sessionId: Long = -1L,
    /** Why the engine decided this way, e.g. "keyword: urgent". Stored so the digest can explain. */
    val reason: String? = null,
    /** StatusBarNotification key — lets us cancel or replace the reposted urgent notification. */
    val notifKey: String? = null,
    /** When the user opened it in the digest, 0 = never. Feeds Suggestions and Promises. */
    val openedAt: Long = 0L,
    /** Swept out of the digest; kept for seven days so a habit can be noticed. */
    val dismissed: Boolean = false
)
