package com.zzu.unblock

import com.zzu.unblock.logic.FocusRecap
import com.zzu.unblock.logic.Knock
import com.zzu.unblock.logic.People
import com.zzu.unblock.logic.UrgencyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Denied keywords, people taught from the digest, Knock and the recap. No emulator needed. */
class SmartRulesTest {

    private fun urgent(body: String, title: String = "Fahim") =
        UrgencyEngine.decide(title = title, body = body, postedAt = 0L).urgent

    private fun reply(
        sender: String = "Mom", body: String = "hi", enabled: Boolean = true,
        inSession: Boolean = true, held: Boolean = true, isGroup: Boolean = false,
        alwaysWaits: Boolean = false, alreadyTold: Boolean = false
    ) = Knock.shouldReply(enabled, inSession, held, isGroup, alwaysWaits, alreadyTold, sender, body)

    @Test
    fun deniedKeywordIsHeld() {
        assertFalse(urgent("it is not urgent"))
        assertFalse(urgent("not that urgent, take your time"))
        assertFalse(urgent("It isn’t urgent"))
        assertFalse(urgent("no deadline for this one"))
    }

    @Test
    fun deniedBanglaKeywordIsHeld() {
        assertFalse(urgent("এটা জরুরি না"))
        assertFalse(urgent("জরুরি নয়, পরে দেখো"))
        assertTrue(urgent("জরুরি, ফোন দাও"))
    }

    @Test
    fun aSecondRealKeywordStillPasses() {
        assertTrue(urgent("not urgent but dad is in hospital"))
        assertTrue(urgent("i said not urgent, now it is urgent"))
    }

    @Test
    fun anUnrelatedNotDoesNotBlock() {
        assertTrue(urgent("why are you not answering, urgent"))
        assertTrue(urgent("do not wait: urgent"))
    }

    @Test
    fun personWhoAlwaysPassesIsUrgent() {
        val d = UrgencyEngine.decide("Mom", "hello", 0L, isQuietHours = true, personPasses = true)
        assertTrue(d.urgent)
        assertEquals("person always passes", d.reason)
    }

    @Test
    fun personWhoAlwaysWaitsBeatsKeywordAndApp() {
        val d = UrgencyEngine.decide("Shop", "URGENT sale", 0L, isAppAllowed = true, personWaits = true)
        assertFalse(d.urgent)
        assertEquals("person always waits", d.reason)
    }

    @Test
    fun personMatchIgnoresCaseAndCounter() {
        assertTrue(People.matches(listOf("Mom"), "mom (2 messages)"))
        assertFalse(People.matches(listOf("Mom"), "Mom2"))
        assertFalse(People.matches(listOf("Mom"), "  "))
    }

    @Test
    fun knockAnswersAHeldMessageOnce() {
        assertTrue(reply())
        assertFalse(reply(alreadyTold = true))
        assertFalse(reply(held = false))
        assertFalse(reply(inSession = false))
        assertFalse(reply(enabled = false))
    }

    @Test
    fun knockStaysOutOfGroupsAndServiceNumbers() {
        assertFalse(reply(isGroup = true))
        assertFalse(reply(alwaysWaits = true))
        assertFalse(reply(sender = "95588"))
        assertTrue(reply(sender = "(650) 555-1212"))
    }

    @Test
    fun twoPhonesDoNotAnswerEachOther() {
        assertFalse(reply(body = Knock.text("15:40")))
        assertTrue(Knock.isAutoReply(Knock.text("15:40")))
    }

    @Test
    fun knockAnswerGetsThrough() {
        assertTrue(urgent("URGENT"))
    }

    @Test
    fun longestQuietStretchIsBetweenInterruptions() {
        val m = 60_000L
        assertEquals(15 * m, FocusRecap.longestQuietMs(0L, 25 * m, listOf(20 * m, 5 * m)))
        assertEquals("15 min", FocusRecap.minutesText(15 * m))
    }

    @Test
    fun undisturbedSessionIsAllQuiet() {
        val m = 60_000L
        assertEquals(25 * m, FocusRecap.longestQuietMs(0L, 25 * m, emptyList()))
        assertEquals(0L, FocusRecap.longestQuietMs(5L, 5L, emptyList()))
        assertEquals("under 1 min", FocusRecap.minutesText(30_000L))
    }
}
