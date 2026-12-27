package com.thor.silkoverlay.system

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import com.thor.silkoverlay.R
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
    @StringRes val labelRes: Int? = null
) {
    DYNAMIC("dynamic", "Dynamique", 0xFF76D788, 0xFF57A0FF, isDynamic = true, labelRes = R.string.accent_dynamic),
    FRESH("fresh", "Fresh", 0xFF76D788, 0xFF00D0B8),
    SILK_DAWN("silk", "Aube", 0xFFFFC2A2, 0xFFFF8820, labelRes = R.string.accent_silk),
    HONEY("honey", "Honey", 0xFFFFD27E, 0xFFF89100),
    SUNFLOWER("sunflower", "Sunflower", 0xFFFED6AD, 0xFFF3B817),
    CORAL("coral", "Coral", 0xFFF890B6, 0xFFFF5757),
    SAKURA("sakura", "Sakura", 0xFFFFAFCC, 0xFFEC4899),
    EMERALD("emerald", "Emerald", 0xFF6EE7B7, 0xFF059669),
    BREEZE("breeze", "Breeze", 0xFF90CCF8, 0xFF57A0FF),
    OCEAN("ocean", "Ocean", 0xFF8389FA, 0xFF3140E4),
    WISTERIA("wisteria", "Wisteria", 0xFF86A7FD, 0xFF8037FF),
    SLATE("slate", "Slate", 0xFF848C98, 0xFF565E69);

    companion object {
        fun fromId(id: String?): CocoonAccentPalette =
            entries.firstOrNull { it.id == id } ?: FRESH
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
    val accentPalette: CocoonAccentPalette = CocoonAccentPalette.FRESH,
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
    val cocoonFolderPath: String = ""
) {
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
        cocoonFolderPath = prefs.getString(KEY_COCOON_FOLDER_PATH, null)?.trim().orEmpty()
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
    }
}
