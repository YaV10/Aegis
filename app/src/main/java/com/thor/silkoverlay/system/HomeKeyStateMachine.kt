package com.thor.silkoverlay.system

/**
 * Pure Kotlin state machine for Home button activation modes (single, double, long press).
 * Designed with an injectable scheduler so all timings and edge cases are cleanly unit-tested.
 */
class HomeKeyStateMachine(
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit,
    private val cancelAll: () -> Unit,
    private val modeProvider: () -> HomeActivationMode,
    private val isOverlayOpen: () -> Boolean,
    private val shouldInterceptNow: () -> Boolean,
    private val onToggleOverlay: () -> Unit,
    private val onPassThroughHome: () -> Unit,
    private val onEmergencyHide: () -> Unit,
    private val doublePressWindowMs: Long = DEFAULT_DOUBLE_PRESS_WINDOW_MS,
    private val longPressThresholdMs: Long = DEFAULT_LONG_PRESS_THRESHOLD_MS,
    private val emergencyHoldMs: Long = DEFAULT_EMERGENCY_HOLD_MS
) {
    private var isKeyDown = false
    private var awaitingSecondTap = false
    private var longPressFired = false
    private var emergencyTriggered = false
    private var suppressNextReleaseToggle = false

    /**
     * Handles a hardware HOME key transition.
     * @return true if the event should be consumed (preventing Android from leaving the game).
     */
    fun onHomeEvent(isDown: Boolean, isRepeat: Boolean = false): Boolean {
        if (isRepeat && isDown) {
            return isKeyDown
        }

        if (isOverlayOpen()) {
            return handleWhileOverlayOpen(isDown)
        }

        if (!shouldInterceptNow()) {
            resetPending()
            return false
        }

        return when (modeProvider()) {
            HomeActivationMode.SINGLE_PRESS -> handleSinglePress(isDown)
            HomeActivationMode.DOUBLE_PRESS -> handleDoublePress(isDown)
            HomeActivationMode.LONG_PRESS -> handleLongPress(isDown)
        }
    }

    fun resetPending() {
        cancelAll()
        isKeyDown = false
        awaitingSecondTap = false
        longPressFired = false
        emergencyTriggered = false
        suppressNextReleaseToggle = false
    }

    private fun handleWhileOverlayOpen(isDown: Boolean): Boolean {
        if (isDown) {
            if (isKeyDown) return true
            isKeyDown = true
            emergencyTriggered = false
            suppressNextReleaseToggle = false
            cancelAll()
            schedule(emergencyHoldMs) {
                if (isKeyDown && isOverlayOpen()) {
                    emergencyTriggered = true
                    resetPending()
                    onEmergencyHide()
                    onPassThroughHome()
                }
            }
            return true
        } else {
            val wasDown = isKeyDown
            val wasEmergency = emergencyTriggered
            val suppress = suppressNextReleaseToggle
            resetPending()
            if (wasDown && !wasEmergency && !suppress) {
                onToggleOverlay()
            }
            return true
        }
    }

    private fun handleSinglePress(isDown: Boolean): Boolean {
        if (isDown) {
            if (isKeyDown) return true
            isKeyDown = true
            suppressNextReleaseToggle = true
            cancelAll()
            onToggleOverlay()
            return true
        } else {
            isKeyDown = false
            suppressNextReleaseToggle = false
            return true
        }
    }

    private fun handleDoublePress(isDown: Boolean): Boolean {
        if (isDown) {
            if (isKeyDown) return true
            isKeyDown = true
            if (awaitingSecondTap) {
                cancelAll()
                awaitingSecondTap = false
                suppressNextReleaseToggle = true
                onToggleOverlay()
            } else {
                awaitingSecondTap = true
                cancelAll()
                schedule(doublePressWindowMs) {
                    if (awaitingSecondTap) {
                        awaitingSecondTap = false
                        onPassThroughHome()
                    }
                }
            }
            return true
        } else {
            isKeyDown = false
            suppressNextReleaseToggle = false
            return true
        }
    }

    private fun handleLongPress(isDown: Boolean): Boolean {
        if (isDown) {
            if (isKeyDown) return true
            isKeyDown = true
            longPressFired = false
            cancelAll()
            schedule(longPressThresholdMs) {
                if (isKeyDown && !longPressFired) {
                    longPressFired = true
                    suppressNextReleaseToggle = true
                    onToggleOverlay()
                }
            }
            return true
        } else {
            val wasDown = isKeyDown
            val fired = longPressFired
            isKeyDown = false
            longPressFired = false
            suppressNextReleaseToggle = false
            cancelAll()
            if (wasDown && !fired) {
                onPassThroughHome()
            }
            return true
        }
    }

    companion object {
        const val DEFAULT_DOUBLE_PRESS_WINDOW_MS = 250L
        const val DEFAULT_LONG_PRESS_THRESHOLD_MS = 420L
        const val DEFAULT_EMERGENCY_HOLD_MS = 1600L
    }
}
