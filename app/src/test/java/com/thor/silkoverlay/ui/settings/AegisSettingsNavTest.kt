package com.thor.silkoverlay.ui.settings

import com.thor.silkoverlay.system.AppLanguage
import com.thor.silkoverlay.system.GlobalShortcutAction
import com.thor.silkoverlay.system.GlobalShortcutsCodec
import com.thor.silkoverlay.system.OverlayConfig
import com.thor.silkoverlay.system.ShortcutModifier
import com.thor.silkoverlay.system.ShortcutTrigger
import com.thor.silkoverlay.ui.overlay.OverlayTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AegisSettingsNavTest {

    private fun SettingsPaneGrid.allNodeIds(): Set<String> =
        panes.flatten().flatten().toSet()

    @Test
    fun generalGrid_crossesBetweenLeftAndRightPanesAndReturnsToTopBar() {
        val grid = AegisSettingsNav.generalGrid(
            hasSecondaryDisplay = true,
            musicPlayerIds = listOf("dev.lelonio.square")
        )
        val topLeft = grid.posOf(AegisSettingsNav.GEN_PERM_A11Y)
        val up = grid.move(topLeft, 0, -1)
        assertEquals("${AegisSettingsNav.GEN_FRONTEND_PREFIX}cocoon", grid.nodeIdAt(up.pos))
        val upToBar = grid.move(up.pos, 0, -1)
        assertTrue(upToBar.focusTopBar)

        val rightOverlay = grid.move(topLeft, 1, 0)
        assertEquals(AegisSettingsNav.GEN_PERM_OVERLAY, grid.nodeIdAt(rightOverlay.pos))

        val rightJump = grid.move(rightOverlay.pos, 1, 0)
        assertEquals(1, rightJump.pos.pane)
        assertEquals(AegisSettingsNav.GEN_OVERLAY_ENABLED, grid.nodeIdAt(rightJump.pos))

        val langPos = grid.move(rightJump.pos, 0, -1)
        assertEquals("${AegisSettingsNav.GEN_LANG_PREFIX}system", grid.nodeIdAt(langPos.pos))
        val enPos = grid.move(langPos.pos, 1, 0)
        assertEquals("${AegisSettingsNav.GEN_LANG_PREFIX}en", grid.nodeIdAt(enPos.pos))
        val frPos = grid.move(enPos.pos, 1, 0)
        assertEquals("${AegisSettingsNav.GEN_LANG_PREFIX}fr", grid.nodeIdAt(frPos.pos))

        val downToOverlayToggle = grid.move(langPos.pos, 0, 1)
        assertEquals(AegisSettingsNav.GEN_OVERLAY_ENABLED, grid.nodeIdAt(downToOverlayToggle.pos))

        val downToMusicTab = grid.move(downToOverlayToggle.pos, 0, 1)
        assertEquals(AegisSettingsNav.GEN_TAB_MUSIC, grid.nodeIdAt(downToMusicTab.pos))
        val downToShortcutsTab = grid.move(downToMusicTab.pos, 0, 1)
        assertEquals(AegisSettingsNav.GEN_TAB_SHORTCUTS, grid.nodeIdAt(downToShortcutsTab.pos))
        val downToTasksTab = grid.move(downToShortcutsTab.pos, 0, 1)
        assertEquals(AegisSettingsNav.GEN_TAB_TASKS, grid.nodeIdAt(downToTasksTab.pos))

        val downToMusic = grid.move(downToTasksTab.pos, 0, 1)
        assertEquals("${AegisSettingsNav.GEN_MUSIC_PREFIX}auto", grid.nodeIdAt(downToMusic.pos))
        val musicSquare = grid.move(downToMusic.pos, 1, 0)
        assertEquals("${AegisSettingsNav.GEN_MUSIC_PREFIX}dev.lelonio.square", grid.nodeIdAt(musicSquare.pos))

        val downToDual = grid.move(downToMusic.pos, 0, 1)
        assertEquals(AegisSettingsNav.GEN_DUAL_SCREEN, grid.nodeIdAt(downToDual.pos))

        val backLeft = grid.move(rightJump.pos, -1, 0)
        assertEquals(0, backLeft.pos.pane)
        assertEquals(AegisSettingsNav.GEN_PERM_OVERLAY, grid.nodeIdAt(backLeft.pos))

        val backLeftTop = grid.move(langPos.pos, -1, 0)
        assertEquals(0, backLeftTop.pos.pane)
        assertEquals("${AegisSettingsNav.GEN_FRONTEND_PREFIX}none", grid.nodeIdAt(backLeftTop.pos))

        val allIds = grid.allNodeIds()
        assertTrue(AegisSettingsNav.GEN_PERM_USAGE in allIds)
        assertTrue(AegisSettingsNav.GEN_COCOON_FOLDER in allIds)
        assertTrue(AegisSettingsNav.GEN_PERM_MEDIA in allIds)
    }

    @Test
    fun appLanguageFromId_defaultsToSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromId(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromId("unknown"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromId("en"))
        assertEquals(AppLanguage.FRENCH, AppLanguage.fromId("fr"))
    }

    @Test
    fun singleScreenGrids_omitDualScreenAndTccNodesButKeepBatteryAndIgnoredApps() {
        val gen = AegisSettingsNav.generalGrid(hasSecondaryDisplay = false)
        val genIds = gen.allNodeIds()
        assertFalse(AegisSettingsNav.GEN_DUAL_SCREEN in genIds)
        assertTrue(AegisSettingsNav.GEN_PERM_BATTERY in genIds)

        val ctl = AegisSettingsNav.controlsGrid(showPairReset = false, showTccToggle = false)
        assertFalse(AegisSettingsNav.CTL_TCC in ctl.allNodeIds())

        val sc = AegisSettingsNav.shortcutsGrid(
            globalEnabled = true,
            showA11yBanner = false,
            showReset = false,
            hasSecondaryDisplay = false
        )
        val scIds = sc.allNodeIds()
        assertTrue(AegisSettingsNav.SC_IGNORED_APPS in scIds)
        GlobalShortcutAction.entries.filter { it.requiresDualScreen }.forEach { dual ->
            assertFalse("Expected ${dual.id} hidden in single-screen", "${AegisSettingsNav.SC_ACTION_PREFIX}${dual.id}" in scIds)
        }
        GlobalShortcutAction.entries.filterNot { it.requiresDualScreen }.forEach { single ->
            assertTrue("Expected ${single.id} visible in single-screen", "${AegisSettingsNav.SC_ACTION_PREFIX}${single.id}" in scIds)
        }
    }

    @Test
    fun dualScreenGrids_includeAllDualScreenNodes() {
        val gen = AegisSettingsNav.generalGrid(hasSecondaryDisplay = true)
        assertTrue(AegisSettingsNav.GEN_DUAL_SCREEN in gen.allNodeIds())

        val sc = AegisSettingsNav.shortcutsGrid(
            globalEnabled = true,
            showA11yBanner = false,
            showReset = false,
            hasSecondaryDisplay = true
        )
        val scIds = sc.allNodeIds()
        assertTrue(AegisSettingsNav.SC_IGNORED_APPS in scIds)
        GlobalShortcutAction.entries.forEach { action ->
            assertTrue("${AegisSettingsNav.SC_ACTION_PREFIX}${action.id}" in scIds)
        }
    }

    @Test
    fun appearanceGrid_identifiesSlidersForClickToEdit() {
        val grid = AegisSettingsNav.appearanceGrid(soundPackIds = listOf("aegis_default"))
        assertTrue(grid.isSlider(AegisSettingsNav.APP_SLIDER_BLUR))
        assertTrue(grid.isSlider(AegisSettingsNav.APP_SLIDER_DIM))
        assertFalse(grid.isSlider(AegisSettingsNav.APP_SFX_TOGGLE))

        val blurPos = grid.posOf(AegisSettingsNav.APP_SLIDER_BLUR)
        val leftPane = grid.move(blurPos, -1, 0)
        assertEquals(0, leftPane.pos.pane)
    }

    @Test
    fun shortcutsGrid_containsToggleScreenFocusWithDefaultHomeStart() {
        val grid = AegisSettingsNav.shortcutsGrid(
            globalEnabled = true,
            showA11yBanner = false,
            showReset = false,
            hasSecondaryDisplay = true
        )
        val focusId = "${AegisSettingsNav.SC_ACTION_PREFIX}${GlobalShortcutAction.TOGGLE_SCREEN_FOCUS.id}"
        val pos = grid.posOf(focusId)
        assertEquals(focusId, grid.nodeIdAt(pos))

        val def = GlobalShortcutsCodec.defaultFor(GlobalShortcutAction.TOGGLE_SCREEN_FOCUS)
        assertEquals(ShortcutModifier.HOME, def.modifier)
        assertEquals(ShortcutTrigger.START, def.trigger)
        assertTrue(def.enabled)
    }

    @Test
    fun modularOverlayAndTabs_hideOverlayNodesWhenDisabled() {
        val disabledGrid = AegisSettingsNav.generalGrid(
            hasSecondaryDisplay = true,
            musicPlayerIds = listOf("dev.lelonio.square"),
            overlayEnabled = false
        )
        val ids = disabledGrid.allNodeIds()
        assertTrue(AegisSettingsNav.GEN_OVERLAY_ENABLED in ids)
        assertFalse(AegisSettingsNav.GEN_TAB_MUSIC in ids)
        assertFalse(AegisSettingsNav.GEN_TAB_SHORTCUTS in ids)
        assertFalse(AegisSettingsNav.GEN_TAB_TASKS in ids)
        assertFalse(AegisSettingsNav.GEN_DUAL_SCREEN in ids)
        assertTrue(AegisSettingsNav.GEN_REPLAY_GUIDE in ids)

        assertEquals(
            listOf(OverlayTab.NOW_PLAYING, OverlayTab.MUSIC, OverlayTab.QUICK_LAUNCH, OverlayTab.TASK_MANAGER),
            OverlayConfig().enabledOverlayTabs()
        )
        assertEquals(
            listOf(OverlayTab.NOW_PLAYING, OverlayTab.QUICK_LAUNCH),
            OverlayConfig(showMusicTab = false, showShortcutsTab = true, showTasksTab = false).enabledOverlayTabs()
        )
        assertEquals(
            listOf(OverlayTab.NOW_PLAYING),
            OverlayConfig(showMusicTab = false, showShortcutsTab = false, showTasksTab = false).enabledOverlayTabs()
        )
    }

    @Test
    fun dialogNavigation_movesSafelyAcrossAllRows() {
        assertEquals(listOf(1, 6, 4, 4, 4, 4, 4, 2), AegisSettingsNav.dialogRowSizes())
        assertEquals(ShortcutTrigger.entries.size, AegisSettingsNav.dialogRowSizes().subList(2, 7).sum())

        val modRight = AegisSettingsNav.moveDialog(1, 5, 1, 0)
        assertEquals(1 to 5, modRight)

        val toTriggers = AegisSettingsNav.moveDialog(1, 5, 0, 1)
        assertEquals(2 to 3, toTriggers)

        val toButtons = AegisSettingsNav.moveDialog(6, 3, 0, 1)
        assertEquals(7 to 1, toButtons)
    }
}
