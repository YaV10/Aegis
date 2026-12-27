package com.thor.silkoverlay.system

/**
 * Pure Kotlin state machine for hold-to-quit interactions (e.g., holding X or the Quitter tile
 * for 650 ms before terminating the active game/app).
 */
class QuitHoldController(
    private val holdDurationMs: Long = DEFAULT_HOLD_DURATION_MS,
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit,
    private val cancelScheduled: () -> Unit,
    private val nowMs: () -> Long,
    private val onHoldingChanged: (isHolding: Boolean) -> Unit,
    private val onShortPress: () -> Unit,
    private val onHoldCompleted: () -> Unit
) {
    private var isHolding = false
    private var completedInPress = false
    private var downAtMs = 0L
    private var generation = 0

    fun onPressDown() {
        if (isHolding || completedInPress) return
        isHolding = true
        completedInPress = false
        downAtMs = nowMs()
        val myGen = ++generation
        onHoldingChanged(true)
        schedule(holdDurationMs) {
            if (myGen == generation && isHolding) {
                isHolding = false
                completedInPress = true
                onHoldingChanged(false)
                onHoldCompleted()
            }
        }
    }

    fun onPressUp() {
        if (!isHolding) {
            completedInPress = false
            return
        }
        val elapsed = (nowMs() - downAtMs).coerceAtLeast(0L)
        generation++
        cancelScheduled()
        isHolding = false
        val wasCompleted = completedInPress
        completedInPress = false
        onHoldingChanged(false)
        if (!wasCompleted && elapsed < holdDurationMs) {
            onShortPress()
        }
    }

    fun reset() {
        val wasHolding = isHolding
        generation++
        cancelScheduled()
        isHolding = false
        completedInPress = false
        downAtMs = 0L
        if (wasHolding) {
            onHoldingChanged(false)
        }
    }

    companion object {
        const val DEFAULT_HOLD_DURATION_MS = 650L
    }
}
