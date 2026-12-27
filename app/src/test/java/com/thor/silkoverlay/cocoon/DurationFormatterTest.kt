package com.thor.silkoverlay.cocoon

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationFormatterTest {

    @Test
    fun formatsSessionDurations() {
        assertEquals("0 s", DurationFormatter.formatSession(0L))
        assertEquals("42 s", DurationFormatter.formatSession(42_500L))
        assertEquals("24 min", DurationFormatter.formatSession(24L * 60_000L + 5_000L))
        assertEquals("1 h 08 min", DurationFormatter.formatSession(68L * 60_000L))
    }

    @Test
    fun formatsTotalPlaytimeDurations() {
        assertEquals("< 1 min", DurationFormatter.formatTotal(0L))
        assertEquals("< 1 min", DurationFormatter.formatTotal(45_000L))
        assertEquals("45 min", DurationFormatter.formatTotal(45L * 60_000L))
        assertEquals("3 h", DurationFormatter.formatTotal(3L * 3_600_000L))
        assertEquals("14 h 35 min", DurationFormatter.formatTotal(14L * 3_600_000L + 35L * 60_000L))
    }
}
