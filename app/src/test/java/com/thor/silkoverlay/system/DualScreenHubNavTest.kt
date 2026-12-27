package com.thor.silkoverlay.system

import com.thor.silkoverlay.ui.overlay.DualScreenHubNav
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DualScreenHubNavTest {

    @Test
    fun gridNavigation_movesCleanlyAcrossAllRowsAndColumns() {
        val right1 = DualScreenHubNav.move(0, 0, dx = 1, dy = 0)
        assertEquals(1, right1.index)
        assertEquals(1, right1.lastCol)

        val right2 = DualScreenHubNav.move(right1.index, right1.lastCol, dx = 1, dy = 0)
        assertEquals(2, right2.index)
        assertEquals(2, right2.lastCol)

        val downRow1 = DualScreenHubNav.move(1, 1, dx = 0, dy = 1)
        assertEquals(4, downRow1.index)

        val downRow2 = DualScreenHubNav.move(downRow1.index, downRow1.lastCol, dx = 0, dy = 1)
        assertEquals(7, downRow2.index)

        val downSlider1 = DualScreenHubNav.move(downRow2.index, downRow2.lastCol, dx = 0, dy = 1)
        assertEquals(DualScreenHubNav.IDX_VOLUME_SLIDER, downSlider1.index)
        assertTrue(DualScreenHubNav.isSliderIndex(downSlider1.index))

        val downSlider2 = DualScreenHubNav.move(downSlider1.index, downSlider1.lastCol, dx = 0, dy = 1)
        assertEquals(DualScreenHubNav.IDX_BRIGHTNESS_SLIDER, downSlider2.index)
        assertTrue(DualScreenHubNav.isSliderIndex(downSlider2.index))
    }

    @Test
    fun sliderColumnMemory_returnsToSameQuickPillColumn() {
        val toVol = DualScreenHubNav.move(DualScreenHubNav.IDX_CAPTURE_BOTTOM, 2, dx = 0, dy = 1)
        assertEquals(DualScreenHubNav.IDX_VOLUME_SLIDER, toVol.index)
        assertEquals(2, toVol.lastCol)

        val toBright = DualScreenHubNav.move(toVol.index, toVol.lastCol, dx = 0, dy = 1)
        assertEquals(DualScreenHubNav.IDX_BRIGHTNESS_SLIDER, toBright.index)
        assertEquals(2, toBright.lastCol)

        val backVol = DualScreenHubNav.move(toBright.index, toBright.lastCol, dx = 0, dy = -1)
        assertEquals(DualScreenHubNav.IDX_VOLUME_SLIDER, backVol.index)

        val backPill = DualScreenHubNav.move(backVol.index, backVol.lastCol, dx = 0, dy = -1)
        assertEquals(DualScreenHubNav.IDX_CAPTURE_BOTTOM, backPill.index)
    }

    @Test
    fun upFromRow0_focusesTabBar() {
        val res = DualScreenHubNav.move(DualScreenHubNav.IDX_HOME_QUIT, 1, dx = 0, dy = -1)
        assertTrue(res.focusTabBar)
        assertFalse(DualScreenHubNav.isSliderIndex(res.index))
    }

    @Test
    fun defaultConfig_enablesDualScreenOverlay() {
        assertTrue(OverlayConfig().dualScreenOverlayEnabled)
    }
}
