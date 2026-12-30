package com.thor.silkoverlay.system

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import com.thor.silkoverlay.R
import com.thor.silkoverlay.cocoon.FrontendType
import com.thor.silkoverlay.music.MusicPlayerDiscovery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class HomeActivationMode(
    val id: String,
    val label: String,
    val shortHint: String,
    @StringRes val labelRes: Int,
    @StringRes val shortHintRes: Int
) {
    SINGLE_PRESS("single", "Appui simple", "1× Home ouvre l'overlay", R.string.mode_single_label, R.string.mode_single_hint),
    DOUBLE_PRESS("double", "Double appui", "2× Home rapide ouvre l'overlay", R.string.mode_double_label, R.string.mode_double_hint),
    LONG_PRESS("long", "Appui long", "Maintenir Home (420 ms) ouvre l'overlay", R.string.mode_long_label, R.string.mode_long_hint);

    companion object {
        fun fromId(id: String?): HomeActivationMode =
            entries.firstOrNull { it.id == id } ?: SINGLE_PRESS
    }
}

enum class CocoonThemeMode(
    val id: String,
    val label: String,
    @StringRes val labelRes: Int
) {
    METAMORPHOSIS_DARK("dark", "Sombre", R.string.theme_dark),
    TRUE_OLED("oled", "OLED Pur", R.string.theme_oled),
    FLOAT_LIGHT("light", "Clair", R.string.theme_light);

    companion object {
        fun fromId(id: String?): CocoonThemeMode =
            entries.firstOrNull { it.id == id } ?: METAMORPHOSIS_DARK
    }
}

enum class CocoonAccentPalette(
    val id: String,
    val label: String,
    val startHex: Long,
    val endHex: Long,
    val isDynamic: Boolean = false,
    val isCustom: Boolean = false,
    @StringRes val labelRes: Int? = null
) {
    DYNAMIC("dynamic", "Dynamic", 0xFF76D788, 0xFF57A0FF, isDynamic = true, labelRes = R.string.accent_dynamic),
    CORAL("coral", "Coral", 0xFFF47A82, 0xFFE04856),
    TANGERINE("tangerine", "Tangerine", 0xFFF8A960, 0xFFEA7324),
    GOLD("gold", "Gold", 0xFFF6D365, 0xFFE5A91E),
    MINT("mint", "Mint", 0xFF6EE2AE, 0xFF18B884),
    SKY("sky", "Sky", 0xFF84C2FC, 0xFF3A8BF5),
    COBALT("cobalt", "Cobalt", 0xFF7288FA, 0xFF3E56E8),
    VIOLET("violet", "Violet", 0xFF967CFA, 0xFF6944EB),
    ORCHID("orchid", "Orchid", 0xFFE082FA, 0xFFB83EE5),
    SILVER("silver", "Silver", 0xFFDCE0E6, 0xFF9AA2AE),
    SLATE("slate", "Slate", 0xFF88909C, 0xFF565E6A),
    OBSIDIAN("obsidian", "Obsidian", 0xFF454B54, 0xFF24282E),
    CUSTOM("custom", "Custom", 0xFFD480FF, 0xFF9B3BE8, isCustom = true, labelRes = R.string.accent_custom);

    companion object {
        fun fromId(id: String?): CocoonAccentPalette = when (id?.lowercase()) {
            "fresh", "emerald" -> MINT
            "silk", "honey" -> TANGERINE
            "sunflower" -> GOLD
            "sakura" -> ORCHID
            "breeze" -> SKY
            "ocean" -> COBALT
            "wisteria" -> VIOLET
            else -> entries.firstOrNull { it.id == id } ?: MINT
        }
    }
}

enum class SurfaceMaterial(val id: String, @StringRes val labelRes: Int) {
    GLASS("glass", R.string.look_surface_glass),
    SOLID("solid", R.string.look_surface_solid);

    companion object {
        fun fromId(id: String?): SurfaceMaterial =
            entries.firstOrNull { it.id == id } ?: GLASS
    }
}

enum class FocusCursorStyle(val id: String, @StringRes val labelRes: Int) {
    OUTLINED_STATIC("static", R.string.look_cursor_static),
    OUTLINED_ANIMATED("animated", R.string.look_cursor_animated),
    SOFT_GLOW("glow", R.string.look_cursor_glow);

    companion object {
        fun fromId(id: String?): FocusCursorStyle =
            entries.firstOrNull { it.id == id } ?: OUTLINED_ANIMATED
    }
}

enum class CornerStyle(val id: String, val scale: Float, @StringRes val labelRes: Int) {
    COMPACT("compact", 0.65f, R.string.look_corner_compact),
    STANDARD("standard", 1.0f, R.string.look_corner_standard),
    ROUNDED("rounded", 1.3f, R.string.look_corner_rounded);

    companion object {
        fun fromId(id: String?): CornerStyle =
            entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

enum class OverlayBackdropMode(val id: String, @StringRes val labelRes: Int) {
    LIVE_BLUR("live_blur", R.string.look_backdrop_live),
    GAME_HERO("game_hero", R.string.look_backdrop_hero),
    OLED_BLACK("oled_black", R.string.look_backdrop_oled);

    companion object {
        fun fromId(id: String?): OverlayBackdropMode =
            entries.firstOrNull { it.id == id } ?: LIVE_BLUR
    }
}

enum class AnimationSpeed(val id: String, val enterMs: Int, val exitMs: Int, @StringRes val labelRes: Int) {
    NORMAL("normal", 190, 130, R.string.look_anim_normal),
    FAST("fast", 100, 75, R.string.look_anim_fast),
    INSTANT("instant", 0, 0, R.string.look_anim_instant);

    companion object {
        fun fromId(id: String?): AnimationSpeed =
            entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

object ThemePresetCodec {
    private const val PREFIX = "AEGIS-1:"

    fun encode(config: OverlayConfig): String {
        val hex = config.customAccentHex.trim().removePrefix("#").uppercase().padStart(6, '0').take(6)
        return buildString {
            append(PREFIX)
            append(config.themeMode.id).append('|')
            append(config.accentPalette.id).append('|')
            append(hex).append('|')
            append(config.surfaceMaterial.id).append('|')
            append(config.blurRadiusPx).append('|')
            append(config.dimPercent).append('|')
            append(config.rimHighlightPercent).append('|')
            append(config.focusCursorStyle.id).append('|')
            append(config.cursorThicknessPercent).append('|')
            append(config.cornerStyle.id).append('|')
            append(config.backdropMode.id).append('|')
            append(config.animationSpeed.id)
        }
    }

    fun apply(raw: String, base: OverlayConfig): OverlayConfig? {
        val clean = raw.trim()
        if (!clean.startsWith(PREFIX)) return null
        val parts = clean.removePrefix(PREFIX).split('|')
        if (parts.size < 12) return null
        val hexParsed = AccentColorExtractor.parseHexColor(parts[2]) ?: return null
        return base.copy(
            themeMode = CocoonThemeMode.fromId(parts[0]),
            accentPalette = CocoonAccentPalette.fromId(parts[1]),
            customAccentHex = AccentColorExtractor.formatHexColor(hexParsed),
            surfaceMaterial = SurfaceMaterial.fromId(parts[3]),
            blurRadiusPx = (parts[4].toIntOrNull() ?: base.blurRadiusPx).coerceIn(0, 48),
            dimPercent = (parts[5].toIntOrNull() ?: base.dimPercent).coerceIn(10, 65),
            rimHighlightPercent = (parts[6].toIntOrNull() ?: base.rimHighlightPercent).coerceIn(0, 100),
            focusCursorStyle = FocusCursorStyle.fromId(parts[7]),
            cursorThicknessPercent = (parts[8].toIntOrNull() ?: base.cursorThicknessPercent).coerceIn(50, 150),
            cornerStyle = CornerStyle.fromId(parts[9]),
            backdropMode = OverlayBackdropMode.fromId(parts[10]),
            animationSpeed = AnimationSpeed.fromId(parts[11])
        )
    }
}

enum class ControlButtonPair(
    val id: String,
    val label: String,
    val leftGlyph: String,
    val rightGlyph: String
) {
    L1_R1("l1_r1", "L1 / R1", "L1", "R1"),
    L2_R2("l2_r2", "L2 / R2", "L2", "R2"),
    SELECT_START("select_start", "Select / Start", "Select", "Start");

    val leftButton: ShoulderButton
        get() = when (this) {
            L1_R1 -> ShoulderButton.L1
            L2_R2 -> ShoulderButton.L2
            SELECT_START -> ShoulderButton.SELECT
        }

    val rightButton: ShoulderButton
        get() = when (this) {
            L1_R1 -> ShoulderButton.R1
            L2_R2 -> ShoulderButton.R2
            SELECT_START -> ShoulderButton.START
        }

    companion object {
        fun fromId(id: String?): ControlButtonPair? = entries.firstOrNull { it.id == id }
    }
}

enum class PairAssignableFunction(val label: String, @StringRes val labelRes: Int) {
    VOLUME("Volume", R.string.pair_volume),
    BRIGHTNESS("Luminosité", R.string.pair_brightness),
    TABS("Onglets", R.string.pair_tabs)
}

data class OverlayConfig(
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val activationMode: HomeActivationMode = HomeActivationMode.SINGLE_PRESS,
    val interceptOnLauncher: Boolean = true,
    val listenAynTccButton: Boolean = false,
    val themeMode: CocoonThemeMode = CocoonThemeMode.METAMORPHOSIS_DARK,
    val accentPalette: CocoonAccentPalette = CocoonAccentPalette.MINT,
    val customAccentHex: String = "#B64CF2",
    val surfaceMaterial: SurfaceMaterial = SurfaceMaterial.GLASS,
    val rimHighlightPercent: Int = 65,
    val focusCursorStyle: FocusCursorStyle = FocusCursorStyle.OUTLINED_ANIMATED,
    val cursorThicknessPercent: Int = 100,
    val cornerStyle: CornerStyle = CornerStyle.STANDARD,
    val backdropMode: OverlayBackdropMode = OverlayBackdropMode.LIVE_BLUR,
    val showControllerLegend: Boolean = true,
    val use24HourClock: Boolean = true,
    val animationSpeed: AnimationSpeed = AnimationSpeed.NORMAL,
    val blurRadiusPx: Int = 22,
    val dimPercent: Int = 28,
    val stepPercent: Int = 5,
    val swapConfirmCancel: Boolean = false,
    val confirmOnGoHome: Boolean = true,
    val confirmOnQuitGame: Boolean = true,
    val hasCompletedOnboarding: Boolean = false,
    val dualScreenOverlayEnabled: Boolean = true,
    val pinnedAppPackages: List<String> = emptyList(),
    val hasSeededPinnedApps: Boolean = false,
    val volumePair: ControlButtonPair = ControlButtonPair.L1_R1,
    val brightnessPair: ControlButtonPair = ControlButtonPair.L2_R2,
    val tabsPair: ControlButtonPair = ControlButtonPair.SELECT_START,
    val uiSoundsEnabled: Boolean = true,
    val soundPackId: String = CocoonSoundEngine.DEFAULT_PACK_ID,
    val preferredMusicPackage: String = MusicPlayerDiscovery.AUTO_PACKAGE,
    val globalShortcutsEnabled: Boolean = true,
    val globalShortcuts: List<GlobalShortcutBinding> = GlobalShortcutsCodec.defaults(),
    val ignoredShortcutPackages: Set<String> = emptySet(),
    val cocoonFolderPath: String = "",
    val frontendType: FrontendType = FrontendType.COCOON,
    val overlayEnabled: Boolean = true,
    val showMusicTab: Boolean = true,
    val showShortcutsTab: Boolean = true,
    val showTasksTab: Boolean = true
) {
    fun enabledOverlayTabs(): List<com.thor.silkoverlay.ui.overlay.OverlayTab> = buildList {
        add(com.thor.silkoverlay.ui.overlay.OverlayTab.NOW_PLAYING)
        if (showMusicTab) add(com.thor.silkoverlay.ui.overlay.OverlayTab.MUSIC)
        if (showShortcutsTab) add(com.thor.silkoverlay.ui.overlay.OverlayTab.QUICK_LAUNCH)
        if (showTasksTab) add(com.thor.silkoverlay.ui.overlay.OverlayTab.TASK_MANAGER)
    }
    fun toggleIgnoredShortcutPackage(pkg: String): OverlayConfig {
        val clean = pkg.trim()
        if (clean.isEmpty()) return this
        val next = ignoredShortcutPackages.toMutableSet()
        if (!next.add(clean)) next.remove(clean)
        return copy(ignoredShortcutPackages = next)
    }
    fun bindingFor(action: GlobalShortcutAction): GlobalShortcutBinding =
        globalShortcuts.firstOrNull { it.action == action } ?: GlobalShortcutsCodec.defaultFor(action)

    fun withShortcut(updated: GlobalShortcutBinding): OverlayConfig {
        val list = GlobalShortcutAction.entries.map { action ->
            if (action == updated.action) updated else bindingFor(action)
        }
        return copy(globalShortcuts = list)
    }

    fun hasDefaultGlobalShortcuts(): Boolean =
        globalShortcuts == GlobalShortcutsCodec.defaults()

    fun resetGlobalShortcuts(): OverlayConfig =
        copy(globalShortcuts = GlobalShortcutsCodec.defaults())

    fun pairFor(function: PairAssignableFunction): ControlButtonPair = when (function) {
        PairAssignableFunction.VOLUME -> volumePair
        PairAssignableFunction.BRIGHTNESS -> brightnessPair
        PairAssignableFunction.TABS -> tabsPair
    }

    /**
     * Assigns [newPair] to [function] while guaranteeing a strict 1-to-1 bijection across
     * {L1_R1, L2_R2, SELECT_START} by swapping with whichever function previously owned [newPair].
     */
    fun withAssignedPair(
        function: PairAssignableFunction,
        newPair: ControlButtonPair
    ): OverlayConfig {
        val current = pairFor(function)
        if (current == newPair) return this
        var v = volumePair
        var b = brightnessPair
        var t = tabsPair
        if (v == newPair) v = current
        if (b == newPair) b = current
        if (t == newPair) t = current
        when (function) {
            PairAssignableFunction.VOLUME -> v = newPair
            PairAssignableFunction.BRIGHTNESS -> b = newPair
            PairAssignableFunction.TABS -> t = newPair
        }
        return copy(volumePair = v, brightnessPair = b, tabsPair = t)
    }

    fun hasDefaultButtonPairs(): Boolean =
        volumePair == ControlButtonPair.L1_R1 &&
            brightnessPair == ControlButtonPair.L2_R2 &&
            tabsPair == ControlButtonPair.SELECT_START

    fun resetButtonPairs(): OverlayConfig = copy(
        volumePair = ControlButtonPair.L1_R1,
        brightnessPair = ControlButtonPair.L2_R2,
        tabsPair = ControlButtonPair.SELECT_START
    )

    fun normalizeButtonPairs(): OverlayConfig {
        val used = LinkedHashSet<ControlButtonPair>()
        val pool = ControlButtonPair.entries
        fun pick(preferred: ControlButtonPair): ControlButtonPair {
            val chosen = if (preferred !in used) preferred else pool.first { it !in used }
            used.add(chosen)
            return chosen
        }
        val v = pick(volumePair)
        val b = pick(brightnessPair)
        val t = pick(tabsPair)
        return copy(volumePair = v, brightnessPair = b, tabsPair = t)
    }
}

class OverlayPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(readConfig())
    val config: StateFlow<OverlayConfig> = _config.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _config.value = readConfig()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun readConfig(): OverlayConfig = OverlayConfig(
        appLanguage = AppLanguage.fromId(prefs.getString(KEY_APP_LANGUAGE, null)),
        activationMode = HomeActivationMode.fromId(prefs.getString(KEY_ACTIVATION_MODE, null)),
        interceptOnLauncher = prefs.getBoolean(KEY_INTERCEPT_ON_LAUNCHER, true),
        listenAynTccButton = prefs.getBoolean(KEY_LISTEN_TCC_BUTTON, false),
        themeMode = CocoonThemeMode.fromId(prefs.getString(KEY_THEME_MODE, null)),
        accentPalette = CocoonAccentPalette.fromId(prefs.getString(KEY_ACCENT_PALETTE, null)),
        customAccentHex = prefs.getString(KEY_CUSTOM_ACCENT_HEX, null)?.takeIf { AccentColorExtractor.parseHexColor(it) != null } ?: "#B64CF2",
        surfaceMaterial = SurfaceMaterial.fromId(prefs.getString(KEY_SURFACE_MATERIAL, null)),
        rimHighlightPercent = prefs.getInt(KEY_RIM_HIGHLIGHT_PCT, 65).coerceIn(0, 100),
        focusCursorStyle = FocusCursorStyle.fromId(prefs.getString(KEY_FOCUS_CURSOR_STYLE, null)),
        cursorThicknessPercent = prefs.getInt(KEY_CURSOR_THICKNESS_PCT, 100).coerceIn(50, 150),
        cornerStyle = CornerStyle.fromId(prefs.getString(KEY_CORNER_STYLE, null)),
        backdropMode = OverlayBackdropMode.fromId(prefs.getString(KEY_BACKDROP_MODE, null)),
        showControllerLegend = prefs.getBoolean(KEY_SHOW_CONTROLLER_LEGEND, true),
        use24HourClock = prefs.getBoolean(KEY_USE_24H_CLOCK, true),
        animationSpeed = AnimationSpeed.fromId(prefs.getString(KEY_ANIMATION_SPEED, null)),
        blurRadiusPx = prefs.getInt(KEY_BLUR_RADIUS_PX, 22).coerceIn(0, 48),
        dimPercent = prefs.getInt(KEY_DIM_PERCENT, 28).coerceIn(10, 65),
        stepPercent = prefs.getInt(KEY_STEP_PERCENT, 5).let { if (it in setOf(2, 5, 10)) it else 5 },
        swapConfirmCancel = prefs.getBoolean(KEY_SWAP_CONFIRM_CANCEL, false),
        confirmOnGoHome = prefs.getBoolean(KEY_CONFIRM_GO_HOME, true),
        confirmOnQuitGame = prefs.getBoolean(KEY_CONFIRM_QUIT_GAME, true),
        hasCompletedOnboarding = prefs.getBoolean(KEY_ONBOARDING_DONE, false),
        dualScreenOverlayEnabled = prefs.getBoolean(KEY_DUAL_SCREEN_OVERLAY, true),
        pinnedAppPackages = prefs.getString(KEY_PINNED_APPS, null)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty(),
        hasSeededPinnedApps = prefs.getBoolean(KEY_PINNED_APPS_SEEDED, false),
        volumePair = ControlButtonPair.fromId(prefs.getString(KEY_VOLUME_PAIR, null)) ?: ControlButtonPair.L1_R1,
        brightnessPair = ControlButtonPair.fromId(prefs.getString(KEY_BRIGHTNESS_PAIR, null)) ?: ControlButtonPair.L2_R2,
        tabsPair = ControlButtonPair.fromId(prefs.getString(KEY_TABS_PAIR, null)) ?: ControlButtonPair.SELECT_START,
        uiSoundsEnabled = prefs.getBoolean(KEY_UI_SOUNDS_ENABLED, true),
        soundPackId = prefs.getString(KEY_SOUND_PACK_ID, null)?.takeIf { it.isNotBlank() }
            ?: CocoonSoundEngine.DEFAULT_PACK_ID,
        preferredMusicPackage = prefs.getString(KEY_PREFERRED_MUSIC_PACKAGE, null)?.takeIf { it.isNotBlank() }
            ?: MusicPlayerDiscovery.AUTO_PACKAGE,
        globalShortcutsEnabled = prefs.getBoolean(KEY_GLOBAL_SHORTCUTS_ENABLED, true),
        globalShortcuts = GlobalShortcutsCodec.decode(prefs.getString(KEY_GLOBAL_SHORTCUTS, null)),
        ignoredShortcutPackages = prefs.getString(KEY_IGNORED_SHORTCUT_PACKAGES, null)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            .orEmpty(),
        cocoonFolderPath = prefs.getString(KEY_COCOON_FOLDER_PATH, null)?.trim().orEmpty(),
        frontendType = FrontendType.fromId(prefs.getString(KEY_FRONTEND_TYPE, null)),
        overlayEnabled = prefs.getBoolean(KEY_OVERLAY_ENABLED, true),
        showMusicTab = prefs.getBoolean(KEY_SHOW_MUSIC_TAB, true),
        showShortcutsTab = prefs.getBoolean(KEY_SHOW_SHORTCUTS_TAB, true),
        showTasksTab = prefs.getBoolean(KEY_SHOW_TASKS_TAB, true)
    ).normalizeButtonPairs()

    fun update(transform: (OverlayConfig) -> OverlayConfig) {
        val next = transform(_config.value).normalizeButtonPairs()
        prefs.edit()
            .putString(KEY_APP_LANGUAGE, next.appLanguage.id)
            .putString(KEY_ACTIVATION_MODE, next.activationMode.id)
            .putBoolean(KEY_INTERCEPT_ON_LAUNCHER, next.interceptOnLauncher)
            .putBoolean(KEY_LISTEN_TCC_BUTTON, next.listenAynTccButton)
            .putString(KEY_THEME_MODE, next.themeMode.id)
            .putString(KEY_ACCENT_PALETTE, next.accentPalette.id)
            .putString(KEY_CUSTOM_ACCENT_HEX, next.customAccentHex.trim().uppercase())
            .putString(KEY_SURFACE_MATERIAL, next.surfaceMaterial.id)
            .putInt(KEY_RIM_HIGHLIGHT_PCT, next.rimHighlightPercent.coerceIn(0, 100))
            .putString(KEY_FOCUS_CURSOR_STYLE, next.focusCursorStyle.id)
            .putInt(KEY_CURSOR_THICKNESS_PCT, next.cursorThicknessPercent.coerceIn(50, 150))
            .putString(KEY_CORNER_STYLE, next.cornerStyle.id)
            .putString(KEY_BACKDROP_MODE, next.backdropMode.id)
            .putBoolean(KEY_SHOW_CONTROLLER_LEGEND, next.showControllerLegend)
            .putBoolean(KEY_USE_24H_CLOCK, next.use24HourClock)
            .putString(KEY_ANIMATION_SPEED, next.animationSpeed.id)
            .putInt(KEY_BLUR_RADIUS_PX, next.blurRadiusPx.coerceIn(0, 48))
            .putInt(KEY_DIM_PERCENT, next.dimPercent.coerceIn(10, 65))
            .putInt(KEY_STEP_PERCENT, next.stepPercent.let { if (it in setOf(2, 5, 10)) it else 5 })
            .putBoolean(KEY_SWAP_CONFIRM_CANCEL, next.swapConfirmCancel)
            .putBoolean(KEY_CONFIRM_GO_HOME, next.confirmOnGoHome)
            .putBoolean(KEY_CONFIRM_QUIT_GAME, next.confirmOnQuitGame)
            .putBoolean(KEY_ONBOARDING_DONE, next.hasCompletedOnboarding)
            .putBoolean(KEY_DUAL_SCREEN_OVERLAY, next.dualScreenOverlayEnabled)
            .putString(KEY_PINNED_APPS, next.pinnedAppPackages.joinToString(","))
            .putBoolean(KEY_PINNED_APPS_SEEDED, next.hasSeededPinnedApps)
            .putString(KEY_VOLUME_PAIR, next.volumePair.id)
            .putString(KEY_BRIGHTNESS_PAIR, next.brightnessPair.id)
            .putString(KEY_TABS_PAIR, next.tabsPair.id)
            .putBoolean(KEY_UI_SOUNDS_ENABLED, next.uiSoundsEnabled)
            .putString(KEY_SOUND_PACK_ID, next.soundPackId.ifBlank { CocoonSoundEngine.DEFAULT_PACK_ID })
            .putString(KEY_PREFERRED_MUSIC_PACKAGE, next.preferredMusicPackage.ifBlank { MusicPlayerDiscovery.AUTO_PACKAGE })
            .putBoolean(KEY_GLOBAL_SHORTCUTS_ENABLED, next.globalShortcutsEnabled)
            .putString(KEY_GLOBAL_SHORTCUTS, GlobalShortcutsCodec.encode(next.globalShortcuts))
            .putString(
                KEY_IGNORED_SHORTCUT_PACKAGES,
                next.ignoredShortcutPackages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")
            )
            .putString(KEY_COCOON_FOLDER_PATH, next.cocoonFolderPath.trim())
            .putString(KEY_FRONTEND_TYPE, next.frontendType.id)
            .putBoolean(KEY_OVERLAY_ENABLED, next.overlayEnabled)
            .putBoolean(KEY_SHOW_MUSIC_TAB, next.showMusicTab)
            .putBoolean(KEY_SHOW_SHORTCUTS_TAB, next.showShortcutsTab)
            .putBoolean(KEY_SHOW_TASKS_TAB, next.showTasksTab)
            .apply()
        _config.value = next
    }

    fun setPinnedApps(packages: List<String>) {
        val clean = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        update { it.copy(pinnedAppPackages = clean, hasSeededPinnedApps = true) }
    }

    companion object {
        private const val PREFS_NAME = "silk_overlay_prefs"
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_ACTIVATION_MODE = "activation_mode"
        private const val KEY_INTERCEPT_ON_LAUNCHER = "intercept_on_launcher"
        private const val KEY_LISTEN_TCC_BUTTON = "listen_tcc_button"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ACCENT_PALETTE = "accent_palette"
        private const val KEY_BLUR_RADIUS_PX = "blur_radius_px"
        private const val KEY_DIM_PERCENT = "dim_percent"
        private const val KEY_STEP_PERCENT = "step_percent"
        private const val KEY_SWAP_CONFIRM_CANCEL = "swap_confirm_cancel"
        private const val KEY_CONFIRM_GO_HOME = "confirm_on_go_home"
        private const val KEY_CONFIRM_QUIT_GAME = "confirm_on_quit_game"
        private const val KEY_ONBOARDING_DONE = "has_completed_onboarding"
        private const val KEY_DUAL_SCREEN_OVERLAY = "dual_screen_overlay_enabled"
        private const val KEY_PINNED_APPS = "pinned_app_packages"
        private const val KEY_PINNED_APPS_SEEDED = "pinned_app_packages_seeded"
        private const val KEY_VOLUME_PAIR = "button_pair_volume"
        private const val KEY_BRIGHTNESS_PAIR = "button_pair_brightness"
        private const val KEY_TABS_PAIR = "button_pair_tabs"
        private const val KEY_UI_SOUNDS_ENABLED = "ui_sounds_enabled"
        private const val KEY_SOUND_PACK_ID = "sound_pack_id"
        private const val KEY_PREFERRED_MUSIC_PACKAGE = "preferred_music_package"
        private const val KEY_GLOBAL_SHORTCUTS_ENABLED = "global_shortcuts_enabled"
        private const val KEY_GLOBAL_SHORTCUTS = "global_shortcuts_bindings"
        private const val KEY_IGNORED_SHORTCUT_PACKAGES = "ignored_shortcut_packages"
        private const val KEY_COCOON_FOLDER_PATH = "cocoon_folder_path"
        private const val KEY_FRONTEND_TYPE = "frontend_type"
        private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
        private const val KEY_SHOW_MUSIC_TAB = "show_music_tab"
        private const val KEY_SHOW_SHORTCUTS_TAB = "show_shortcuts_tab"
        private const val KEY_SHOW_TASKS_TAB = "show_tasks_tab"
        private const val KEY_CUSTOM_ACCENT_HEX = "custom_accent_hex"
        private const val KEY_SURFACE_MATERIAL = "surface_material"
        private const val KEY_RIM_HIGHLIGHT_PCT = "rim_highlight_percent"
        private const val KEY_FOCUS_CURSOR_STYLE = "focus_cursor_style"
        private const val KEY_CURSOR_THICKNESS_PCT = "cursor_thickness_percent"
        private const val KEY_CORNER_STYLE = "corner_style"
        private const val KEY_BACKDROP_MODE = "overlay_backdrop_mode"
        private const val KEY_SHOW_CONTROLLER_LEGEND = "show_controller_legend"
        private const val KEY_USE_24H_CLOCK = "use_24h_clock"
        private const val KEY_ANIMATION_SPEED = "animation_speed"
    }
}
