package com.zzu.unblock.logic

import com.zzu.unblock.data.HeldNotification

/**
 * Looks at what the user does in the digest and proposes a rule. It only proposes: nothing
 * changes until the user says yes, and a "not now" is remembered. Pure Kotlin.
 */
object Suggestions {

    /** Once is chance, three times is a habit. */
    const val HABIT = 3

    data class Suggestion(val name: String, val pass: Boolean, val times: Int)

    /**
     * @param history    the last seven days, including messages the user dismissed
     * @param settled    people who already have a rule, or for whom the user said "not now"
     */
    fun find(history: List<HeldNotification>, settled: List<String>): Suggestion? =
        history.filter { it.isHeld && People.displayName(it.title).isNotEmpty() }
            .groupBy { People.displayName(it.title).lowercase() }
            .filterValues { rows -> !People.matches(settled, rows.first().title) }
            .mapNotNull { (_, rows) ->
                val name = People.displayName(rows.first().title)
                val opened = rows.count { it.openedAt > 0L }
                val ignored = rows.count { it.dismissed && it.openedAt == 0L }
                when {
                    opened >= HABIT && opened > ignored -> Suggestion(name, true, opened)
                    ignored >= HABIT && opened == 0 -> Suggestion(name, false, ignored)
                    else -> null
                }
            }
            .maxWithOrNull(compareBy({ it.times }, { it.name }))
}
