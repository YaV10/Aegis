package com.thor.silkoverlay.system

import android.view.KeyEvent

/**
 * Pure Kotlin state machine for zero-leak in-game chord shortcuts (e.g. Home + R1, Back + L3,
 * Home + L1 + R1). Uses an injectable scheduler so every timing edge case is deterministically
 * tested on the JVM.
 */
class GlobalShortcutChordEngine(
    private val schedule: (tag: String, delayMs: Long, action: () -> Unit) -> Unit,
    private val cancel: (tag: String) -> Unit,
    private val nowMs: () -> Long,
    private val isEnabled: () -> Boolean,
    private val bindingsProvider: () -> List<GlobalShortcutBinding>,
    private val isOverlayOpen: () -> Boolean,
    private val homeModeProvider: () -> HomeActivationMode,
    private val onExecuteAction: (GlobalShortcutAction) -> Unit,
    private val onHomeStandaloneEvent: (isDown: Boolean, isRepeat: Boolean) -> Boolean,
    private val onBackShortTapPassthrough: () -> Unit,
    private val onHomeQuickTapOpenOverlay: () -> Unit,
    private val disambigWindowMs: Long = DEFAULT_DISAMBIG_WINDOW_MS,
    private val backTapThresholdMs: Long = DEFAULT_BACK_TAP_THRESHOLD_MS,
    private val homeSingleTapMaxMs: Long = DEFAULT_HOME_SINGLE_TAP_MAX_MS,
    private val homeLongPressThresholdMs: Long = HomeKeyStateMachine.DEFAULT_LONG_PRESS_THRESHOLD_MS,
    private val repeatInitialDelayMs: Long = DEFAULT_REPEAT_INITIAL_DELAY_MS,
    private val repeatIntervalMs: Long = DEFAULT_REPEAT_INTERVAL_MS
) {
    private var heldModifier: ShortcutModifier? = null
    private var modifierDownAtMs: Long = 0L
    private var chordUsed: Boolean = false
    private var heldPastTapThreshold: Boolean = false

    private val heldTriggerKeys = mutableSetOf<Int>()
    private val consumedComboKeys = mutableSetOf<Int>()
    private val suppressedUntilUpKeys = mutableSetOf<Int>()

    private var pendingSingleBinding: GlobalShortcutBinding? = null
    private var pendingSingleKey: Int? = null
    private var repeatingBinding: GlobalShortcutBinding? = null
    private var repeatingKey: Int? = null

    fun reset() {
        cancel(TAG_DISAMBIG)
        cancel(TAG_REPEAT)
        cancel(TAG_HOME_LONG)
        cancel(TAG_MOD_HOLD)
        heldModifier = null
        modifierDownAtMs = 0L
        chordUsed = false
        heldPastTapThreshold = false
        heldTriggerKeys.clear()
        consumedComboKeys.clear()
        suppressedUntilUpKeys.clear()
        pendingSingleBinding = null
        pendingSingleKey = null
        repeatingBinding = null
        repeatingKey = null
    }

    /**
     * Processes a hardware key event.
     * @return true if the event was consumed (preventing the active game from seeing it).
     */
    fun onKeyEvent(keyCode: Int, isDown: Boolean, isRepeat: Boolean = false): Boolean {
        // Always consume orphan UP events from trigger keys whose modifier was released first.
        if (!isDown && suppressedUntilUpKeys.remove(keyCode)) {
            return true
        }

        // Never intercept while overlay is open or global shortcuts are disabled.
        if (!isEnabled() || isOverlayOpen()) {
            if (heldModifier != null) reset()
            return if (keyCode == KeyEvent.KEYCODE_HOME) {
                onHomeStandaloneEvent(isDown, isRepeat)
            } else {
                false
            }
        }

        val activeBindings = bindingsProvider().filter { it.enabled }
        val activeMod = heldModifier

        // 1. If a modifier is currently held, handle its UP or trigger keys.
        if (activeMod != null) {
            if (keyCode == activeMod.keyCode) {
                if (isRepeat && isDown) return true
                if (!isDown) {
                    handleModifierUp(activeMod)
                }
                return true
            }

            val modBindings = activeBindings.filter { it.modifier == activeMod }
            val triggerKeyPool = modBindings.flatMap { it.trigger.keyCodes }.toSet()
            if (keyCode in triggerKeyPool) {
                if (isRepeat && isDown) return true
                handleTriggerKey(keyCode, isDown, modBindings)
                return true
            }
            return false
        }

        // 2. No modifier held — check if this DOWN starts an enabled modifier.
        val mod = ShortcutModifier.fromKeyCode(keyCode)
        if (mod != null) {
            val hasEnabledForMod = activeBindings.any { it.modifier == mod }
            if (!hasEnabledForMod) {
                return if (keyCode == KeyEvent.KEYCODE_HOME) {
                    onHomeStandaloneEvent(isDown, isRepeat)
                } else {
                    false
                }
            }
            if (isDown) {
                if (isRepeat) return true
                handleModifierDown(mod)
                return true
            }
            // Orphan UP when modifier wasn't tracked as held
            return if (keyCode == KeyEvent.KEYCODE_HOME) {
                onHomeStandaloneEvent(false, isRepeat)
            } else {
                false
            }
        }

        return false
    }

    private fun handleModifierDown(mod: ShortcutModifier) {
        heldModifier = mod
        modifierDownAtMs = nowMs()
        chordUsed = false
        heldPastTapThreshold = false
        heldTriggerKeys.clear()
        consumedComboKeys.clear()
        pendingSingleBinding = null
        pendingSingleKey = null
        repeatingBinding = null
        repeatingKey = null

        if (mod == ShortcutModifier.HOME && homeModeProvider() == HomeActivationMode.LONG_PRESS) {
            schedule(TAG_HOME_LONG, homeLongPressThresholdMs) {
                if (heldModifier == ShortcutModifier.HOME && !chordUsed && !isOverlayOpen()) {
                    chordUsed = true
                    onHomeQuickTapOpenOverlay()
                }
            }
        } else if (mod != ShortcutModifier.HOME) {
            schedule(TAG_MOD_HOLD, backTapThresholdMs) {
                if (heldModifier == mod) {
                    heldPastTapThreshold = true
                }
            }
        }
    }

    private fun handleModifierUp(releasedMod: ShortcutModifier) {
        cancel(TAG_DISAMBIG)
        cancel(TAG_REPEAT)
        cancel(TAG_HOME_LONG)
        cancel(TAG_MOD_HOLD)

        val wasChord = chordUsed
        val heldMs = (nowMs() - modifierDownAtMs).coerceAtLeast(0L)
        val wasPastTap = heldPastTapThreshold

        // Keep suppressing UP events for any trigger key still held down when modifier releases.
        suppressedUntilUpKeys.addAll(heldTriggerKeys)
        heldTriggerKeys.clear()
        consumedComboKeys.clear()
        pendingSingleBinding = null
        pendingSingleKey = null
        repeatingBinding = null
        repeatingKey = null
        heldModifier = null
        chordUsed = false
        heldPastTapThreshold = false

        if (wasChord) return

        when (releasedMod) {
            ShortcutModifier.HOME -> {
                when (homeModeProvider()) {
                    HomeActivationMode.SINGLE_PRESS -> {
                        if (heldMs < homeSingleTapMaxMs) {
                            onHomeQuickTapOpenOverlay()
                        }
                    }
                    HomeActivationMode.DOUBLE_PRESS -> {
                        onHomeStandaloneEvent(true, false)
                        onHomeStandaloneEvent(false, false)
                    }
                    HomeActivationMode.LONG_PRESS -> {
                        if (heldMs < homeLongPressThresholdMs) {
                            onHomeStandaloneEvent(true, false)
                            onHomeStandaloneEvent(false, false)
                        }
                    }
                }
            }
            ShortcutModifier.BACK -> {
                if (!wasPastTap && heldMs < backTapThresholdMs) {
                    onBackShortTapPassthrough()
                }
            }
            else -> Unit
        }
    }

    private fun handleTriggerKey(
        keyCode: Int,
        isDown: Boolean,
        modBindings: List<GlobalShortcutBinding>
    ) {
        if (isDown) {
            heldTriggerKeys.add(keyCode)

            // 1. Check 2-key combo matches first (e.g. L1 + R1, L2 + R2).
            val twoKeyMatch = modBindings.firstOrNull {
                it.trigger.keyCodes.size == 2 && heldTriggerKeys.containsAll(it.trigger.keyCodes)
            }
            if (twoKeyMatch != null) {
                cancel(TAG_DISAMBIG)
                cancel(TAG_REPEAT)
                cancel(TAG_HOME_LONG)
                pendingSingleBinding = null
                pendingSingleKey = null
                repeatingBinding = null
                repeatingKey = null
                chordUsed = true
                consumedComboKeys.addAll(twoKeyMatch.trigger.keyCodes)
                onExecuteAction(twoKeyMatch.action)
                return
            }

            // 2. Check 1-key matches.
            val singleMatch = modBindings.firstOrNull {
                it.trigger.keyCodes.size == 1 && keyCode in it.trigger.keyCodes
            } ?: return

            val overlapsTwoKeyCombo = modBindings.any {
                it.trigger.keyCodes.size == 2 && keyCode in it.trigger.keyCodes
            }
            if (overlapsTwoKeyCombo) {
                cancel(TAG_DISAMBIG)
                pendingSingleBinding = singleMatch
                pendingSingleKey = keyCode
                schedule(TAG_DISAMBIG, disambigWindowMs) {
                    val pending = pendingSingleBinding
                    val pKey = pendingSingleKey
                    pendingSingleBinding = null
                    pendingSingleKey = null
                    if (pending != null && pKey != null && pKey !in consumedComboKeys && heldModifier != null) {
                        cancel(TAG_HOME_LONG)
                        chordUsed = true
                        onExecuteAction(pending.action)
                        if (pending.action.repeatable && pKey in heldTriggerKeys) {
                            startRepeat(pending, pKey)
                        }
                    }
                }
            } else {
                cancel(TAG_HOME_LONG)
                chordUsed = true
                onExecuteAction(singleMatch.action)
                if (singleMatch.action.repeatable) {
                    startRepeat(singleMatch, keyCode)
                }
            }
        } else {
            heldTriggerKeys.remove(keyCode)

            if (repeatingKey == keyCode) {
                cancel(TAG_REPEAT)
                repeatingBinding = null
                repeatingKey = null
            }

            val pending = pendingSingleBinding
            val pKey = pendingSingleKey
            if (pending != null && pKey == keyCode && keyCode !in consumedComboKeys) {
                cancel(TAG_DISAMBIG)
                cancel(TAG_HOME_LONG)
                pendingSingleBinding = null
                pendingSingleKey = null
                chordUsed = true
                onExecuteAction(pending.action)
            }

            consumedComboKeys.remove(keyCode)
        }
    }

    private fun startRepeat(binding: GlobalShortcutBinding, keyCode: Int) {
        cancel(TAG_REPEAT)
        repeatingBinding = binding
        repeatingKey = keyCode
        schedule(TAG_REPEAT, repeatInitialDelayMs) {
            repeatTick(binding, keyCode)
        }
    }

    private fun repeatTick(binding: GlobalShortcutBinding, keyCode: Int) {
        if (heldModifier == null || keyCode !in heldTriggerKeys || repeatingKey != keyCode) return
        onExecuteAction(binding.action)
        schedule(TAG_REPEAT, repeatIntervalMs) {
            repeatTick(binding, keyCode)
        }
    }

    companion object {
        private const val TAG_DISAMBIG = "disambig"
        private const val TAG_REPEAT = "repeat"
        private const val TAG_HOME_LONG = "home_long"
        private const val TAG_MOD_HOLD = "mod_hold"

        const val DEFAULT_DISAMBIG_WINDOW_MS = 110L
        const val DEFAULT_BACK_TAP_THRESHOLD_MS = 300L
        const val DEFAULT_HOME_SINGLE_TAP_MAX_MS = 650L
        const val DEFAULT_REPEAT_INITIAL_DELAY_MS = 320L
        const val DEFAULT_REPEAT_INTERVAL_MS = 95L
    }
}
