package com.zzu.unblock

import com.zzu.unblock.logic.QuietHours
import com.zzu.unblock.logic.UrgencyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T5.3 — the two settings the Rules screen writes and the collector reads.
 *
 * Owner: NK, 2 Dec. Pure JUnit, no emulator: the point is that the stored text
 * ("21:00-07:00") and the saved word behave exactly as the engine expects.
 */
class UrgencySettingsTest {

    @Test
    fun parsesAWindowThatWrapsMidnight() {
        assertEquals(1260 to 420, QuietHours.parse("21:00-07:00"))
    }

    @Test
    fun rejectsNonsense() {
        assertNull(QuietHours.parse(null))
        assertNull(QuietHours.parse(""))
        assertNull(QuietHours.parse("21:00"))
        assertNull(QuietHours.parse("25:00-07:00"))
        assertNull(QuietHours.parse("21:00-21:00"))
    }

    @Test
    fun insideWrappingWindow() {
        val (start, end) = QuietHours.parse("21:00-07:00")!!
        assertTrue(QuietHours.isInside(start, end, 22 * 60))
        assertTrue(QuietHours.isInside(start, end, 30))          // 00:30
        assertFalse(QuietHours.isInside(start, end, 12 * 60))
        assertFalse(QuietHours.isInside(start, end, 7 * 60))     // end is exclusive
        assertTrue(QuietHours.isInside(start, end, 21 * 60))     // start is inclusive
    }

    @Test
    fun insidePlainDaytimeWindow() {
        val (start, end) = QuietHours.parse("09:00-17:00")!!
        assertTrue(QuietHours.isInside(start, end, 9 * 60 + 30))
        assertFalse(QuietHours.isInside(start, end, 8 * 60 + 59))
        assertFalse(QuietHours.isInside(start, end, 17 * 60))
    }

    @Test
    fun isNowReadsEverySavedRule() {
        val rules = listOf("09:00-10:00", "21:00-07:00")
        assertTrue(QuietHours.isNow(rules, 23 * 60))
        assertTrue(QuietHours.isNow(rules, 9 * 60 + 15))
        assertFalse(QuietHours.isNow(rules, 15 * 60))
        assertFalse(QuietHours.isNow(emptyList(), 23 * 60))
    }

    @Test
    fun formatsBackToTheSameText() {
        assertEquals("21:00-07:00", QuietHours.windowText(21 * 60, 7 * 60))
        assertEquals("00:05", QuietHours.format(5))
    }

    @Test
    fun customKeywordMakesAMessageUrgent() {
        val d = UrgencyEngine.decide(
            title = "Supervisor",
            body = "your viva is moved to tomorrow",
            postedAt = 0L,
            extraKeywords = listOf("viva")
        )
        assertTrue(d.urgent)
        assertEquals("keyword: viva", d.reason)
    }

    @Test
    fun customKeywordIsCaseInsensitiveAndBlankSafe() {
        val d = UrgencyEngine.decide(
            title = "HR",
            body = "INTERVIEW on Monday",
            postedAt = 0L,
            extraKeywords = listOf("  ", "Interview")
        )
        assertTrue(d.urgent)
        assertEquals("keyword: interview", d.reason)
    }

    @Test
    fun ordinaryMessageStaysHeldEvenWithCustomKeywords() {
        val d = UrgencyEngine.decide(
            title = "Kenza",
            body = "did you push the digest",
            postedAt = 0L,
            extraKeywords = listOf("viva")
        )
        assertFalse(d.urgent)
        assertEquals("held during focus session", d.reason)
    }
}
