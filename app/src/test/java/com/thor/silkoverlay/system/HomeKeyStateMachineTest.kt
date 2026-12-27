package com.thor.silkoverlay.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeKeyStateMachineTest {

    private class FakeScheduler {
        var pendingDelay: Long? = null
        var pendingAction: (() -> Unit)? = null

        fun schedule(delayMs: Long, action: () -> Unit) {
            pendingDelay = delayMs
            pendingAction = action
        }

        fun cancelAll() {
            pendingDelay = null
            pendingAction = null
        }

        fun fire() {
            val action = pendingAction
            pendingDelay = null
            pendingAction = null
            action?.invoke()
        }
    }

    @Test
    fun singlePress_togglesImmediatelyAndConsumes() {
        val scheduler = FakeScheduler()
        var toggled = 0
        var passThrough = 0
        var open = false
        val sm = HomeKeyStateMachine(
            schedule = scheduler::schedule,
            cancelAll = scheduler::cancelAll,
            modeProvider = { HomeActivationMode.SINGLE_PRESS },
            isOverlayOpen = { open },
            shouldInterceptNow = { true },
            onToggleOverlay = { toggled++; open = !open },
            onPassThroughHome = { passThrough++ },
            onEmergencyHide = { open = false }
        )

        // First press opens overlay; release must NOT immediately close it
        assertTrue(sm.onHomeEvent(isDown = true))
        assertTrue(sm.onHomeEvent(isDown = false))
        assertEquals(1, toggled)
        assertEquals(0, passThrough)
        assertTrue(open)

        // Second press closes overlay
        assertTrue(sm.onHomeEvent(isDown = true))
        assertTrue(sm.onHomeEvent(isDown = false))
        assertEquals(2, toggled)
        assertFalse(open)
    }

    @Test
    fun doublePress_singleTapPassesThroughAfterWindow() {
        val scheduler = FakeScheduler()
        var toggled = 0
        var passThrough = 0
        val sm = HomeKeyStateMachine(
            schedule = scheduler::schedule,
            cancelAll = scheduler::cancelAll,
            modeProvider = { HomeActivationMode.DOUBLE_PRESS },
            isOverlayOpen = { false },
            shouldInterceptNow = { true },
            onToggleOverlay = { toggled++ },
            onPassThroughHome = { passThrough++ },
            onEmergencyHide = {}
        )

        assertTrue(sm.onHomeEvent(isDown = true))
        assertTrue(sm.onHomeEvent(isDown = false))
        assertEquals(0, toggled)
        assertEquals(0, passThrough)
        assertEquals(HomeKeyStateMachine.DEFAULT_DOUBLE_PRESS_WINDOW_MS, scheduler.pendingDelay)

        scheduler.fire()
        assertEquals(0, toggled)
        assertEquals(1, passThrough)
    }

    @Test
    fun doublePress_twoQuickTapsToggleOverlayWithoutPassingHome() {
        val scheduler = FakeScheduler()
        var toggled = 0
        var passThrough = 0
        var open = false
        val sm = HomeKeyStateMachine(
            schedule = scheduler::schedule,
            cancelAll = scheduler::cancelAll,
            modeProvider = { HomeActivationMode.DOUBLE_PRESS },
            isOverlayOpen = { open },
            shouldInterceptNow = { true },
            onToggleOverlay = { toggled++; open = !open },
            onPassThroughHome = { passThrough++ },
            onEmergencyHide = { open = false }
        )

        assertTrue(sm.onHomeEvent(isDown = true))
        assertTrue(sm.onHomeEvent(isDown = false))
        assertTrue(sm.onHomeEvent(isDown = true))
        assertTrue(sm.onHomeEvent(isDown = false))

        assertEquals(1, toggled)
        assertEquals(0, passThrough)
        assertTrue(open)
        assertEquals(null, scheduler.pendingAction)
    }

    @Test
    fun longPress_shortReleasePassesThroughHome() {
        val scheduler = FakeScheduler()
        var toggled = 0
        var passThrough = 0
        val sm = HomeKeyStateMachine(
            schedule = scheduler::schedule,
            cancelAll = scheduler::cancelAll,
            modeProvider = { HomeActivationMode.LONG_PRESS },
            isOverlayOpen = { false },
            shouldInterceptNow = { true },
            onToggleOverlay = { toggled++ },
            onPassThroughHome = { passThrough++ },
            onEmergencyHide = {}
        )

        assertTrue(sm.onHomeEvent(isDown = true))
        assertEquals(HomeKeyStateMachine.DEFAULT_LONG_PRESS_THRESHOLD_MS, scheduler.pendingDelay)
        assertTrue(sm.onHomeEvent(isDown = false))

        assertEquals(0, toggled)
        assertEquals(1, passThrough)
    }

    @Test
    fun longPress_holdingOpensOverlayAndReleaseDoesNotPassHome() {
        val scheduler = FakeScheduler()
        var toggled = 0
        var passThrough = 0
        var open = false
        val sm = HomeKeyStateMachine(
            schedule = scheduler::schedule,
            cancelAll = scheduler::cancelAll,
            modeProvider = { HomeActivationMode.LONG_PRESS },
            isOverlayOpen = { open },
            shouldInterceptNow = { true },
            onToggleOverlay = { toggled++; open = !open },
            onPassThroughHome = { passThrough++ },
            onEmergencyHide = { open = false }
        )

        assertTrue(sm.onHomeEvent(isDown = true))
        scheduler.fire()
        assertEquals(1, toggled)
        assertEquals(0, passThrough)
        assertTrue(open)

        assertTrue(sm.onHomeEvent(isDown = false))
        assertEquals(1, toggled)
        assertTrue(open)
        assertEquals(0, passThrough)
    }

    @Test
    fun emergencyHoldWhileOpen_forceHidesAndPassesHome() {
        val scheduler = FakeScheduler()
        var emergency = 0
        var passThrough = 0
        var toggled = 0
        var open = true
        val sm = HomeKeyStateMachine(
            schedule = scheduler::schedule,
            cancelAll = scheduler::cancelAll,
            modeProvider = { HomeActivationMode.SINGLE_PRESS },
            isOverlayOpen = { open },
            shouldInterceptNow = { true },
            onToggleOverlay = { toggled++ },
            onPassThroughHome = { passThrough++ },
            onEmergencyHide = { emergency++; open = false }
        )

        assertTrue(sm.onHomeEvent(isDown = true))
        assertEquals(HomeKeyStateMachine.DEFAULT_EMERGENCY_HOLD_MS, scheduler.pendingDelay)
        scheduler.fire()

        assertEquals(1, emergency)
        assertEquals(1, passThrough)
        assertEquals(0, toggled)
        assertFalse(open)

        sm.onHomeEvent(isDown = false)
        assertEquals(0, toggled)
    }

    @Test
    fun doesNotInterceptWhenShouldInterceptFalse() {
        val scheduler = FakeScheduler()
        val sm = HomeKeyStateMachine(
            schedule = scheduler::schedule,
            cancelAll = scheduler::cancelAll,
            modeProvider = { HomeActivationMode.SINGLE_PRESS },
            isOverlayOpen = { false },
            shouldInterceptNow = { false },
            onToggleOverlay = {},
            onPassThroughHome = {},
            onEmergencyHide = {}
        )

        assertFalse(sm.onHomeEvent(isDown = true))
        assertFalse(sm.onHomeEvent(isDown = false))
    }
}
