package com.thor.silkoverlay.system

import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeMathTest {

    @Test
    fun reconcilePercentWithHardware_preservesExactFivePercentStepsOnSixteenLevelHardware() {
        val minVol = 0
        val maxVol = 15

        // Every 5% step set from the overlay must read back identically on reopen
        for (pct in 0..100 step 5) {
            val hardwareStep = VolumeMath.percentToStep(pct, minVol, maxVol)
            val reopenedPct = VolumeMath.reconcilePercentWithHardware(
                savedPercent = pct,
                currentStep = hardwareStep,
                minVol = minVol,
                maxVol = maxVol
            )
            assertEquals("Volume drifted for $pct% (hwStep=$hardwareStep)", pct, reopenedPct)
        }
    }

    @Test
    fun reconcilePercentWithHardware_updatesWhenHardwareChangedExternally() {
        val minVol = 0
        val maxVol = 15

        // User saved 50% (hardware step 8), then pressed physical Vol+ to step 12
        val updated = VolumeMath.reconcilePercentWithHardware(
            savedPercent = 50,
            currentStep = 12,
            minVol = minVol,
            maxVol = maxVol
        )
        assertEquals(80, updated)
    }

    @Test
    fun reconcilePercentWithHardware_usesHardwareStepWhenUnset() {
        assertEquals(67, VolumeMath.reconcilePercentWithHardware(-1, 10, 0, 15))
    }

    @Test
    fun stepPairedPercent_movesBothScreensTogetherAndPreservesOffset() {
        val (topUp, botUp) = VolumeMath.stepPairedPercent(
            topPercent = 40,
            bottomPercent = 60,
            direction = 1,
            stepPercent = 5
        )
        assertEquals(45, topUp)
        assertEquals(65, botUp)

        val (topDown, botDown) = VolumeMath.stepPairedPercent(
            topPercent = 3,
            bottomPercent = 20,
            direction = -1,
            stepPercent = 5
        )
        assertEquals(0, topDown)
        assertEquals(15, botDown)

        val (topMax, botMax) = VolumeMath.stepPairedPercent(
            topPercent = 98,
            bottomPercent = 80,
            direction = 1,
            stepPercent = 5
        )
        assertEquals(100, topMax)
        assertEquals(85, botMax)
    }
}
