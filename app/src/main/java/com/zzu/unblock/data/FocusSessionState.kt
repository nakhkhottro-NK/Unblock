package com.zzu.unblock.data

import android.content.Context

/**
 * Small, process-safe record of the focus session that is currently running.
 *
 * The service is the only writer; the activity, the digest screen and the collector are readers.
 * Keeping this in SharedPreferences (instead of a static field) is what lets the timer and the
 * "session id" survive Android killing and recreating the process.
 *
 * Owner: Fahim (M2), but it lives in `data/` because capture and digest also read the active id.
 */
object FocusSessionState {

    private const val PREFS = "unblock_focus_state"
    private const val KEY_SESSION_ID = "session_id"
    private const val KEY_STARTED_AT = "started_at"
    private const val KEY_PLANNED_MINUTES = "planned_minutes"
    private const val KEY_ENDED_AT = "ended_at"
    private const val KEY_HELD = "last_held"
    private const val KEY_PASSED = "last_passed"

    data class Snapshot(
        val sessionId: Long = -1L,
        val startedAt: Long = 0L,
        val plannedMinutes: Int = 25,
        val endedAt: Long = 0L,
        val held: Int = 0,
        val passed: Int = 0
    ) {
        val isRunning: Boolean get() = sessionId > 0L && endedAt == 0L
        val hasSession: Boolean get() = sessionId > 0L
        val plannedEndAt: Long get() = startedAt + plannedMinutes * 60_000L

        fun remainingMs(now: Long = System.currentTimeMillis()): Long =
            (plannedEndAt - now).coerceAtLeast(0L)
    }

    fun snapshot(context: Context): Snapshot {
        val p = prefs(context)
        return Snapshot(
            sessionId = p.getLong(KEY_SESSION_ID, -1L),
            startedAt = p.getLong(KEY_STARTED_AT, 0L),
            plannedMinutes = p.getInt(KEY_PLANNED_MINUTES, 25),
            endedAt = p.getLong(KEY_ENDED_AT, 0L),
            held = p.getInt(KEY_HELD, 0),
            passed = p.getInt(KEY_PASSED, 0)
        )
    }

    /** The id the collector puts on every notification that arrives while a session is active. */
    fun activeSessionId(context: Context): Long {
        val s = snapshot(context)
        // A stale session (clock already past the planned end, service not yet recovered) must
        // not keep swallowing notifications. They belong to normal phone use, not the digest.
        return if (s.isRunning && s.remainingMs() > 0L) s.sessionId else -1L
    }

    /**
     * The session that the digest's "This session" filter should show.
     * While running it is the active session; after stopping it is the just-finished one.
     */
    fun lastSessionId(context: Context): Long = snapshot(context).sessionId

    fun markRunning(context: Context, sessionId: Long, startedAt: Long, plannedMinutes: Int) {
        prefs(context).edit()
            .putLong(KEY_SESSION_ID, sessionId)
            .putLong(KEY_STARTED_AT, startedAt)
            .putInt(KEY_PLANNED_MINUTES, plannedMinutes)
            .putLong(KEY_ENDED_AT, 0L)
            .putInt(KEY_HELD, 0)
            .putInt(KEY_PASSED, 0)
            .apply()
    }

    fun markFinished(
        context: Context,
        sessionId: Long,
        endedAt: Long,
        held: Int,
        passed: Int
    ) {
        prefs(context).edit()
            .putLong(KEY_SESSION_ID, sessionId)
            .putLong(KEY_ENDED_AT, endedAt)
            .putInt(KEY_HELD, held)
            .putInt(KEY_PASSED, passed)
            .apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
