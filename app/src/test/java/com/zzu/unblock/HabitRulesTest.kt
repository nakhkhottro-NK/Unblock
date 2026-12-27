package com.zzu.unblock

import com.zzu.unblock.data.HeldNotification
import com.zzu.unblock.logic.CrowdSignal
import com.zzu.unblock.logic.Knock
import com.zzu.unblock.logic.Promises
import com.zzu.unblock.logic.RulePreview
import com.zzu.unblock.logic.Suggestions
import com.zzu.unblock.logic.UrgencyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Suggestions, rule preview, crowd signal and promises. No emulator needed. */
class HabitRulesTest {

    private val min = 60_000L

    private fun n(
        from: String, body: String = "hi", at: Long = min, held: Boolean = true,
        opened: Long = 0L, dismissed: Boolean = false, reason: String? = null
    ) = HeldNotification(
        packageName = "chat", title = from, body = body, postedAt = at, isHeld = held,
        openedAt = opened, dismissed = dismissed, reason = reason
    )

    // ---- suggestions

    @Test
    fun threeOpenedMessagesSuggestPass() {
        val s = Suggestions.find(List(3) { n("Mom", opened = 9) }, emptyList())
        assertEquals(Suggestions.Suggestion("Mom", true, 3), s)
    }

    @Test
    fun twoOpenedMessagesAreNotAHabit() {
        assertNull(Suggestions.find(List(2) { n("Mom", opened = 9) } + n("Mom"), emptyList()))
    }

    @Test
    fun threeUnopenedDismissalsSuggestWait() {
        val s = Suggestions.find(List(3) { n("Shop", dismissed = true) }, emptyList())
        assertEquals(Suggestions.Suggestion("Shop", false, 3), s)
    }

    @Test
    fun aSettledPersonIsNotSuggestedAgain() {
        assertNull(Suggestions.find(List(5) { n("Mom", opened = 9) }, listOf("mom")))
    }

    @Test
    fun passedMessagesDoNotCountAsHabit() {
        assertNull(Suggestions.find(List(5) { n("Mom", opened = 9, held = false) }, emptyList()))
    }

    // ---- preview

    @Test
    fun previewReplaysAWordOverHeldMessages() {
        val past = listOf(
            n("A", "viva moved"), n("B", "lunch?"), n("C", "not viva"), n("D", "viva now", held = false)
        )
        assertEquals(RulePreview.Result(1, 3), RulePreview.forWord(" Viva ", past))
        assertEquals(RulePreview.Result(0, 3), RulePreview.forWord(" ", past))
    }

    @Test
    fun previewReplaysAPerson() {
        assertEquals(
            RulePreview.Result(2, 3), RulePreview.forPerson("mom", listOf(n("Mom"), n("Mom (2 messages)"), n("Dad")))
        )
    }

    // ---- crowd signal

    @Test
    fun threePeopleWithOneTopicAreASignal() {
        val recent = listOf(n("Kenza", "the exam moved"), n("Siam", "did you hear? exam!"))
        val word = CrowdSignal.find("Akib", "Exam is at nine", 2 * min, recent)
        assertEquals("exam", word)
        val d = UrgencyEngine.decide("Akib", "Exam is at nine", 2 * min, crowdWord = word)
        assertTrue(d.urgent)
        assertEquals("3 people mention: exam", d.reason)
    }

    @Test
    fun onePersonRepeatingATopicIsNotACrowd() {
        assertNull(CrowdSignal.find("Siam", "exam", 2 * min, List(4) { n("Siam", "exam") }))
    }

    @Test
    fun greetingsAreNotATopic() {
        val recent = listOf(n("A", "Happy new year!"), n("B", "happy new year"))
        assertNull(CrowdSignal.find("C", "Happy New Year", 2 * min, recent))
    }

    @Test
    fun aTopicSignalsOnceAndOnlyInsideTheWindow() {
        val told = listOf(n("A", "exam"), n("B", "exam"), n("C", "exam", held = false, reason = CrowdSignal.reason("exam")))
        assertNull(CrowdSignal.find("D", "exam", 2 * min, told))
        assertNull(CrowdSignal.find("C", "exam", 20 * min, listOf(n("A", "exam"), n("B", "exam"))))
    }

    @Test
    fun aPersonWhoWaitsStaysHeldInACrowd() {
        assertFalse(UrgencyEngine.decide("Shop", "exam", 0L, personWaits = true, crowdWord = "exam").urgent)
    }

    // ---- promises

    @Test
    fun aPromiseStaysOpenUntilThePersonIsRead() {
        val told = n("Mom", at = min, reason = "held during focus session · ${Knock.MARKER}")
        assertEquals(listOf("Mom"), Promises.open(listOf(told, n("Dad"))))
        assertEquals(listOf("Mom"), Promises.open(listOf(told, n("Dad", opened = 5 * min))))
        assertEquals(emptyList<String>(), Promises.open(listOf(told, n("Mom", at = 2 * min, opened = 5 * min))))
        assertEquals(emptyList<String>(), Promises.open(listOf(told.copy(dismissed = true))))
        assertEquals(listOf("Mom"), Promises.open(listOf(told, n("Mom", at = 0L, dismissed = true))))
    }

    @Test
    fun twoPromisesToOnePersonAreOneName() {
        val m = "held during focus session · ${Knock.MARKER}"
        assertEquals(listOf("Mom"), Promises.open(listOf(n("Mom", reason = m), n("mom", at = 3 * min, reason = m))))
    }
}
