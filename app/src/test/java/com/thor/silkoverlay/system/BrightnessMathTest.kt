package com.thor.silkoverlay.system

import org.junit.Assert.assertEquals
import org.junit.Test

class BrightnessMathTest {

    @Test
    fun stepPercent_clampsWithin0To100() {
        assertEquals(100, BrightnessMath.stepPercent(98, +1, 5))
        assertEquals(0, BrightnessMath.stepPercent(2, -1, 5))
        assertEquals(55, BrightnessMath.stepPercent(50, +1, 5))
        assertEquals(45, BrightnessMath.stepPercent(50, -1, 5))
    }

    @Test
    fun percentAndRaw255RoundTrip() {
        assertEquals(1, BrightnessMath.percentToRaw255(0))
        assertEquals(255, BrightnessMath.percentToRaw255(100))
        assertEquals(0, BrightnessMath.raw255ToPercent(0))
        assertEquals(0, BrightnessMath.raw255ToPercent(1))
        assertEquals(100, BrightnessMath.raw255ToPercent(255))

        for (pct in listOf(0, 10, 25, 50, 75, 90, 100)) {
            val raw = BrightnessMath.percentToRaw255(pct)
            val back = BrightnessMath.raw255ToPercent(raw)
            assertEquals("Round-trip failed for $pct%", pct, back)
        }
    }

    @Test
    fun reconcilePercentWithHardware_ignoresSplineRoundingButAdoptsExternalChanges() {
        assertEquals(80, BrightnessMath.reconcilePercentWithHardware(savedPercent = 80, hardwarePercent = 79))
        assertEquals(75, BrightnessMath.reconcilePercentWithHardware(savedPercent = 75, hardwarePercent = 76))
        assertEquals(50, BrightnessMath.reconcilePercentWithHardware(savedPercent = 80, hardwarePercent = 50))
        assertEquals(30, BrightnessMath.reconcilePercentWithHardware(savedPercent = -1, hardwarePercent = 30))
    }
}
