package com.zzu.unblock

import com.zzu.unblock.data.HeldNotification
import com.zzu.unblock.logic.UrgencyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the urgency engine — no emulator needed.
 *
 * Owner: NK (M4, task T4.2).
 *
 * These nine tests are also the evidence for "Correctness" in the report: every rule of the
 * engine has a case, including the two negative ones. Run with:
 *     ./gradlew :app:testDebugUnitTest
 */
class UrgencyEngineTest {

    private val minute = 60_000L

    private fun n(
        title: String,
        body: String = "",
        at: Long = 0L,
        held: Boolean = true
    ) = HeldNotification(
        packageName = "com.example.app",
        appLabel = "Example",
        title = title,
        body = body,
        postedAt = at,
        isHeld = held
    )

    // ---- rules that pass through -------------------------------------------------

    @Test
    fun keywordInTitleIsUrgent() {
        val d = UrgencyEngine.decide("URGENT: lab report", "due tonight", 0L)
        assertTrue(d.urgent)
    }

    @Test
    fun keywordInBodyIsUrgent() {
        val d = UrgencyEngine.decide("Are you there?", "please reply immediately", 0L)
        assertTrue(d.urgent)
    }

    @Test
    fun banglaKeywordIsUrgent() {
        val d = UrgencyEngine.decide("জরুরি: বাসায় ফোন দিও", "", 0L)
        assertTrue(d.urgent)
    }

    @Test
    fun allowListedAppPasses() {
        val d = UrgencyEngine.decide("Mom", "Did you eat?", 0L, isAppAllowed = true)
        assertTrue(d.urgent)
    }

    // ---- rules that get held -----------------------------------------------------

    @Test
    fun ordinaryMessageIsHeld() {
        val d = UrgencyEngine.decide("Mom", "Did you eat?", 0L)
        assertFalse(d.urgent)
    }

    @Test
    fun quietHoursHoldOrdinaryMessage() {
        val d = UrgencyEngine.decide("Mom", "Did you eat?", 0L, isQuietHours = true)
        assertFalse(d.urgent)
        assertEquals("quiet hours", d.reason)
    }

    // ---- the repeat-sender rule (T4.1) -------------------------------------------

    @Test
    fun thirdMessageFromSameSenderIsUrgent() {
        val history = listOf(
            n("Mom", "Where are you?", at = -6 * minute),
            n("Mom", "Hello?", at = -3 * minute)
        )
        val d = UrgencyEngine.decide("Mom", "Call me back", 0L, senderHistory = history)
        assertTrue(d.urgent)
    }

    @Test
    fun secondMessageFromSameSenderIsStillHeld() {
        val history = listOf(n("Mom", "Where are you?", at = -4 * minute))
        val d = UrgencyEngine.decide("Mom", "Hello?", 0L, senderHistory = history)
        assertFalse(d.urgent)
    }

    @Test
    fun oldMessagesOutsideTheWindowDoNotCount() {
        val history = listOf(
            n("Mom", "Yesterday", at = -60 * minute),
            n("Mom", "An hour ago", at = -45 * minute)
        )
        val d = UrgencyEngine.decide("Mom", "Hello?", 0L, senderHistory = history)
        assertFalse(d.urgent)
    }
}
