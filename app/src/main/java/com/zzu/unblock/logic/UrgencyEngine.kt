package com.zzu.unblock.logic

import com.zzu.unblock.data.HeldNotification

/**
 * Decides whether a notification is allowed to interrupt the user.
 *
 * Owner: NK (M4). Pure Kotlin on purpose: no Android imports, so it can be unit tested
 * without an emulator. See FINAL_PROJECT_PLAN.md tasks T4.1 / T4.2.
 *
 * IMPORTANT: keep this file free of android.* imports or the unit tests stop working.
 */
object UrgencyEngine {

    /** Words that make a message urgent. Bangla and English both matter here. */
    val KEYWORDS = listOf(
        "urgent", "asap", "emergency", "immediately", "right now",
        "deadline", "submit tonight", "due tonight", "hospital", "accident",
        "জরুরি", "দ্রুত"
    )

    /** Same sender writing this many times inside [REPEAT_WINDOW_MS] counts as urgent. */
    const val REPEAT_THRESHOLD = 3
    const val REPEAT_WINDOW_MS = 10 * 60 * 1000L

    data class Decision(val urgent: Boolean, val reason: String)

    /**
     * @param title/body          the captured notification text
     * @param postedAt            when it arrived (millis)
     * @param senderHistory       earlier captured notifications from the same sender
     * @param extraKeywords       words the user added on the Rules screen (T5.3)
     * @param isAppAllowed        the app is on the user's allow-list (always passes)
     * @param isQuietHours        the user asked for silence right now
     * @param crowdWord           a word three different people used just now, see CrowdSignal
     * @param personPasses        the user taught the digest: this person always passes
     * @param personWaits         the user taught the digest: this person always waits
     */
    fun decide(
        title: String,
        body: String,
        postedAt: Long,
        senderHistory: List<HeldNotification> = emptyList(),
        extraKeywords: List<String> = emptyList(),
        isAppAllowed: Boolean = false,
        isQuietHours: Boolean = false,
        personPasses: Boolean = false,
        personWaits: Boolean = false,
        crowdWord: String? = null
    ): Decision {
        // 0. What the user decided about this person beats every general rule.
        if (personPasses) return Decision(true, "person always passes")
        if (personWaits) return Decision(false, "person always waits")

        // 1. The user already said this app matters. Never hide it.
        if (isAppAllowed) return Decision(true, "app is on the allow-list")

        // 2. A word that means "this cannot wait".
        val text = "$title $body".lowercase()
        val keyword = (KEYWORDS + extraKeywords.map { it.trim().lowercase() })
            .filter { it.isNotEmpty() }
            .firstOrNull { saysIt(text, it) }
        if (keyword != null) return Decision(true, "keyword: $keyword")

        // 3. Persistence: one message is noise, three from the same person is pressure.
        val earlier = repeatCount(senderHistory, postedAt)
        if (earlier + 1 >= REPEAT_THRESHOLD) {
            return Decision(true, "same sender repeated ${earlier + 1}x")
        }

        // 3b. Not one insistent person but several with the same topic.
        if (crowdWord != null) return Decision(true, CrowdSignal.reason(crowdWord))

        // 4. Quiet hours: silence everything that did not already qualify above.
        if (isQuietHours) return Decision(false, "quiet hours")

        // 5. Default: hold it for the digest.
        return Decision(false, "held during focus session")
    }

    private val NEGATIONS = setOf(
        "not", "no", "never", "isn't", "isnt", "wasn't", "wasnt", "non", "nothing"
    )
    private val FILLERS = setOf("so", "very", "that", "really", "too", "an", "a", "any", "super")
    private val BANGLA_NEGATIONS = setOf("না", "নয়", "নয়", "নেই")

    /**
     * True when [word] is in [text] at least once without being denied. "not urgent",
     * "not that urgent" and "জরুরি না" are the opposite of urgent.
     */
    fun saysIt(text: String, word: String): Boolean {
        var at = text.indexOf(word)
        while (at >= 0) {
            if (!isDenied(text, at, at + word.length)) return true
            at = text.indexOf(word, at + word.length)
        }
        return false
    }

    private fun isDenied(text: String, start: Int, end: Int): Boolean {
        val before = text.substring(0, start).replace('’', '\'')
            .split(' ', '\n', '-').filter { it.isNotEmpty() }
        val last = before.lastOrNull()
        if (last in NEGATIONS) return true
        if (last in FILLERS && before.getOrNull(before.size - 2) in NEGATIONS) return true
        // Bangla puts the denial after the word, with only a space between them.
        val after = text.substring(end)
        return after.startsWith(" ") &&
            after.trim().split(' ', '\n').first().trimEnd('.', ',', '!', '।') in BANGLA_NEGATIONS
    }

    /**
     * How many *held* messages from the same sender arrived inside the window that ends at
     * [postedAt]. Messages that already passed through are not counted (they were not silence)
     * and future timestamps are ignored (clock safety).
     */
    fun repeatCount(senderHistory: List<HeldNotification>, postedAt: Long): Int =
        senderHistory.count {
            it.isHeld && it.postedAt <= postedAt && it.postedAt >= postedAt - REPEAT_WINDOW_MS
        }
}
