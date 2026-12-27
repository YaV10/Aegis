package com.thor.silkoverlay.system

import org.junit.Assert.assertEquals
import org.junit.Test

class StickNavigationRepeaterTest {

    @Test
    fun quickFlickEmitsSingleStep() {
        val repeater = StickNavigationRepeater()

        assertEquals(0 to 0, repeater.onAxes(0.4f, 0f, 0L))
        assertEquals(1 to 0, repeater.onAxes(0.9f, 0f, 100L))
        assertEquals(0 to 0, repeater.onAxes(0.95f, 0f, 200L))
        assertEquals(0 to 0, repeater.onAxes(0.8f, 0f, 350L))
        assertEquals(0 to 0, repeater.onAxes(0.1f, 0f, 400L))
    }

    @Test
    fun holdPastInitialDelayRepeatsAtFixedInterval() {
        val repeater = StickNavigationRepeater(
            pressThreshold = 0.65f,
            releaseThreshold = 0.30f,
            initialHoldDelayMs = 380L,
            repeatIntervalMs = 185L
        )

        assertEquals(0 to 1, repeater.onAxes(0f, 0.9f, 1000L))
        assertEquals(0 to 0, repeater.onAxes(0f, 0.9f, 1379L))
        assertEquals(0 to 1, repeater.onAxes(0f, 0.9f, 1380L))
        assertEquals(0 to 0, repeater.onAxes(0f, 0.9f, 1564L))
        assertEquals(0 to 1, repeater.onAxes(0f, 0.9f, 1565L))
    }

    @Test
    fun releaseBelowThresholdAllowsImmediateNextFlick() {
        val repeater = StickNavigationRepeater()

        assertEquals(1 to 0, repeater.onAxes(0.85f, 0f, 0L))
        // Staying above releaseThreshold keeps holding without re-firing
        assertEquals(0 to 0, repeater.onAxes(0.45f, 0f, 50L))
        // Dropping below releaseThreshold resets state
        assertEquals(0 to 0, repeater.onAxes(0.25f, 0f, 80L))
        // Immediate next flick fires right away even well before initialHoldDelayMs
        assertEquals(1 to 0, repeater.onAxes(0.85f, 0f, 110L))
    }

    @Test
    fun diagonalInputLocksToDominantAxis() {
        val repeater = StickNavigationRepeater()

        assertEquals(1 to 0, repeater.onAxes(0.9f, 0.7f, 0L))
        // Even if Y briefly exceeds X while X stays held, axis lock stays on X
        assertEquals(0 to 0, repeater.onAxes(0.75f, 0.95f, 100L))
        assertEquals(1 to 0, repeater.onAxes(0.75f, 0.95f, 380L))
        // Releasing X allows Y to take over
        assertEquals(0 to 0, repeater.onAxes(0.1f, 0.95f, 400L))
        assertEquals(0 to 1, repeater.onAxes(0.1f, 0.95f, 416L))
    }
}
