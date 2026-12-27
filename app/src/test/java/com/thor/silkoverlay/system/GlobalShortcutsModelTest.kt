package com.thor.silkoverlay.system

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalShortcutsModelTest {

    @Test
    fun requiresDualScreenFlagsAndSingleScreenLabelsAreAccurate() {
        val expectedDual = setOf(
            GlobalShortcutAction.SCREENSHOT_BOTTOM,
            GlobalShortcutAction.SWAP_SCREENS,
            GlobalShortcutAction.TOGGLE_SCREEN_FOCUS,
            GlobalShortcutAction.HOME_BOTTOM,
            GlobalShortcutAction.HOME_BOTH,
            GlobalShortcutAction.QUIT_BOTTOM,
            GlobalShortcutAction.QUIT_BOTH
        )
        val actualDual = GlobalShortcutAction.entries.filter { it.requiresDualScreen }.toSet()
        assertEquals(expectedDual, actualDual)

        assertEquals("Capture d'écran", GlobalShortcutAction.SCREENSHOT_TOP.displayLabel(false))
        assertEquals("Retour à l'accueil", GlobalShortcutAction.HOME_TOP.displayLabel(false))
        assertEquals("Quitter le jeu", GlobalShortcutAction.QUIT_TOP.displayLabel(false))
        assertEquals("Capture Écran Haut", GlobalShortcutAction.SCREENSHOT_TOP.displayLabel(true))
    }

    @Test
    fun toggleIgnoredShortcutPackage_addsAndRemovesCleanly() {
        var cfg = OverlayConfig()
        assertTrue(cfg.ignoredShortcutPackages.isEmpty())

        cfg = cfg.toggleIgnoredShortcutPackage("com.limelight")
        assertEquals(setOf("com.limelight"), cfg.ignoredShortcutPackages)

        cfg = cfg.toggleIgnoredShortcutPackage("  ")
        assertEquals(setOf("com.limelight"), cfg.ignoredShortcutPackages)

        cfg = cfg.toggleIgnoredShortcutPackage("com.limelight")
        assertTrue(cfg.ignoredShortcutPackages.isEmpty())
    }

    @Test
    fun soundEngineNormalizesLegacyDefaultPackId() {
        assertEquals(CocoonSoundEngine.DEFAULT_PACK_ID, CocoonSoundEngine.normalizePackId(null))
        assertEquals(CocoonSoundEngine.DEFAULT_PACK_ID, CocoonSoundEngine.normalizePackId(""))
        assertEquals(CocoonSoundEngine.DEFAULT_PACK_ID, CocoonSoundEngine.normalizePackId("cocoon_default"))
        assertEquals("custom_pack", CocoonSoundEngine.normalizePackId("custom_pack"))
    }

    @Test
    fun disabledEngineForIgnoredApp_passesBackAndTriggersThroughButRoutesHome() {
        val standaloneHome = mutableListOf<Pair<Boolean, Boolean>>()
        val executed = mutableListOf<GlobalShortcutAction>()
        val engine = GlobalShortcutChordEngine(
            schedule = { _, _, _ -> },
            cancel = { _ -> },
            nowMs = { 0L },
            isEnabled = { false },
            bindingsProvider = { GlobalShortcutsCodec.defaults() },
            isOverlayOpen = { false },
            homeModeProvider = { HomeActivationMode.SINGLE_PRESS },
            onExecuteAction = { executed.add(it) },
            onHomeStandaloneEvent = { d, r ->
                standaloneHome.add(d to r)
                true
            },
            onBackShortTapPassthrough = {},
            onHomeQuickTapOpenOverlay = {}
        )

        assertFalse(engine.onKeyEvent(KeyEvent.KEYCODE_BACK, isDown = true))
        assertFalse(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_R1, isDown = true))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_HOME, isDown = true))
        assertEquals(listOf(true to false), standaloneHome)
        assertTrue(executed.isEmpty())
    }
}
