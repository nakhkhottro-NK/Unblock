package com.zzu.unblock.logic

import com.zzu.unblock.data.HeldNotification

/**
 * Try a rule on the past before switching it on: replays the held messages of the last seven
 * days and counts how many the new rule would have let through. Pure Kotlin.
 */
object RulePreview {

    data class Result(val wouldPass: Int, val held: Int)

    fun forWord(word: String, history: List<HeldNotification>): Result {
        val w = word.trim().lowercase()
        return count(history) { w.isNotEmpty() && UrgencyEngine.saysIt("${it.title} ${it.body}".lowercase(), w) }
    }

    fun forPerson(name: String, history: List<HeldNotification>): Result =
        count(history) { People.matches(listOf(name), it.title) }

    private fun count(history: List<HeldNotification>, passes: (HeldNotification) -> Boolean): Result {
        val held = history.filter { it.isHeld }
        return Result(held.count(passes), held.size)
    }
}
