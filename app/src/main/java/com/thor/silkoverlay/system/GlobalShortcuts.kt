package com.thor.silkoverlay.system

import android.view.KeyEvent
import androidx.annotation.StringRes
import com.thor.silkoverlay.R

enum class ShortcutModifier(
    val id: String,
    val label: String,
    val keyCode: Int
) {
    HOME("home", "Home", KeyEvent.KEYCODE_HOME),
    BACK("back", "Back", KeyEvent.KEYCODE_BACK),
    SELECT("select", "Select", KeyEvent.KEYCODE_BUTTON_SELECT),
    START("start", "Start", KeyEvent.KEYCODE_BUTTON_START),
    L3("l3", "L3", KeyEvent.KEYCODE_BUTTON_THUMBL),
    R3("r3", "R3", KeyEvent.KEYCODE_BUTTON_THUMBR);

    companion object {
        fun fromId(id: String?): ShortcutModifier? = entries.firstOrNull { it.id == id }
        fun fromKeyCode(keyCode: Int): ShortcutModifier? = entries.firstOrNull { it.keyCode == keyCode }
    }
}

enum class ShortcutTrigger(
    val id: String,
    val label: String,
    val keyCodes: Set<Int>
) {
    L1("l1", "L1", setOf(KeyEvent.KEYCODE_BUTTON_L1)),
    R1("r1", "R1", setOf(KeyEvent.KEYCODE_BUTTON_R1)),
    L2("l2", "L2", setOf(KeyEvent.KEYCODE_BUTTON_L2)),
    R2("r2", "R2", setOf(KeyEvent.KEYCODE_BUTTON_R2)),
    L1_R1("l1_r1", "L1 + R1", setOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1)),
    L2_R2("l2_r2", "L2 + R2", setOf(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2)),
    L1_L2("l1_l2", "L1 + L2", setOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2)),
    R1_R2("r1_r2", "R1 + R2", setOf(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2)),
    A("a", "A", setOf(KeyEvent.KEYCODE_BUTTON_A)),
    B("b", "B", setOf(KeyEvent.KEYCODE_BUTTON_B)),
    X("x", "X", setOf(KeyEvent.KEYCODE_BUTTON_X)),
    Y("y", "Y", setOf(KeyEvent.KEYCODE_BUTTON_Y)),
    L3("l3", "L3", setOf(KeyEvent.KEYCODE_BUTTON_THUMBL)),
    R3("r3", "R3", setOf(KeyEvent.KEYCODE_BUTTON_THUMBR)),
    SELECT("select", "Select", setOf(KeyEvent.KEYCODE_BUTTON_SELECT)),
    START("start", "Start", setOf(KeyEvent.KEYCODE_BUTTON_START)),
    DPAD_UP("dpad_up", "▲", setOf(KeyEvent.KEYCODE_DPAD_UP)),
    DPAD_DOWN("dpad_down", "▼", setOf(KeyEvent.KEYCODE_DPAD_DOWN)),
    DPAD_LEFT("dpad_left", "◀", setOf(KeyEvent.KEYCODE_DPAD_LEFT)),
    DPAD_RIGHT("dpad_right", "▶", setOf(KeyEvent.KEYCODE_DPAD_RIGHT));

    companion object {
        fun fromId(id: String?): ShortcutTrigger? = entries.firstOrNull { it.id == id }
    }
}

enum class GlobalShortcutAction(
    val id: String,
    val label: String,
    val category: String,
    val repeatable: Boolean = false,
    val requiresDualScreen: Boolean = false
) {
    VOLUME_DOWN("vol_down", "Volume −", "Audio & Affichage", repeatable = true),
    VOLUME_UP("vol_up", "Volume +", "Audio & Affichage", repeatable = true),
    BRIGHTNESS_DOWN("bright_down", "Luminosité −", "Audio & Affichage", repeatable = true),
    BRIGHTNESS_UP("bright_up", "Luminosité +", "Audio & Affichage", repeatable = true),
    SCREENSHOT_TOP("shot_top", "Capture Écran Haut", "Captures & Écrans"),
    SCREENSHOT_BOTTOM("shot_bottom", "Capture Écran Bas", "Captures & Écrans", requiresDualScreen = true),
    SWAP_SCREENS("swap_screens", "Inverser les écrans", "Captures & Écrans", requiresDualScreen = true),
    TOGGLE_SCREEN_FOCUS("toggle_focus", "Changer le focus écran", "Captures & Écrans", requiresDualScreen = true),
    ANDROID_RECENTS("recents", "Multitâche Android", "Captures & Écrans"),
    MUSIC_PLAY_PAUSE("music_toggle", "Lecture / Pause Musique", "Musique"),
    HOME_TOP("home_top", "Accueil — Écran Haut", "Accueil par écran"),
    HOME_BOTTOM("home_bottom", "Accueil — Écran Bas", "Accueil par écran", requiresDualScreen = true),
    HOME_BOTH("home_both", "Accueil — Les 2 écrans", "Accueil par écran", requiresDualScreen = true),
    QUIT_TOP("quit_top", "Quitter — Écran Haut", "Fermeture par écran"),
    QUIT_BOTTOM("quit_bottom", "Quitter — Écran Bas", "Fermeture par écran", requiresDualScreen = true),
    QUIT_BOTH("quit_both", "Quitter — Les 2 écrans", "Fermeture par écran", requiresDualScreen = true);

    fun displayLabel(hasDualScreen: Boolean): String {
        if (hasDualScreen) return label
        return when (this) {
            SCREENSHOT_TOP -> "Capture d'écran"
            HOME_TOP -> "Retour à l'accueil"
            QUIT_TOP -> "Quitter le jeu"
            else -> label
        }
    }

    @StringRes
    fun labelRes(hasDualScreen: Boolean): Int = when (this) {
        VOLUME_DOWN -> R.string.sc_vol_down
        VOLUME_UP -> R.string.sc_vol_up
        BRIGHTNESS_DOWN -> R.string.sc_bright_down
        BRIGHTNESS_UP -> R.string.sc_bright_up
        SCREENSHOT_TOP -> if (hasDualScreen) R.string.sc_shot_top else R.string.sc_shot_single
        SCREENSHOT_BOTTOM -> R.string.sc_shot_bottom
        SWAP_SCREENS -> R.string.sc_swap_screens
        TOGGLE_SCREEN_FOCUS -> R.string.sc_toggle_focus
        ANDROID_RECENTS -> R.string.sc_recents
        MUSIC_PLAY_PAUSE -> R.string.sc_music_toggle
        HOME_TOP -> if (hasDualScreen) R.string.sc_home_top else R.string.sc_home_single
        HOME_BOTTOM -> R.string.sc_home_bottom
        HOME_BOTH -> R.string.sc_home_both
        QUIT_TOP -> if (hasDualScreen) R.string.sc_quit_top else R.string.sc_quit_single
        QUIT_BOTTOM -> R.string.sc_quit_bottom
        QUIT_BOTH -> R.string.sc_quit_both
    }

    @StringRes
    fun categoryRes(): Int = when (category) {
        "Audio & Affichage" -> R.string.sc_cat_audio
        "Captures & Écrans" -> R.string.sc_cat_capture
        "Musique" -> R.string.sc_cat_music
        "Accueil par écran" -> R.string.sc_cat_home
        else -> R.string.sc_cat_quit
    }

    companion object {
        fun fromId(id: String?): GlobalShortcutAction? = entries.firstOrNull { it.id == id }
    }
}

data class GlobalShortcutBinding(
    val action: GlobalShortcutAction,
    val enabled: Boolean,
    val modifier: ShortcutModifier,
    val trigger: ShortcutTrigger
) {
    fun comboLabel(): String = "${modifier.label} + ${trigger.label}"
}

object GlobalShortcutsCodec {
    private val defaultBindings: List<GlobalShortcutBinding> = listOf(
        GlobalShortcutBinding(GlobalShortcutAction.VOLUME_DOWN, true, ShortcutModifier.HOME, ShortcutTrigger.L1),
        GlobalShortcutBinding(GlobalShortcutAction.VOLUME_UP, true, ShortcutModifier.HOME, ShortcutTrigger.R1),
        GlobalShortcutBinding(GlobalShortcutAction.BRIGHTNESS_DOWN, true, ShortcutModifier.HOME, ShortcutTrigger.L2),
        GlobalShortcutBinding(GlobalShortcutAction.BRIGHTNESS_UP, true, ShortcutModifier.HOME, ShortcutTrigger.R2),
        GlobalShortcutBinding(GlobalShortcutAction.SCREENSHOT_TOP, true, ShortcutModifier.HOME, ShortcutTrigger.L1_R1),
        GlobalShortcutBinding(GlobalShortcutAction.SCREENSHOT_BOTTOM, true, ShortcutModifier.HOME, ShortcutTrigger.L2_R2),
        GlobalShortcutBinding(GlobalShortcutAction.SWAP_SCREENS, true, ShortcutModifier.BACK, ShortcutTrigger.L3),
        GlobalShortcutBinding(GlobalShortcutAction.TOGGLE_SCREEN_FOCUS, true, ShortcutModifier.HOME, ShortcutTrigger.START),
        GlobalShortcutBinding(GlobalShortcutAction.ANDROID_RECENTS, true, ShortcutModifier.HOME, ShortcutTrigger.R3),
        GlobalShortcutBinding(GlobalShortcutAction.MUSIC_PLAY_PAUSE, true, ShortcutModifier.HOME, ShortcutTrigger.A),
        GlobalShortcutBinding(GlobalShortcutAction.HOME_TOP, true, ShortcutModifier.BACK, ShortcutTrigger.DPAD_UP),
        GlobalShortcutBinding(GlobalShortcutAction.HOME_BOTTOM, true, ShortcutModifier.BACK, ShortcutTrigger.DPAD_DOWN),
        GlobalShortcutBinding(GlobalShortcutAction.HOME_BOTH, true, ShortcutModifier.HOME, ShortcutTrigger.Y),
        GlobalShortcutBinding(GlobalShortcutAction.QUIT_TOP, true, ShortcutModifier.BACK, ShortcutTrigger.DPAD_LEFT),
        GlobalShortcutBinding(GlobalShortcutAction.QUIT_BOTTOM, true, ShortcutModifier.BACK, ShortcutTrigger.DPAD_RIGHT),
        GlobalShortcutBinding(GlobalShortcutAction.QUIT_BOTH, true, ShortcutModifier.HOME, ShortcutTrigger.X)
    )

    fun defaults(): List<GlobalShortcutBinding> = defaultBindings

    fun defaultFor(action: GlobalShortcutAction): GlobalShortcutBinding =
        defaultBindings.first { it.action == action }

    fun encode(bindings: List<GlobalShortcutBinding>): String {
        val byAction = bindings.associateBy { it.action }
        return GlobalShortcutAction.entries.joinToString(";") { action ->
            val b = byAction[action] ?: defaultFor(action)
            val flag = if (b.enabled) "1" else "0"
            "${action.id}=$flag:${b.modifier.id}:${b.trigger.id}"
        }
    }

    fun decode(raw: String?): List<GlobalShortcutBinding> {
        if (raw.isNullOrBlank()) return defaults()
        val parsed = mutableMapOf<GlobalShortcutAction, GlobalShortcutBinding>()
        raw.split(';').forEach { entry ->
            val eqIdx = entry.indexOf('=')
            if (eqIdx <= 0) return@forEach
            val action = GlobalShortcutAction.fromId(entry.substring(0, eqIdx).trim()) ?: return@forEach
            val parts = entry.substring(eqIdx + 1).split(':')
            if (parts.size != 3) return@forEach
            val enabled = parts[0].trim() == "1"
            val mod = ShortcutModifier.fromId(parts[1].trim()) ?: return@forEach
            val trig = ShortcutTrigger.fromId(parts[2].trim()) ?: return@forEach
            parsed[action] = GlobalShortcutBinding(action, enabled, mod, trig)
        }
        return GlobalShortcutAction.entries.map { action ->
            parsed[action] ?: defaultFor(action)
        }
    }
}
