package com.zzu.unblock.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * The database. Everything the five modules share goes through this class.
 *
 * Owner: Siam (M1, task T1.1)
 * Schema is frozen - see TEAM_PLAN.md section 4.
 *
 * T1.1 (Siam): clearOlderThan(cutoffMs) + 7-day cleanup in onOpen.
 */
class UnblockDbHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "unblock.db"
        const val DB_VERSION = 3

        // table names
        const val T_NOTIFICATION = "notification_event"
        const val T_SESSION = "focus_session"
        const val T_RULE = "rule"

        // rule types
        const val RULE_ALLOWED_APP = "allowed_app"
        const val RULE_KEYWORD = "keyword"
        const val RULE_QUIET_HOURS = "quiet_hours"
        const val RULE_PERSON_PASS = "person_pass"
        const val RULE_PERSON_WAIT = "person_wait"
        const val RULE_KNOCK = "knock"
        const val RULE_CROWD_OFF = "crowd_off"
        const val RULE_SUGGEST_NO = "suggest_no"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $T_NOTIFICATION (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                package_name TEXT NOT NULL,
                app_label TEXT,
                title TEXT,
                body TEXT,
                posted_at INTEGER NOT NULL,
                is_urgent INTEGER NOT NULL DEFAULT 0,
                is_held INTEGER NOT NULL DEFAULT 1,
                session_id INTEGER NOT NULL DEFAULT -1,
                reason TEXT,
                notif_key TEXT,
                opened_at INTEGER NOT NULL DEFAULT 0,
                dismissed INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $T_SESSION (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                started_at INTEGER NOT NULL,
                ended_at INTEGER,
                planned_minutes INTEGER NOT NULL DEFAULT 0,
                held_count INTEGER NOT NULL DEFAULT 0,
                passed_count INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $T_RULE (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                value TEXT,
                enabled INTEGER NOT NULL DEFAULT 1,
                UNIQUE(type, value)
            )
            """.trimIndent()
        )
    }

    /**
     * v1 -> v2, additive only, so a phone that already has data keeps it.
     * Added: notification_event.reason, notification_event.notif_key,
     *        focus_session.planned_minutes, and a unique rule per (type, value).
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE $T_NOTIFICATION ADD COLUMN reason TEXT")
            db.execSQL("ALTER TABLE $T_NOTIFICATION ADD COLUMN notif_key TEXT")
            db.execSQL("ALTER TABLE $T_SESSION ADD COLUMN planned_minutes INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_rule_type_value ON $T_RULE (type, value)")
        }
        // v2 -> v3, additive again: what the user did with a message in the digest.
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE $T_NOTIFICATION ADD COLUMN opened_at INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE $T_NOTIFICATION ADD COLUMN dismissed INTEGER NOT NULL DEFAULT 0")
        }
    }

    // ---------------------------------------------------------------- cleanup (T1.1, Siam)

    /** The digest keeps only 7 days. Older rows are removed once each time the DB opens. */
    private val keepMs = 7L * 24 * 60 * 60 * 1000

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) {
            val cutoff = System.currentTimeMillis() - keepMs
            db.delete(T_NOTIFICATION, "posted_at < ?", arrayOf(cutoff.toString()))
        }
    }

    /** Deletes notifications posted before [cutoffMs]. Returns how many rows were deleted. */
    fun clearOlderThan(cutoffMs: Long): Int =
        writableDatabase.delete(T_NOTIFICATION, "posted_at < ?", arrayOf(cutoffMs.toString()))

    // ---------------------------------------------------------------- notifications

    /** Called by the collector for every captured notification. Returns the new row id. */
    fun insertNotification(n: HeldNotification): Long {
        val values = ContentValues().apply {
            put("package_name", n.packageName)
            put("app_label", n.appLabel)
            put("title", n.title)
            put("body", n.body)
            put("posted_at", n.postedAt)
            put("is_urgent", if (n.isUrgent) 1 else 0)
            put("is_held", if (n.isHeld) 1 else 0)
            put("session_id", n.sessionId)
            put("reason", n.reason)
            put("notif_key", n.notifKey)
        }
        return writableDatabase.insert(T_NOTIFICATION, null, values)
    }

    /** Everything held during one session - used by the digest (M3) and the session summary (M2). */
    fun notificationsForSession(sessionId: Long): List<HeldNotification> =
        query("session_id = ?", arrayOf(sessionId.toString()))

    /** Everything between two timestamps - used by the digest "Today" filter and by stats (M5). */
    fun notificationsBetween(fromMs: Long, toMs: Long): List<HeldNotification> =
        query("posted_at BETWEEN ? AND ?", arrayOf(fromMs.toString(), toMs.toString()))

    fun recentFromSender(title: String, sinceMs: Long): List<HeldNotification> =
        query("title = ? AND posted_at >= ?", arrayOf(title, sinceMs.toString()))

    /** Hides the row everywhere except in [history]; the seven-day cleanup removes it for good. */
    fun dismissNotification(id: Long): Int = mark(id, "dismissed", 1L)

    fun markOpened(id: Long, at: Long = System.currentTimeMillis()): Int = mark(id, "opened_at", at)

    private fun mark(id: Long, column: String, value: Long): Int = writableDatabase.update(
        T_NOTIFICATION, ContentValues().apply { put(column, value) }, "id = ?", arrayOf(id.toString())
    )

    /** The last seven days including dismissed rows. For Suggestions, Promises and RulePreview. */
    fun history(): List<HeldNotification> = query("posted_at > ?", arrayOf("0"), all = true)

    fun deleteAllNotifications(): Int =
        writableDatabase.delete(T_NOTIFICATION, null, null)

    fun countHeld(sinceMs: Long): Int = count("is_held = 1 AND posted_at >= ?", sinceMs)
    fun countPassed(sinceMs: Long): Int = count("is_held = 0 AND posted_at >= ?", sinceMs)

    /** app label -> number of notifications, biggest first. Used by the stats chart. */
    fun topApps(sinceMs: Long, limit: Int = 5): List<Pair<String, Int>> {
        val result = mutableListOf<Pair<String, Int>>()
        readableDatabase.rawQuery(
            """
            SELECT app_label, COUNT(*) AS c FROM $T_NOTIFICATION
            WHERE posted_at >= ? AND dismissed = 0 GROUP BY app_label ORDER BY c DESC LIMIT ?
            """.trimIndent(),
            arrayOf(sinceMs.toString(), limit.toString())
        ).use { c ->
            while (c.moveToNext()) result.add((c.getString(0) ?: "") to c.getInt(1))
        }
        return result
    }

    private fun query(
        where: String, args: Array<String>, all: Boolean = false
    ): List<HeldNotification> {
        val out = mutableListOf<HeldNotification>()
        readableDatabase.query(
            T_NOTIFICATION, null, if (all) where else "($where) AND dismissed = 0", args, null, null, "posted_at DESC"
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    HeldNotification(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        packageName = c.getString(c.getColumnIndexOrThrow("package_name")),
                        appLabel = c.getString(c.getColumnIndexOrThrow("app_label")) ?: "",
                        title = c.getString(c.getColumnIndexOrThrow("title")) ?: "",
                        body = c.getString(c.getColumnIndexOrThrow("body")) ?: "",
                        postedAt = c.getLong(c.getColumnIndexOrThrow("posted_at")),
                        isUrgent = c.getInt(c.getColumnIndexOrThrow("is_urgent")) == 1,
                        isHeld = c.getInt(c.getColumnIndexOrThrow("is_held")) == 1,
                        sessionId = c.getLong(c.getColumnIndexOrThrow("session_id")),
                        reason = c.getString(c.getColumnIndexOrThrow("reason")),
                        notifKey = c.getString(c.getColumnIndexOrThrow("notif_key")),
                        openedAt = c.getLong(c.getColumnIndexOrThrow("opened_at")),
                        dismissed = c.getInt(c.getColumnIndexOrThrow("dismissed")) == 1
                    )
                )
            }
        }
        return out
    }

    private fun count(where: String, sinceMs: Long): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM $T_NOTIFICATION WHERE $where AND dismissed = 0", arrayOf(sinceMs.toString())
        ).use { c -> return if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    // ---------------------------------------------------------------- sessions

    /**
     * T2.4 (NK, 2 Dec): a session that was killed (app swiped away, crash, reinstall) leaves
     * an open row. Before a new session starts, close the leftovers so the stats never show
     * two running sessions.
     */
    fun closeOpenSessions(at: Long = System.currentTimeMillis()): Int {
        val values = ContentValues().apply { put("ended_at", at) }
        return writableDatabase.update(T_SESSION, values, "ended_at IS NULL", null)
    }

    /**
     * T2.3/T3.4 (NK, 2 Dec): the id of the session that is running right now, or -1.
     * The collector stamps every captured notification with it so "This session" works.
     */
    fun currentSessionId(): Long = readableDatabase.rawQuery(
        "SELECT id FROM $T_SESSION WHERE ended_at IS NULL ORDER BY started_at DESC LIMIT 1", null
    ).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }

    /** One finished session, already reduced to what the screens show. */
    data class SessionSummary(val minutes: Int, val held: Int, val passed: Int)

    /** T2.5 (NK, 3 Dec): the last closed session, or null when none has finished yet. */
    fun lastSessionSummary(): SessionSummary? = readableDatabase.rawQuery(
        "SELECT started_at, ended_at, held_count, passed_count FROM $T_SESSION " +
            "WHERE ended_at IS NOT NULL ORDER BY started_at DESC LIMIT 1", null
    ).use { c ->
        if (!c.moveToFirst()) null
        else SessionSummary(
            minutes = ((c.getLong(1) - c.getLong(0)) / 60_000L).toInt().coerceAtLeast(0),
            held = c.getInt(2),
            passed = c.getInt(3)
        )
    }

    /** T3.4 (NK, 2 Dec): id of the most recent session, open or closed. -1 when there is none. */
    fun lastSessionId(): Long = readableDatabase.rawQuery(
        "SELECT id FROM $T_SESSION ORDER BY started_at DESC LIMIT 1", null
    ).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }

    /** Returns the new session id. */
    fun startSession(
        startedAt: Long = System.currentTimeMillis(),
        plannedMinutes: Int = 0
    ): Long {
        val values = ContentValues().apply {
            put("started_at", startedAt)
            put("planned_minutes", plannedMinutes)
        }
        return writableDatabase.insert(T_SESSION, null, values)
    }

    fun endSession(sessionId: Long, endedAt: Long = System.currentTimeMillis(), held: Int, passed: Int) {
        val values = ContentValues().apply {
            put("ended_at", endedAt)
            put("held_count", held)
            put("passed_count", passed)
        }
        writableDatabase.update(T_SESSION, values, "id = ?", arrayOf(sessionId.toString()))
    }

    /** started_at -> ended_at for the last [limit] sessions. Used by stats. */
    fun recentSessions(limit: Int = 7): List<Pair<Long, Long?>> {
        val out = mutableListOf<Pair<Long, Long?>>()
        readableDatabase.rawQuery(
            "SELECT started_at, ended_at FROM $T_SESSION ORDER BY started_at DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val end = if (c.isNull(1)) null else c.getLong(1)
                out.add(c.getLong(0) to end)
            }
        }
        return out
    }

    // ---------------------------------------------------------------- rules

    fun addRule(type: String, value: String) {
        val values = ContentValues().apply {
            put("type", type)
            put("value", value)
            put("enabled", 1)
        }
        // UNIQUE(type, value) since v2: adding the same rule twice must not crash or duplicate.
        writableDatabase.insertWithOnConflict(
            T_RULE, null, values, SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun rules(type: String): List<String> {
        val out = mutableListOf<String>()
        readableDatabase.query(
            T_RULE, arrayOf("value"), "type = ? AND enabled = 1", arrayOf(type), null, null, null
        ).use { c ->
            while (c.moveToNext()) c.getString(0)?.let { out.add(it) }
        }
        return out
    }

    fun removeRule(type: String, value: String) {
        writableDatabase.delete(T_RULE, "type = ? AND value = ?", arrayOf(type, value))
    }
}
