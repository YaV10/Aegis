package com.thor.silkoverlay.system

enum class ShoulderButton {
    L1,
    R1,
    L2,
    R2,
    SELECT,
    START
}

/**
 * Pure Kotlin controller that deduplicates digital KeyEvents and analog MotionEvents
 * for L1/R1/L2/R2 (critical on AYN Thor's TRIGGER_MODE_BOTH where pressing L2 emits both
 * KEYCODE_BUTTON_L2 and AXIS_LTRIGGER simultaneously) and drives smooth auto-repeat.
 */
class TriggerHoldController(
    private val schedule: (key: ShoulderButton, delayMs: Long, action: () -> Unit) -> Unit,
    private val cancel: (key: ShoulderButton) -> Unit,
    private val onStep: (button: ShoulderButton) -> Unit,
    private val onPressedStateChanged: (pressed: Set<ShoulderButton>) -> Unit = {},
    private val initialRepeatDelayMs: Long = DEFAULT_INITIAL_DELAY_MS,
    private val repeatIntervalMs: Long = DEFAULT_REPEAT_INTERVAL_MS,
    private val analogPressThreshold: Float = ANALOG_PRESS_THRESHOLD,
    private val analogReleaseThreshold: Float = ANALOG_RELEASE_THRESHOLD
) {
    private val digitalDown = mutableMapOf<ShoulderButton, Boolean>()
    private val analogDown = mutableMapOf<ShoulderButton, Boolean>()
    private val activePressed = mutableSetOf<ShoulderButton>()

    fun onDigitalInput(button: ShoulderButton, isDown: Boolean) {
        if (digitalDown[button] == isDown) return
        digitalDown[button] = isDown
        reconcile(button)
    }

    fun onAnalogValue(button: ShoulderButton, value: Float) {
        val currentlyDown = analogDown[button] == true
        val nextDown = when {
            !currentlyDown && value >= analogPressThreshold -> true
            currentlyDown && value <= analogReleaseThreshold -> false
            else -> currentlyDown
        }
        if (nextDown == currentlyDown) return
        analogDown[button] = nextDown
        reconcile(button)
    }

    fun isPressed(button: ShoulderButton): Boolean = button in activePressed

    fun releaseAll() {
        val previous = activePressed.toList()
        digitalDown.clear()
        analogDown.clear()
        activePressed.clear()
        previous.forEach { cancel(it) }
        if (previous.isNotEmpty()) {
            onPressedStateChanged(emptySet())
        }
    }

    private fun reconcile(button: ShoulderButton) {
        val shouldBeDown = (digitalDown[button] == true) || (analogDown[button] == true)
        val wasDown = button in activePressed
        if (shouldBeDown == wasDown) return

        if (shouldBeDown) {
            activePressed.add(button)
            onPressedStateChanged(activePressed.toSet())
            onStep(button)
            scheduleNextRepeat(button, initialRepeatDelayMs)
        } else {
            activePressed.remove(button)
            cancel(button)
            onPressedStateChanged(activePressed.toSet())
        }
    }

    private fun scheduleNextRepeat(button: ShoulderButton, delayMs: Long) {
        schedule(button, delayMs) {
            if (button in activePressed) {
                onStep(button)
                scheduleNextRepeat(button, repeatIntervalMs)
            }
        }
    }

    companion object {
        const val DEFAULT_INITIAL_DELAY_MS = 340L
        const val DEFAULT_REPEAT_INTERVAL_MS = 95L
        const val ANALOG_PRESS_THRESHOLD = 0.35f
        const val ANALOG_RELEASE_THRESHOLD = 0.20f
    }
}
