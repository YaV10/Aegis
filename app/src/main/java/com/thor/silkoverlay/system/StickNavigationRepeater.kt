package com.thor.silkoverlay.system

import kotlin.math.abs

/**
 * Two-stage console-style repeater for analog stick / hat navigation.
 *
 * - Emits one immediate step when crossing [pressThreshold].
 * - Waits [initialHoldDelayMs] before starting auto-repeat every [repeatIntervalMs].
 * - Releases below [releaseThreshold] so quick flicks immediately allow the next flick.
 * - Locks onto the dominant axis while held to prevent diagonal double-moves.
 */
class StickNavigationRepeater(
    private val pressThreshold: Float = 0.65f,
    private val releaseThreshold: Float = 0.30f,
    private val initialHoldDelayMs: Long = 380L,
    private val repeatIntervalMs: Long = 185L
) {
    private var activeDirX: Int = 0
    private var activeDirY: Int = 0
    private var nextRepeatAtMs: Long = 0L

    fun onAxes(x: Float, y: Float, nowMs: Long): Pair<Int, Int> {
        val absX = abs(x)
        val absY = abs(y)
        val curDirX: Int
        val curDirY: Int

        if (activeDirX != 0) {
            curDirX = when {
                absX < releaseThreshold -> 0
                x * activeDirX < 0f && absX >= pressThreshold -> if (x < 0f) -1 else 1
                else -> activeDirX
            }
            curDirY = 0
        } else if (activeDirY != 0) {
            curDirY = when {
                absY < releaseThreshold -> 0
                y * activeDirY < 0f && absY >= pressThreshold -> if (y < 0f) -1 else 1
                else -> activeDirY
            }
            curDirX = 0
        } else {
            if (absX >= pressThreshold || absY >= pressThreshold) {
                if (absX >= absY) {
                    curDirX = if (x < 0f) -1 else 1
                    curDirY = 0
                } else {
                    curDirX = 0
                    curDirY = if (y < 0f) -1 else 1
                }
            } else {
                curDirX = 0
                curDirY = 0
            }
        }

        if (curDirX == 0 && curDirY == 0) {
            reset()
            return 0 to 0
        }

        val directionChanged = curDirX != activeDirX || curDirY != activeDirY
        return if (directionChanged) {
            activeDirX = curDirX
            activeDirY = curDirY
            nextRepeatAtMs = nowMs + initialHoldDelayMs
            curDirX to curDirY
        } else if (nowMs >= nextRepeatAtMs) {
            nextRepeatAtMs = nowMs + repeatIntervalMs
            curDirX to curDirY
        } else {
            0 to 0
        }
    }

    fun reset() {
        activeDirX = 0
        activeDirY = 0
        nextRepeatAtMs = 0L
    }
}
