package com.thor.silkoverlay.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerHoldControllerTest {

    private class ScheduledTask(val delayMs: Long, val action: () -> Unit)

    @Test
    fun deduplicatesSimultaneousDigitalAndAnalogTriggerEvents() {
        val scheduled = mutableMapOf<ShoulderButton, ScheduledTask>()
        val steps = mutableListOf<ShoulderButton>()

        val controller = TriggerHoldController(
            schedule = { btn, delay, action -> scheduled[btn] = ScheduledTask(delay, action) },
            cancel = { btn -> scheduled.remove(btn) },
            onStep = { btn -> steps.add(btn) }
        )

        // AYN Thor TRIGGER_MODE_BOTH fires both digital KEYCODE_BUTTON_L2 and analog AXIS_LTRIGGER
        controller.onDigitalInput(ShoulderButton.L2, true)
        controller.onAnalogValue(ShoulderButton.L2, 0.92f)

        assertEquals(listOf(ShoulderButton.L2), steps)
        assertTrue(controller.isPressed(ShoulderButton.L2))

        // Partial release (digital goes up while analog is still above release threshold) stays pressed
        controller.onDigitalInput(ShoulderButton.L2, false)
        assertTrue(controller.isPressed(ShoulderButton.L2))

        // Analog hysteresis: 0.25f is still above 0.20f release threshold
        controller.onAnalogValue(ShoulderButton.L2, 0.25f)
        assertTrue(controller.isPressed(ShoulderButton.L2))

        // Full release cancels auto-repeat
        controller.onAnalogValue(ShoulderButton.L2, 0.10f)
        assertFalse(controller.isPressed(ShoulderButton.L2))
        assertFalse(scheduled.containsKey(ShoulderButton.L2))
    }

    @Test
    fun autoRepeatFiresAfterInitialDelayThenInterval() {
        val scheduled = mutableMapOf<ShoulderButton, ScheduledTask>()
        val steps = mutableListOf<ShoulderButton>()

        val controller = TriggerHoldController(
            schedule = { btn, delay, action -> scheduled[btn] = ScheduledTask(delay, action) },
            cancel = { btn -> scheduled.remove(btn) },
            onStep = { btn -> steps.add(btn) },
            initialRepeatDelayMs = 340L,
            repeatIntervalMs = 95L
        )

        controller.onDigitalInput(ShoulderButton.R1, true)
        assertEquals(1, steps.size)
        assertEquals(340L, scheduled[ShoulderButton.R1]?.delayMs)

        scheduled[ShoulderButton.R1]?.action?.invoke()
        assertEquals(2, steps.size)
        assertEquals(95L, scheduled[ShoulderButton.R1]?.delayMs)

        scheduled[ShoulderButton.R1]?.action?.invoke()
        assertEquals(3, steps.size)

        controller.releaseAll()
        assertTrue(scheduled.isEmpty())
        assertFalse(controller.isPressed(ShoulderButton.R1))
    }
}
