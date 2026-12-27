package com.zzu.unblock.logic

import com.zzu.unblock.data.HeldNotification

/**
 * Knock tells a sender "I will read this later". That is a promise made in the user's name, so
 * the digest keeps track of it until a message from that person has been opened or dismissed.
 * Pure Kotlin.
 */
object Promises {

    /** Names that were told and not read yet, oldest promise first. */
    fun open(history: List<HeldNotification>): List<String> =
        history.filter { it.reason.orEmpty().contains(Knock.MARKER) }
            .sortedBy { it.postedAt }
            .filter { told ->
                history.none {
                    val dealtWith = it.openedAt >= told.postedAt ||
                        (it.dismissed && it.postedAt >= told.postedAt)
                    dealtWith && People.matches(listOf(told.title), it.title)
                }
            }
            .map { People.displayName(it.title) }
            .distinctBy { it.lowercase() }
}
