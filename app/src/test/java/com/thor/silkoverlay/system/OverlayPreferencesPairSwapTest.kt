package com.thor.silkoverlay.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPreferencesPairSwapTest {

    @Test
    fun withAssignedPair_swapsBijectivelyWithoutDuplicates() {
        val initial = OverlayConfig()
        assertTrue(initial.hasDefaultButtonPairs())
        assertEquals(ControlButtonPair.L1_R1, initial.volumePair)
        assertEquals(ControlButtonPair.L2_R2, initial.brightnessPair)
        assertEquals(ControlButtonPair.SELECT_START, initial.tabsPair)

        val swappedVolBright = initial.withAssignedPair(
            PairAssignableFunction.VOLUME,
            ControlButtonPair.L2_R2
        )
        assertEquals(ControlButtonPair.L2_R2, swappedVolBright.volumePair)
        assertEquals(ControlButtonPair.L1_R1, swappedVolBright.brightnessPair)
        assertEquals(ControlButtonPair.SELECT_START, swappedVolBright.tabsPair)

        val swappedTabs = swappedVolBright.withAssignedPair(
            PairAssignableFunction.TABS,
            ControlButtonPair.L1_R1
        )
        assertEquals(ControlButtonPair.L2_R2, swappedTabs.volumePair)
        assertEquals(ControlButtonPair.SELECT_START, swappedTabs.brightnessPair)
        assertEquals(ControlButtonPair.L1_R1, swappedTabs.tabsPair)
        assertEquals(3, setOf(swappedTabs.volumePair, swappedTabs.brightnessPair, swappedTabs.tabsPair).size)
    }

    @Test
    fun normalizeButtonPairs_fixesPersistedDuplicates() {
        val broken = OverlayConfig(
            volumePair = ControlButtonPair.L1_R1,
            brightnessPair = ControlButtonPair.L1_R1,
            tabsPair = ControlButtonPair.L1_R1
        ).normalizeButtonPairs()
        assertEquals(3, setOf(broken.volumePair, broken.brightnessPair, broken.tabsPair).size)
    }

    @Test
    fun defaultConfig_enablesCocoonDefaultSoundEffects() {
        val cfg = OverlayConfig()
        assertTrue(cfg.uiSoundsEnabled)
        assertEquals(CocoonSoundEngine.DEFAULT_PACK_ID, cfg.soundPackId)
    }
}
