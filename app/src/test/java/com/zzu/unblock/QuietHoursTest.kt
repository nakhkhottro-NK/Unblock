package com.zzu.unblock

import com.zzu.unblock.logic.QuietHours
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner: Akib (M6). Pure JVM tests for the quiet-hours rule format. */
class QuietHoursTest {

    @Test
    fun overnightWindowContainsLateEvening() {
        val (start, end) = QuietHours.parse("22:00-07:00")!!
        assertTrue(QuietHours.isInside(start, end, 23 * 60))
        assertTrue(QuietHours.isInside(start, end, 6 * 60 + 30))
    }

    @Test
    fun overnightWindowExcludesAfternoon() {
        val (start, end) = QuietHours.parse("22:00-07:00")!!
        assertFalse(QuietHours.isInside(start, end, 15 * 60))
    }

    @Test
    fun daytimeWindowWorks() {
        val (start, end) = QuietHours.parse("09:00-17:00")!!
        assertTrue(QuietHours.isInside(start, end, 12 * 60))
        assertFalse(QuietHours.isInside(start, end, 18 * 60))
    }

    @Test
    fun malformedValueIsOff() {
        assertFalse(QuietHours.isActive("not-a-time"))
        assertFalse(QuietHours.isActive(null))
    }
}
