package com.zzu.unblock.logic

/** What a session was worth: the longest time without an interruption. Pure Kotlin. */
object FocusRecap {

    /**
     * Longest gap between two interruptions, counting the start and the end of the session.
     * Only passed notifications interrupt; a held one does not break the quiet.
     */
    fun longestQuietMs(startedAt: Long, endedAt: Long, passedAt: List<Long>): Long {
        if (endedAt <= startedAt) return 0L
        val points = listOf(startedAt) +
            passedAt.filter { it in startedAt..endedAt }.sorted() + endedAt
        return points.zipWithNext { a, b -> b - a }.max()
    }

    fun minutesText(ms: Long): String =
        if (ms < 60_000L) "under 1 min" else "${ms / 60_000L} min"
}
