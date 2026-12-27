package com.zzu.unblock.logic

import java.util.Calendar

/**
 * Quiet hours: a start and an end time, stored as one rule value "21:00-07:00".
 *
 * Owner: NK (M4/T5.3, 2 Dec). Pure Kotlin — no android.* imports — because the collector,
 * the Rules screen and the unit tests all need to agree on what "inside the window" means.
 * A window whose end is before its start wraps over midnight.
 */
object QuietHours {

    /** "21:00-07:00" -> 1260 to 420. Returns null when the text is not a valid window. */
    fun parse(value: String?): Pair<Int, Int>? {
        val raw = value?.trim().orEmpty()
        val parts = raw.split("-")
        if (parts.size != 2) return null
        val start = minuteOfDay(parts[0]) ?: return null
        val end = minuteOfDay(parts[1]) ?: return null
        if (start == end) return null
        return start to end
    }

    /** True when [minute] (0..1439) falls inside the window. Handles the midnight wrap. */
    fun isInside(start: Int, end: Int, minute: Int): Boolean =
        if (start < end) minute in start until end
        else minute >= start || minute < end

    /** Convenience for the collector: does any saved rule say "be quiet now"? */
    fun isNow(values: List<String>, minute: Int): Boolean =
        values.any { value -> parse(value)?.let { (s, e) -> isInside(s, e, minute) } == true }

    /**
     * Collector-friendly variant: checks one saved rule against a wall-clock timestamp.
     * Kept so the focus/capture side can reason about the notification's own post time
     * instead of the moment the listener happened to run.
     */
    fun isActive(value: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
        val (start, end) = parse(value) ?: return false
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return isInside(start, end, minute)
    }

    fun format(minute: Int): String =
        "%02d:%02d".format((minute / 60) % 24, minute % 60)

    fun windowText(start: Int, end: Int): String = "${format(start)}-${format(end)}"

    private fun minuteOfDay(text: String): Int? {
        val bits = text.trim().split(":")
        if (bits.size != 2) return null
        val hour = bits[0].toIntOrNull() ?: return null
        val minute = bits[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }
}
