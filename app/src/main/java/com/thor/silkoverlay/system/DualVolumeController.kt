package com.thor.silkoverlay.system

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.thor.silkoverlay.privileged.SilkPrivilegedClient
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Pure math helpers for reconciling UI volume percentages (e.g. 5% steps)
 * with discrete hardware volume steps (0..15 on AYN Thor) without drift on reopen.
 */
object VolumeMath {
    fun percentToStep(percent: Int, minVol: Int, maxVol: Int): Int {
        if (maxVol <= minVol) return minVol
        val p = percent.coerceIn(0, 100)
        return ((p / 100f) * (maxVol - minVol) + minVol).roundToInt().coerceIn(minVol, maxVol)
    }

    fun stepToPercent(step: Int, minVol: Int, maxVol: Int): Int {
        if (maxVol <= minVol) return 0
        val s = step.coerceIn(minVol, maxVol)
        return (((s - minVol).toFloat() / (maxVol - minVol)) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun reconcilePercentWithHardware(
        savedPercent: Int,
        currentStep: Int,
        minVol: Int,
        maxVol: Int
    ): Int {
        if (maxVol <= minVol) return 0
        val clampedStep = currentStep.coerceIn(minVol, maxVol)
        if (savedPercent in 0..100 && percentToStep(savedPercent, minVol, maxVol) == clampedStep) {
            return savedPercent
        }
        return stepToPercent(clampedStep, minVol, maxVol)
    }

    /**
     * Steps top and bottom screen volume percentages together while preserving any
     * intentional offset between the two displays.
     */
    fun stepPairedPercent(
        topPercent: Int,
        bottomPercent: Int,
        direction: Int,
        stepPercent: Int
    ): Pair<Int, Int> {
        val delta = direction * stepPercent.coerceIn(1, 50)
        val nextTop = (topPercent + delta).coerceIn(0, 100)
        val nextBottom = (bottomPercent + delta).coerceIn(0, 100)
        return nextTop to nextBottom
    }
}

/**
 * Adjusts media volume, notification volume, and AYN Thor's independent secondary screen volume
 * silently (flags = 0 so Android never pops its native volume UI over our Cocoon overlay).
 * Persists user-chosen percentages so reopening never drifts to nearest 1/15 hardware step.
 */
class DualVolumeController(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val statePrefs = appContext.getSharedPreferences(STATE_PREFS_NAME, Context.MODE_PRIVATE)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SilkVolume").apply { isDaemon = true }
    }

    private val pendingSecondaryStep = AtomicInteger(UNSET)
    @Volatile
    private var drainScheduled = false

    @Volatile
    private var lastTopWriteElapsedMs: Long = 0L

    @Volatile
    private var lastSecondaryWriteElapsedMs: Long = 0L

    @Volatile
    private var cachedPercent: Int = statePrefs.getInt(KEY_LAST_VOLUME_PERCENT, UNSET).let {
        if (it in 0..100) it else 50
    }

    @Volatile
    private var cachedSecondaryPercent: Int = statePrefs.getInt(KEY_LAST_SECONDARY_VOLUME_PERCENT, UNSET).let {
        if (it in 0..100) it else 0
    }

    @Volatile
    private var cachedNotifPercent: Int = statePrefs.getInt(KEY_LAST_NOTIF_VOLUME_PERCENT, UNSET).let {
        if (it in 0..100) it else 50
    }

    fun getCachedTopPercent(): Int = cachedPercent

    fun getCachedSecondaryPercent(): Int = cachedSecondaryPercent

    fun readCurrentPercent(): Int {
        val now = SystemClock.elapsedRealtime()
        if (lastTopWriteElapsedMs > 0L && now - lastTopWriteElapsedMs < TOP_WRITE_SETTLE_WINDOW_MS) {
            return cachedPercent
        }
        val am = audioManager ?: return cachedPercent
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val minVol = am.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (maxVol <= minVol) return 0

        val savedPercent = statePrefs.getInt(KEY_LAST_VOLUME_PERCENT, UNSET)
        val pct = VolumeMath.reconcilePercentWithHardware(savedPercent, curVol, minVol, maxVol)
        cachedPercent = pct
        if (pct != savedPercent) {
            statePrefs.edit().putInt(KEY_LAST_VOLUME_PERCENT, pct).apply()
        }
        return pct
    }

    fun setTopVolumePercent(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        cachedPercent = clamped
        lastTopWriteElapsedMs = SystemClock.elapsedRealtime()
        statePrefs.edit().putInt(KEY_LAST_VOLUME_PERCENT, clamped).apply()

        val am = audioManager
        if (am != null) {
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val minVol = am.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            val targetStep = VolumeMath.percentToStep(clamped, minVol, maxVol)
            try {
                // flags = 0 suppresses Android's native volume HUD popup
                am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to set STREAM_MUSIC volume", t)
            }
        }
        return clamped
    }

    fun setVolumePercent(percent: Int): Int = setGlobalVolumePercent(percent)

    fun readGlobalVolumePercent(): Int {
        val top = readCurrentPercent()
        return if (hasSecondaryVolumeSetting()) {
            val bottom = readSecondaryScreenPercent()
            ((top + bottom) / 2f).roundToInt().coerceIn(0, 100)
        } else {
            top
        }
    }

    fun setGlobalVolumePercent(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        setTopVolumePercent(clamped)
        setSecondaryScreenPercent(clamped)
        return clamped
    }

    fun stepGlobalVolume(direction: Int, stepPercent: Int): Int {
        val curTop = if (cachedPercent in 0..100) cachedPercent else readCurrentPercent()
        val curBottom = if (cachedSecondaryPercent in 0..100) cachedSecondaryPercent else readSecondaryScreenPercent()
        val (nextTop, nextBottom) = VolumeMath.stepPairedPercent(
            topPercent = curTop,
            bottomPercent = curBottom,
            direction = direction,
            stepPercent = stepPercent
        )
        setTopVolumePercent(nextTop)
        setSecondaryScreenPercent(nextBottom)
        return ((nextTop + nextBottom) / 2f).roundToInt().coerceIn(0, 100)
    }

    fun stepVolume(direction: Int, stepPercent: Int): Int = stepGlobalVolume(direction, stepPercent)

    private fun hasSecondaryVolumeSetting(): Boolean {
        return try {
            Settings.System.getInt(appContext.contentResolver, KEY_SECONDARY_SCREEN_VOLUME_LEVEL)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun readSecondaryScreenPercent(): Int {
        val now = SystemClock.elapsedRealtime()
        if (pendingSecondaryStep.get() != UNSET ||
            (lastSecondaryWriteElapsedMs > 0L && now - lastSecondaryWriteElapsedMs < SECONDARY_WRITE_SETTLE_WINDOW_MS)
        ) {
            return cachedSecondaryPercent
        }
        val step = try {
            Settings.System.getInt(appContext.contentResolver, KEY_SECONDARY_SCREEN_VOLUME_LEVEL)
        } catch (_: Throwable) {
            return cachedSecondaryPercent
        }
        val saved = statePrefs.getInt(KEY_LAST_SECONDARY_VOLUME_PERCENT, UNSET)
        val pct = VolumeMath.reconcilePercentWithHardware(saved, step, 0, SECONDARY_MAX_STEP)
        cachedSecondaryPercent = pct
        if (pct != saved) {
            statePrefs.edit().putInt(KEY_LAST_SECONDARY_VOLUME_PERCENT, pct).apply()
        }
        return pct
    }

    fun setSecondaryScreenPercent(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        cachedSecondaryPercent = clamped
        lastSecondaryWriteElapsedMs = SystemClock.elapsedRealtime()
        statePrefs.edit().putInt(KEY_LAST_SECONDARY_VOLUME_PERCENT, clamped).apply()
        val targetStep = VolumeMath.percentToStep(clamped, 0, SECONDARY_MAX_STEP)
        pendingSecondaryStep.set(targetStep)
        scheduleSecondaryDrain()
        return clamped
    }

    fun readNotificationPercent(): Int {
        val am = audioManager ?: return cachedNotifPercent
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)
        val minVol = am.getStreamMinVolume(AudioManager.STREAM_NOTIFICATION)
        val curVol = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
        if (maxVol <= minVol) return 0
        val saved = statePrefs.getInt(KEY_LAST_NOTIF_VOLUME_PERCENT, UNSET)
        val pct = VolumeMath.reconcilePercentWithHardware(saved, curVol, minVol, maxVol)
        cachedNotifPercent = pct
        if (pct != saved) {
            statePrefs.edit().putInt(KEY_LAST_NOTIF_VOLUME_PERCENT, pct).apply()
        }
        return pct
    }

    fun setNotificationPercent(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        cachedNotifPercent = clamped
        statePrefs.edit().putInt(KEY_LAST_NOTIF_VOLUME_PERCENT, clamped).apply()
        val am = audioManager
        if (am != null) {
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)
            val minVol = am.getStreamMinVolume(AudioManager.STREAM_NOTIFICATION)
            val targetStep = VolumeMath.percentToStep(clamped, minVol, maxVol)
            try {
                am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, targetStep, 0)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to set STREAM_NOTIFICATION volume", t)
            }
        }
        return clamped
    }

    fun release() {
        executor.shutdownNow()
    }

    private fun scheduleSecondaryDrain() {
        synchronized(this) {
            if (drainScheduled) return
            drainScheduled = true
        }
        executor.execute {
            while (true) {
                val target = pendingSecondaryStep.getAndSet(UNSET)
                if (target == UNSET) {
                    synchronized(this) {
                        if (pendingSecondaryStep.get() == UNSET) {
                            drainScheduled = false
                            return@execute
                        }
                    }
                    continue
                }
                syncSecondaryVolume(target)
            }
        }
    }

    private fun isHeadphonesConnected(): Boolean {
        val am = audioManager ?: return false
        return try {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
                dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun syncSecondaryVolume(step: Int) {
        val stepStr = step.toString()
        val privOk = SilkPrivilegedClient.putSystemSetting(
            context = appContext,
            key = KEY_SECONDARY_SCREEN_VOLUME_LEVEL,
            value = stepStr
        )
        if (isHeadphonesConnected()) {
            SilkPrivilegedClient.putSystemSetting(
                context = appContext,
                key = KEY_SECONDARY_SCREEN_VOLUME_LEVEL_HP,
                value = stepStr
            )
        }
        if (privOk) return

        val written = try {
            if (Settings.System.canWrite(appContext)) {
                Settings.System.putInt(
                    appContext.contentResolver,
                    KEY_SECONDARY_SCREEN_VOLUME_LEVEL,
                    step
                )
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
        if (!written && AynPServerClient.isAvailable()) {
            AynPServerClient.exec(
                "settings put system $KEY_SECONDARY_SCREEN_VOLUME_LEVEL $step",
                wait = false
            )
        }
    }

    companion object {
        private const val TAG = "DualVolumeController"
        private const val STATE_PREFS_NAME = "silk_volume_state"
        private const val KEY_LAST_VOLUME_PERCENT = "last_volume_percent"
        private const val KEY_LAST_SECONDARY_VOLUME_PERCENT = "last_secondary_volume_percent"
        private const val KEY_LAST_NOTIF_VOLUME_PERCENT = "last_notif_volume_percent"
        private const val UNSET = -1
        private const val TOP_WRITE_SETTLE_WINDOW_MS = 400L
        private const val SECONDARY_WRITE_SETTLE_WINDOW_MS = 1_500L
        private const val SECONDARY_MAX_STEP = 15
        private const val KEY_SECONDARY_SCREEN_VOLUME_LEVEL = "secondary_screen_volume_level"
        private const val KEY_SECONDARY_SCREEN_VOLUME_LEVEL_HP = "secondary_screen_volume_level_for_headphones"
    }
}
