package com.thor.silkoverlay.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuitHoldControllerTest {

    private class FakeClock {
        var now = 1_000L
        var scheduledAction: (() -> Unit)? = null
        var scheduledAtMs: Long? = null
        var cancelCount = 0

        fun schedule(delayMs: Long, action: () -> Unit) {
            scheduledAtMs = now + delayMs
            scheduledAction = action
        }

        fun cancel() {
            cancelCount++
            scheduledAction = null
            scheduledAtMs = null
        }

        fun advanceBy(ms: Long) {
            now += ms
            val dueAt = scheduledAtMs
            val action = scheduledAction
            if (dueAt != null && action != null && now >= dueAt) {
                scheduledAction = null
                scheduledAtMs = null
                action()
            }
        }
    }

    @Test
    fun shortPress_cancelsQuitAndShowsHint() {
        val clock = FakeClock()
        val holdingStates = mutableListOf<Boolean>()
        var hintCount = 0
        var quitCount = 0

        val controller = QuitHoldController(
            holdDurationMs = 650L,
            schedule = clock::schedule,
            cancelScheduled = clock::cancel,
            nowMs = { clock.now },
            onHoldingChanged = { holdingStates.add(it) },
            onShortPress = { hintCount++ },
            onHoldCompleted = { quitCount++ }
        )

        controller.onPressDown()
        clock.advanceBy(200L)
        controller.onPressUp()
        clock.advanceBy(1_000L)

        assertEquals(listOf(true, false), holdingStates)
        assertEquals(1, hintCount)
        assertEquals(0, quitCount)
        assertEquals(1, clock.cancelCount)
    }

    @Test
    fun fullHold_triggersQuitOnceAndSuppressesReleaseHint() {
        val clock = FakeClock()
        val holdingStates = mutableListOf<Boolean>()
        var hintCount = 0
        var quitCount = 0

        val controller = QuitHoldController(
            holdDurationMs = 650L,
            schedule = clock::schedule,
            cancelScheduled = clock::cancel,
            nowMs = { clock.now },
            onHoldingChanged = { holdingStates.add(it) },
            onShortPress = { hintCount++ },
            onHoldCompleted = { quitCount++ }
        )

        controller.onPressDown()
        clock.advanceBy(650L)
        assertEquals(1, quitCount)
        assertEquals(listOf(true, false), holdingStates)

        // Key repeats / release after completion must not fire again or show hint
        controller.onPressDown()
        controller.onPressUp()
        clock.advanceBy(500L)

        assertEquals(1, quitCount)
        assertEquals(0, hintCount)
    }

    @Test
    fun repeatedPressDownDuringHold_doesNotResetTimer() {
        val clock = FakeClock()
        var quitCount = 0

        val controller = QuitHoldController(
            holdDurationMs = 650L,
            schedule = clock::schedule,
            cancelScheduled = clock::cancel,
            nowMs = { clock.now },
            onHoldingChanged = {},
            onShortPress = {},
            onHoldCompleted = { quitCount++ }
        )

        controller.onPressDown()
        clock.advanceBy(400L)
        controller.onPressDown()
        controller.onPressDown()
        clock.advanceBy(250L)

        assertEquals(1, quitCount)
    }

    @Test
    fun resetMidHold_cancelsPendingQuitAndClearsHolding() {
        val clock = FakeClock()
        val holdingStates = mutableListOf<Boolean>()
        var hintCount = 0
        var quitCount = 0

        val controller = QuitHoldController(
            holdDurationMs = 650L,
            schedule = clock::schedule,
            cancelScheduled = clock::cancel,
            nowMs = { clock.now },
            onHoldingChanged = { holdingStates.add(it) },
            onShortPress = { hintCount++ },
            onHoldCompleted = { quitCount++ }
        )

        controller.onPressDown()
        assertTrue(holdingStates.last())
        clock.advanceBy(300L)
        controller.reset()
        clock.advanceBy(1_000L)

        assertFalse(holdingStates.last())
        assertEquals(0, quitCount)
        assertEquals(0, hintCount)
        assertEquals(1, clock.cancelCount)
    }
}
