package com.thor.silkoverlay.ui.settings

import com.thor.silkoverlay.system.CocoonAccentPalette
import com.thor.silkoverlay.system.GlobalShortcutAction

/**
 * Pure, JVM-testable 2D controller navigation grids for Aegis Settings,
 * ShortcutEditorDialog, and AegisWalkthroughScreen.
 */
data class SettingsGridPos(
    val pane: Int,
    val row: Int,
    val col: Int
)

data class SettingsMoveResult(
    val pos: SettingsGridPos,
    val focusTopBar: Boolean = false
)

class SettingsPaneGrid(
    val panes: List<List<List<String>>>,
    val sliderNodeIds: Set<String> = emptySet()
) {
    fun firstNodeId(): String = panes.first().first().first()

    fun nodeIdAt(pos: SettingsGridPos): String {
        val p = pos.pane.coerceIn(0, panes.lastIndex)
        val rows = panes[p]
        val r = pos.row.coerceIn(0, rows.lastIndex)
        val cols = rows[r]
        val c = pos.col.coerceIn(0, cols.lastIndex)
        return cols[c]
    }

    fun posOf(nodeId: String?): SettingsGridPos {
        if (nodeId != null) {
            panes.forEachIndexed { p, rows ->
                rows.forEachIndexed { r, cols ->
                    val c = cols.indexOf(nodeId)
                    if (c >= 0) return SettingsGridPos(p, r, c)
                }
            }
        }
        return SettingsGridPos(0, 0, 0)
    }

    fun isSlider(nodeId: String): Boolean = nodeId in sliderNodeIds

    fun move(current: SettingsGridPos, dx: Int, dy: Int): SettingsMoveResult {
        val p = current.pane.coerceIn(0, panes.lastIndex)
        val rows = panes[p]
        val r = current.row.coerceIn(0, rows.lastIndex)
        val cols = rows[r]
        val c = current.col.coerceIn(0, cols.lastIndex)

        if (dy < 0) {
            return if (r == 0) {
                SettingsMoveResult(SettingsGridPos(p, 0, c), focusTopBar = true)
            } else {
                val targetRow = r - 1
                val targetCol = c.coerceIn(0, panes[p][targetRow].lastIndex)
                SettingsMoveResult(SettingsGridPos(p, targetRow, targetCol))
            }
        }

        if (dy > 0) {
            val targetRow = (r + 1).coerceAtMost(rows.lastIndex)
            val targetCol = c.coerceIn(0, panes[p][targetRow].lastIndex)
            return SettingsMoveResult(SettingsGridPos(p, targetRow, targetCol))
        }

        if (dx > 0) {
            return if (c < cols.lastIndex) {
                SettingsMoveResult(SettingsGridPos(p, r, c + 1))
            } else if (p < panes.lastIndex) {
                val nextPaneRows = panes[p + 1]
                val nextRow = r.coerceIn(0, nextPaneRows.lastIndex)
                SettingsMoveResult(SettingsGridPos(p + 1, nextRow, 0))
            } else {
                SettingsMoveResult(SettingsGridPos(p, r, c))
            }
        }

        if (dx < 0) {
            return if (c > 0) {
                SettingsMoveResult(SettingsGridPos(p, r, c - 1))
            } else if (p > 0) {
                val prevPaneRows = panes[p - 1]
                val prevRow = r.coerceIn(0, prevPaneRows.lastIndex)
                SettingsMoveResult(SettingsGridPos(p - 1, prevRow, prevPaneRows[prevRow].lastIndex))
            } else {
                SettingsMoveResult(SettingsGridPos(p, r, c))
            }
        }

        return SettingsMoveResult(SettingsGridPos(p, r, c))
    }
}

object AegisSettingsNav {
    const val TOP_BAR_TESTER = 4

    // General tab node IDs
    const val GEN_PERM_A11Y = "gen_perm_a11y"
    const val GEN_PERM_OVERLAY = "gen_perm_overlay"
    const val GEN_PERM_USAGE = "gen_perm_usage"
    const val GEN_PERM_WRITE = "gen_perm_write"
    const val GEN_PERM_FILES = "gen_perm_files"
    const val GEN_COCOON_FOLDER = "gen_cocoon_folder"
    const val GEN_FRONTEND_PREFIX = "gen_frontend_"
    const val GEN_PERM_BATTERY = "gen_perm_battery"
    const val GEN_PERM_MEDIA = "gen_perm_media"
    const val GEN_OVERLAY_ENABLED = "gen_overlay_enabled"
    const val GEN_TAB_MUSIC = "gen_tab_music"
    const val GEN_TAB_SHORTCUTS = "gen_tab_shortcuts"
    const val GEN_TAB_TASKS = "gen_tab_tasks"
    const val GEN_DUAL_SCREEN = "gen_dual_screen"
    const val GEN_CONFIRM_HOME = "gen_confirm_home"
    const val GEN_CONFIRM_QUIT = "gen_confirm_quit"
    const val GEN_REPLAY_GUIDE = "gen_replay_guide"
    const val GEN_LANG_PREFIX = "gen_lang_"
    const val GEN_MUSIC_PREFIX = "gen_music_"

    // Controls tab node IDs
    const val CTL_MODE_PREFIX = "ctl_mode_"
    const val CTL_LAUNCHER = "ctl_launcher"
    const val CTL_TCC = "ctl_tcc"
    const val CTL_SWAP_AB = "ctl_swap_ab"
    const val CTL_STEP_PREFIX = "ctl_step_"
    const val CTL_PAIR_RESET = "ctl_pair_reset"
    const val CTL_PAIR_PREFIX = "ctl_pair_"

    // Shortcuts tab node IDs
    const val SC_MASTER = "sc_master"
    const val SC_ENABLE_A11Y = "sc_enable_a11y"
    const val SC_IGNORED_APPS = "sc_ignored_apps"
    const val SC_RESET = "sc_reset"
    const val SC_ACTION_PREFIX = "sc_action_"

    // Appearance tab node IDs
    const val APP_THEME_PREFIX = "app_theme_"
    const val APP_ACCENT_DYNAMIC = "app_accent_dynamic"
    const val APP_ACCENT_PREFIX = "app_accent_"
    const val APP_SURFACE_PREFIX = "app_surface_"
    const val APP_SLIDER_BLUR = "app_slider_blur"
    const val APP_SLIDER_DIM = "app_slider_dim"
    const val APP_SLIDER_RIM = "app_slider_rim"
    const val APP_CURSOR_PREFIX = "app_cursor_"
    const val APP_SLIDER_CURSOR_W = "app_slider_cursor_w"
    const val APP_CORNER_PREFIX = "app_corner_"
    const val APP_BACKDROP_PREFIX = "app_backdrop_"
    const val APP_ANIM_PREFIX = "app_anim_"
    const val APP_LEGEND_TOGGLE = "app_legend_toggle"
    const val APP_CLOCK24_TOGGLE = "app_clock24_toggle"
    const val APP_PRESET_COPY = "app_preset_copy"
    const val APP_PRESET_IMPORT = "app_preset_import"
    const val APP_SFX_TOGGLE = "app_sfx_toggle"
    const val APP_SFX_PACK_PREFIX = "app_sfx_pack_"
    const val APP_SFX_TEST = "app_sfx_test"

    fun generalGrid(
        hasSecondaryDisplay: Boolean = true,
        musicPlayerIds: List<String> = emptyList(),
        overlayEnabled: Boolean = true,
        showMusicTab: Boolean = true
    ): SettingsPaneGrid {
        val left = listOf(
            listOf("${GEN_FRONTEND_PREFIX}cocoon", "${GEN_FRONTEND_PREFIX}es_de", "${GEN_FRONTEND_PREFIX}iisu", "${GEN_FRONTEND_PREFIX}none"),
            listOf(GEN_PERM_A11Y, GEN_PERM_OVERLAY),
            listOf(GEN_PERM_USAGE, GEN_PERM_WRITE),
            listOf(GEN_PERM_FILES, GEN_COCOON_FOLDER),
            listOf(GEN_PERM_BATTERY, GEN_PERM_MEDIA)
        )
        val right = buildList {
            add(listOf("${GEN_LANG_PREFIX}system", "${GEN_LANG_PREFIX}en", "${GEN_LANG_PREFIX}fr"))
            add(listOf(GEN_OVERLAY_ENABLED))
            if (overlayEnabled) {
                add(listOf(GEN_TAB_MUSIC))
                add(listOf(GEN_TAB_SHORTCUTS))
                add(listOf(GEN_TAB_TASKS))
                if (showMusicTab && musicPlayerIds.isNotEmpty()) {
                    val allSources = listOf("auto") + musicPlayerIds
                    allSources.chunked(3).forEach { chunk ->
                        add(chunk.map { "$GEN_MUSIC_PREFIX$it" })
                    }
                }
                if (hasSecondaryDisplay) add(listOf(GEN_DUAL_SCREEN))
                add(listOf(GEN_CONFIRM_HOME))
                add(listOf(GEN_CONFIRM_QUIT))
            }
            add(listOf(GEN_REPLAY_GUIDE))
        }
        return SettingsPaneGrid(listOf(left, right))
    }

    fun controlsGrid(
        showPairReset: Boolean,
        showTccToggle: Boolean = true
    ): SettingsPaneGrid {
        val left = buildList {
            add(listOf("${CTL_MODE_PREFIX}single", "${CTL_MODE_PREFIX}double", "${CTL_MODE_PREFIX}long"))
            add(listOf(CTL_LAUNCHER))
            if (showTccToggle) add(listOf(CTL_TCC))
            add(listOf(CTL_SWAP_AB))
        }
        val right = buildList {
            add(listOf("${CTL_STEP_PREFIX}2", "${CTL_STEP_PREFIX}5", "${CTL_STEP_PREFIX}10"))
            if (showPairReset) add(listOf(CTL_PAIR_RESET))
            add(listOf("${CTL_PAIR_PREFIX}VOLUME_l1_r1", "${CTL_PAIR_PREFIX}VOLUME_l2_r2", "${CTL_PAIR_PREFIX}VOLUME_select_start"))
            add(listOf("${CTL_PAIR_PREFIX}BRIGHTNESS_l1_r1", "${CTL_PAIR_PREFIX}BRIGHTNESS_l2_r2", "${CTL_PAIR_PREFIX}BRIGHTNESS_select_start"))
            add(listOf("${CTL_PAIR_PREFIX}TABS_l1_r1", "${CTL_PAIR_PREFIX}TABS_l2_r2", "${CTL_PAIR_PREFIX}TABS_select_start"))
        }
        return SettingsPaneGrid(listOf(left, right))
    }

    fun shortcutsGrid(
        globalEnabled: Boolean,
        showA11yBanner: Boolean,
        showReset: Boolean,
        hasSecondaryDisplay: Boolean = true
    ): SettingsPaneGrid {
        val rows = buildList {
            add(listOf(SC_MASTER))
            if (globalEnabled) {
                if (showA11yBanner) add(listOf(SC_ENABLE_A11Y))
                add(listOf(SC_IGNORED_APPS))
                if (showReset) add(listOf(SC_RESET))
                GlobalShortcutAction.entries
                    .filter { hasSecondaryDisplay || !it.requiresDualScreen }
                    .groupBy { it.category }
                    .values
                    .forEach { actions ->
                        actions.chunked(2).forEach { pair ->
                            add(pair.map { "$SC_ACTION_PREFIX${it.id}" })
                        }
                    }
            }
        }
        return SettingsPaneGrid(listOf(rows))
    }

    fun appearanceGrid(soundPackIds: List<String>): SettingsPaneGrid {
        val staticAccents = CocoonAccentPalette.entries.filterNot { it.isDynamic }.map { "$APP_ACCENT_PREFIX${it.id}" }
        val left = buildList {
            add(listOf("${APP_THEME_PREFIX}dark", "${APP_THEME_PREFIX}oled", "${APP_THEME_PREFIX}light"))
            add(listOf(APP_ACCENT_DYNAMIC))
            staticAccents.chunked(6).forEach { add(it) }
            add(listOf("${APP_SURFACE_PREFIX}glass", "${APP_SURFACE_PREFIX}solid"))
            add(listOf("${APP_CORNER_PREFIX}compact", "${APP_CORNER_PREFIX}standard", "${APP_CORNER_PREFIX}rounded"))
            add(listOf("${APP_BACKDROP_PREFIX}live_blur", "${APP_BACKDROP_PREFIX}game_hero", "${APP_BACKDROP_PREFIX}oled_black"))
            add(listOf(APP_PRESET_COPY, APP_PRESET_IMPORT))
        }
        val right = buildList {
            add(listOf(APP_SLIDER_BLUR))
            add(listOf(APP_SLIDER_DIM))
            add(listOf(APP_SLIDER_RIM))
            add(listOf("${APP_CURSOR_PREFIX}static", "${APP_CURSOR_PREFIX}animated", "${APP_CURSOR_PREFIX}glow"))
            add(listOf(APP_SLIDER_CURSOR_W))
            add(listOf("${APP_ANIM_PREFIX}normal", "${APP_ANIM_PREFIX}fast", "${APP_ANIM_PREFIX}instant"))
            add(listOf(APP_LEGEND_TOGGLE))
            add(listOf(APP_CLOCK24_TOGGLE))
            add(listOf(APP_SFX_TOGGLE))
            soundPackIds.chunked(2).forEach { chunk ->
                add(chunk.map { "$APP_SFX_PACK_PREFIX$it" })
            }
            add(listOf(APP_SFX_TEST))
        }
        return SettingsPaneGrid(
            panes = listOf(left, right),
            sliderNodeIds = setOf(APP_SLIDER_BLUR, APP_SLIDER_DIM, APP_SLIDER_RIM, APP_SLIDER_CURSOR_W)
        )
    }

    fun gridForTab(
        tab: AegisSettingsTab,
        showPairReset: Boolean,
        globalShortcutsEnabled: Boolean,
        showA11yBanner: Boolean,
        showShortcutsReset: Boolean,
        soundPackIds: List<String>,
        hasSecondaryDisplay: Boolean = true,
        showTccToggle: Boolean = true,
        musicPlayerIds: List<String> = emptyList(),
        overlayEnabled: Boolean = true,
        showMusicTab: Boolean = true
    ): SettingsPaneGrid = when (tab) {
        AegisSettingsTab.GENERAL -> generalGrid(hasSecondaryDisplay, musicPlayerIds, overlayEnabled, showMusicTab)
        AegisSettingsTab.CONTROLS -> controlsGrid(showPairReset, showTccToggle)
        AegisSettingsTab.SHORTCUTS -> shortcutsGrid(globalShortcutsEnabled, showA11yBanner, showShortcutsReset, hasSecondaryDisplay)
        AegisSettingsTab.APPEARANCE -> appearanceGrid(soundPackIds)
    }

    /**
     * Pure grid for ShortcutEditorDialog:
     * Row 0: [0] Enabled toggle
     * Row 1: [0..5] 6 modifiers
     * Row 2..6: [0..3] 20 triggers (4 per row so combo labels never truncate)
     * Row 7: [0] Cancel | [1] Save
     */
    fun dialogRowSizes(): List<Int> = listOf(1, 6, 4, 4, 4, 4, 4, 2)

    fun moveDialog(row: Int, col: Int, dx: Int, dy: Int): Pair<Int, Int> {
        val sizes = dialogRowSizes()
        val r = row.coerceIn(0, sizes.lastIndex)
        val c = col.coerceIn(0, sizes[r] - 1)
        if (dy != 0) {
            val nextR = (r + dy).coerceIn(0, sizes.lastIndex)
            val nextC = c.coerceIn(0, sizes[nextR] - 1)
            return nextR to nextC
        }
        if (dx != 0) {
            val nextC = (c + dx).coerceIn(0, sizes[r] - 1)
            return r to nextC
        }
        return r to c
    }
}
