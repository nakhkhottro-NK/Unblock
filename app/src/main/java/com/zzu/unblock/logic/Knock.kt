package com.zzu.unblock.logic

/**
 * Knock: when a message is held, its sender can be told once that the user is focusing and that
 * replying URGENT gets through. The person who knows whether it is urgent decides.
 *
 * This object only holds the decision and the wording. Sending goes through the messaging app's
 * own reply action (see capture/KnockSender), so Unblock still needs no network permission.
 */
object Knock {

    /** Every reply starts with this, so nobody can take it for a personal answer. */
    const val PREFIX = "[Auto-reply]"

    /** Added to the stored reason. Also the memory that this sender was already told. */
    const val MARKER = "auto-reply sent"

    fun text(until: String): String =
        "$PREFIX I'm in a focus session until $until and will read this later. " +
            "If it can't wait, reply URGENT."

    /** Two phones running Unblock must not answer each other. */
    fun isAutoReply(body: String): Boolean = body.trimStart().startsWith(PREFIX)

    fun shouldReply(
        enabled: Boolean,
        inSession: Boolean,
        held: Boolean,
        isGroup: Boolean,
        alwaysWaits: Boolean,
        alreadyTold: Boolean,
        sender: String,
        body: String
    ): Boolean = enabled && inSession && held && !isGroup && !alwaysWaits && !alreadyTold &&
        !isAutoReply(body) && !isServiceNumber(sender)

    /** Banks and delivery services write from short numbers; answering them is pointless. */
    fun isServiceNumber(sender: String): Boolean {
        val name = People.displayName(sender)
        val digits = name.count { it.isDigit() }
        return name.isEmpty() || (digits in 1..6 && name.none { it.isLetter() })
    }
}
