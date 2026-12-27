package com.thor.silkoverlay.system

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import com.thor.silkoverlay.privileged.SilkPrivilegedClient
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure math helpers for brightness conversion and stepping (unit-tested).
 */
object BrightnessMath {
    fun clampPercent(percent: Int): Int = percent.coerceIn(0, 100)

    fun stepPercent(currentPercent: Int, direction: Int, step: Int): Int {
        val safeStep = step.coerceIn(1, 50)
        return (currentPercent + direction * safeStep).coerceIn(0, 100)
    }

    fun percentToRaw255(percent: Int): Int {
        val p = percent.coerceIn(0, 100)
        return (1 + (p / 100f) * 254f).roundToInt().coerceIn(1, 255)
    }

    fun raw255ToPercent(raw: Int): Int {
        val r = raw.coerceIn(0, 255)
        if (r <= 1) return 0
        return (((r - 1) / 254f) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun percentToFloat01(percent: Int): Float =
        (percent.coerceIn(0, 100) / 100f).coerceIn(0.005f, 1.0f)

    /**
     * Preserves the user's saved brightness percentage when hardware read-back differs
     * only due to AMOLED backlight spline rounding (within ±[tolerance]%), while adopting
     * genuine external changes (> [tolerance]%).
     */
    fun reconcilePercentWithHardware(
        savedPercent: Int,
        hardwarePercent: Int,
        tolerance: Int = 2
    ): Int {
        val hw = hardwarePercent.coerceIn(0, 100)
        if (savedPercent in 0..100 && abs(savedPercent - hw) <= tolerance) {
            return savedPercent
        }
        return hw
    }
}

/**
 * Controls both displays independently or together on the AYN Thor:
 * - Top screen: displayId = 0 (Settings.System.SCREEN_BRIGHTNESS + AYN SettingsController)
 * - Bottom screen: displayId = 4 (AYN SettingsController + dual_screen_brightness_level)
 *
 * Uses a single-thread executor with target coalescing so dragging sliders or holding
 * trigger buttons keeps the overlay at 120 FPS.
 */
@SuppressLint("PrivateApi")
class AynDisplayBrightnessController(context: Context) {
    private val appContext = context.applicationContext
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)
    private val statePrefs = appContext.getSharedPreferences(STATE_PREFS_NAME, Context.MODE_PRIVATE)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SilkBrightness").apply { isDaemon = true }
    }

    private val pendingTopPercent = AtomicInteger(UNSET)
    private val pendingBottomPercent = AtomicInteger(UNSET)

    @Volatile
    private var drainScheduled = false

    @Volatile
    private var lastTopWriteElapsedMs: Long = 0L

    @Volatile
    private var lastBottomWriteElapsedMs: Long = 0L

    @Volatile
    private var cachedTopPercent: Int = statePrefs.getInt(KEY_LAST_TOP_BRIGHTNESS, UNSET)

    @Volatile
    private var cachedBottomPercent: Int = statePrefs.getInt(KEY_LAST_BOTTOM_BRIGHTNESS, UNSET)

    fun resolveBottomDisplayId(): Int {
        val displays = displayManager?.displays ?: return DEFAULT_AYN_BOTTOM_DISPLAY_ID
        val exact = displays.firstOrNull { it.displayId == DEFAULT_AYN_BOTTOM_DISPLAY_ID }
        if (exact != null) return exact.displayId
        val secondary = displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        return secondary?.displayId ?: DEFAULT_AYN_BOTTOM_DISPLAY_ID
    }

    fun hasAynSettingsController(): Boolean = getSettingsControllerBinder() != null

    fun getCachedTopPercent(): Int =
        if (cachedTopPercent in 0..100) cachedTopPercent else readTopScreenPercent()

    fun getCachedBottomPercent(): Int =
        if (cachedBottomPercent in 0..100) cachedBottomPercent else readBottomScreenPercent()

    fun readTopScreenPercent(): Int {
        val now = SystemClock.elapsedRealtime()
        val cached = cachedTopPercent
        if (cached in 0..100 &&
            (pendingTopPercent.get() != UNSET ||
                (lastTopWriteElapsedMs > 0L && now - lastTopWriteElapsedMs < WRITE_SETTLE_WINDOW_MS))
        ) {
            return cached
        }

        val privVal = SilkPrivilegedClient.getDisplayBrightness(appContext, Display.DEFAULT_DISPLAY)
        val hwPct = if (privVal in 0f..1f) {
            (privVal * 100f).roundToInt().coerceIn(0, 100)
        } else {
            val topRaw = readTopRaw255()
            if (topRaw in 1..255) BrightnessMath.raw255ToPercent(topRaw) else -1
        }
        val saved = statePrefs.getInt(KEY_LAST_TOP_BRIGHTNESS, UNSET)
        val pct = if (hwPct in 0..100) {
            BrightnessMath.reconcilePercentWithHardware(saved, hwPct, tolerance = 2)
        } else {
            saved.takeIf { it in 0..100 } ?: cached.takeIf { it in 0..100 } ?: 55
        }
        cachedTopPercent = pct
        if (pct != saved) {
            statePrefs.edit().putInt(KEY_LAST_TOP_BRIGHTNESS, pct).apply()
        }
        return pct
    }

    fun readBottomScreenPercent(): Int {
        val now = SystemClock.elapsedRealtime()
        val cached = cachedBottomPercent
        if (cached in 0..100 &&
            (pendingBottomPercent.get() != UNSET ||
                (lastBottomWriteElapsedMs > 0L && now - lastBottomWriteElapsedMs < WRITE_SETTLE_WINDOW_MS))
        ) {
            return cached
        }

        val bottomId = resolveBottomDisplayId()
        val privVal = SilkPrivilegedClient.getDisplayBrightness(appContext, bottomId)
        val hwPct = if (privVal in 0f..1f) {
            (privVal * 100f).roundToInt().coerceIn(0, 100)
        } else {
            val bottomRaw = readBottomRaw255(bottomId)
            when {
                bottomRaw in 1..255 -> BrightnessMath.raw255ToPercent(bottomRaw)
                else -> readDualSettingPercent() ?: -1
            }
        }
        val saved = statePrefs.getInt(KEY_LAST_BOTTOM_BRIGHTNESS, UNSET)
        val pct = if (hwPct in 0..100) {
            BrightnessMath.reconcilePercentWithHardware(saved, hwPct, tolerance = 2)
        } else {
            saved.takeIf { it in 0..100 } ?: cached.takeIf { it in 0..100 } ?: 55
        }
        cachedBottomPercent = pct
        if (pct != saved) {
            statePrefs.edit().putInt(KEY_LAST_BOTTOM_BRIGHTNESS, pct).apply()
        }
        return pct
    }

    fun readCurrentPercent(): Int {
        val top = readTopScreenPercent()
        val bottom = readBottomScreenPercent()
        return ((top + bottom) / 2f).roundToInt().coerceIn(0, 100)
    }

    fun setTopScreenPercent(percent: Int): Int {
        val clamped = BrightnessMath.clampPercent(percent)
        cachedTopPercent = clamped
        lastTopWriteElapsedMs = SystemClock.elapsedRealtime()
        statePrefs.edit().putInt(KEY_LAST_TOP_BRIGHTNESS, clamped).apply()
        pendingTopPercent.set(clamped)
        scheduleDrain()
        return clamped
    }

    fun setBottomScreenPercent(percent: Int): Int {
        val clamped = BrightnessMath.clampPercent(percent)
        cachedBottomPercent = clamped
        lastBottomWriteElapsedMs = SystemClock.elapsedRealtime()
        statePrefs.edit().putInt(KEY_LAST_BOTTOM_BRIGHTNESS, clamped).apply()
        pendingBottomPercent.set(clamped)
        scheduleDrain()
        return clamped
    }

    fun setBothScreensPercent(percent: Int): Int {
        val clamped = BrightnessMath.clampPercent(percent)
        val now = SystemClock.elapsedRealtime()
        cachedTopPercent = clamped
        cachedBottomPercent = clamped
        lastTopWriteElapsedMs = now
        lastBottomWriteElapsedMs = now
        statePrefs.edit()
            .putInt(KEY_LAST_TOP_BRIGHTNESS, clamped)
            .putInt(KEY_LAST_BOTTOM_BRIGHTNESS, clamped)
            .apply()
        pendingTopPercent.set(clamped)
        pendingBottomPercent.set(clamped)
        scheduleDrain()
        return clamped
    }

    /**
     * Steps both displays by the same delta while preserving any user-configured offset
     * between the top and bottom screens.
     */
    fun stepBothScreens(direction: Int, stepPercent: Int): Int {
        val curTop = getCachedTopPercent()
        val curBottom = getCachedBottomPercent()
        val nextTop = BrightnessMath.stepPercent(curTop, direction, stepPercent)
        val nextBottom = BrightnessMath.stepPercent(curBottom, direction, stepPercent)
        val now = SystemClock.elapsedRealtime()
        cachedTopPercent = nextTop
        cachedBottomPercent = nextBottom
        lastTopWriteElapsedMs = now
        lastBottomWriteElapsedMs = now
        statePrefs.edit()
            .putInt(KEY_LAST_TOP_BRIGHTNESS, nextTop)
            .putInt(KEY_LAST_BOTTOM_BRIGHTNESS, nextBottom)
            .apply()
        pendingTopPercent.set(nextTop)
        pendingBottomPercent.set(nextBottom)
        scheduleDrain()
        return ((nextTop + nextBottom) / 2f).roundToInt().coerceIn(0, 100)
    }

    fun release() {
        executor.shutdownNow()
    }

    private fun scheduleDrain() {
        synchronized(this) {
            if (drainScheduled) return
            drainScheduled = true
        }
        executor.execute {
            while (true) {
                val targetTop = pendingTopPercent.getAndSet(UNSET)
                val targetBottom = pendingBottomPercent.getAndSet(UNSET)
                if (targetTop == UNSET && targetBottom == UNSET) {
                    synchronized(this) {
                        if (pendingTopPercent.get() == UNSET && pendingBottomPercent.get() == UNSET) {
                            drainScheduled = false
                            return@execute
                        }
                    }
                    continue
                }
                if (targetTop != UNSET) applyTopScreenSync(targetTop)
                if (targetBottom != UNSET) applyBottomScreenSync(targetBottom)
            }
        }
    }

    private fun applyTopScreenSync(percent: Int) {
        val raw255 = BrightnessMath.percentToRaw255(percent)
        val privOk = SilkPrivilegedClient.setDisplayBrightness(
            context = appContext,
            displayId = Display.DEFAULT_DISPLAY,
            brightness01 = BrightnessMath.percentToFloat01(percent),
            settingPercent = percent
        )
        if (privOk) return

        var settingsWritten = false
        try {
            if (Settings.System.canWrite(appContext)) {
                Settings.System.putInt(
                    appContext.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                settingsWritten = Settings.System.putInt(
                    appContext.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    raw255
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to write SCREEN_BRIGHTNESS", t)
        }

        val binderOk = setAynDisplayBrightness(Display.DEFAULT_DISPLAY, raw255)
        if (!binderOk) {
            setDisplayManagerBrightness(Display.DEFAULT_DISPLAY, BrightnessMath.percentToFloat01(percent))
        }
        if (!settingsWritten && !binderOk && AynPServerClient.isAvailable()) {
            AynPServerClient.exec("settings put system screen_brightness_mode 0", wait = false)
            AynPServerClient.exec("settings put system screen_brightness $raw255", wait = false)
        }
    }

    private fun applyBottomScreenSync(percent: Int) {
        val raw255 = BrightnessMath.percentToRaw255(percent)
        val bottomId = resolveBottomDisplayId()

        val privOk = SilkPrivilegedClient.setDisplayBrightness(
            context = appContext,
            displayId = bottomId,
            brightness01 = BrightnessMath.percentToFloat01(percent),
            settingPercent = percent
        )
        if (privOk) return

        val settingViaPriv = SilkPrivilegedClient.putSystemSetting(
            context = appContext,
            key = KEY_DUAL_SCREEN_BRIGHTNESS_LEVEL,
            value = percent.toString()
        )

        val binderOk = setAynDisplayBrightness(bottomId, raw255)
        if (!binderOk) {
            setDisplayManagerBrightness(bottomId, BrightnessMath.percentToFloat01(percent))
        }

        var dualSettingWritten = settingViaPriv
        if (!dualSettingWritten) {
            try {
                if (Settings.System.canWrite(appContext)) {
                    dualSettingWritten = Settings.System.putInt(
                        appContext.contentResolver,
                        KEY_DUAL_SCREEN_BRIGHTNESS_LEVEL,
                        percent
                    )
                }
            } catch (_: Throwable) {
            }
        }
        if (!dualSettingWritten && AynPServerClient.isAvailable()) {
            AynPServerClient.exec(
                "settings put system $KEY_DUAL_SCREEN_BRIGHTNESS_LEVEL $percent",
                wait = false
            )
        }
    }

    private fun readTopRaw255(): Int {
        val binderVal = getAynDisplayBrightness(Display.DEFAULT_DISPLAY)
        if (binderVal in 1..255) return binderVal
        return try {
            Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (_: Throwable) {
            -1
        }
    }

    private fun readBottomRaw255(bottomDisplayId: Int): Int {
        val binderVal = getAynDisplayBrightness(bottomDisplayId)
        if (binderVal in 1..255) return binderVal
        val dualPct = readDualSettingPercent()
        return if (dualPct != null) BrightnessMath.percentToRaw255(dualPct) else -1
    }

    private fun readDualSettingPercent(): Int? {
        return try {
            Settings.System.getInt(appContext.contentResolver, KEY_DUAL_SCREEN_BRIGHTNESS_LEVEL)
                .coerceIn(0, 100)
        } catch (_: Throwable) {
            try {
                Settings.Secure.getInt(appContext.contentResolver, KEY_DUAL_SCREEN_BRIGHTNESS_LEVEL)
                    .coerceIn(0, 100)
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun getSettingsControllerBinder(): IBinder? {
        return try {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getDeclaredMethod("getService", String::class.java)
            getService.invoke(null, SETTINGS_CONTROLLER_SERVICE) as? IBinder
        } catch (_: Throwable) {
            null
        }
    }

    private fun setAynDisplayBrightness(displayId: Int, rawValue255: Int): Boolean {
        val controller = getSettingsControllerBinder() ?: return false
        val request = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            request.writeInt(displayId)
            request.writeInt(rawValue255)
            request.writeBoolean(false)
            if (!controller.transact(TX_SET_DISPLAY_BRIGHTNESS, request, reply, 0)) return false
            reply.readException()
            true
        } catch (t: Throwable) {
            Log.d(TAG, "SettingsController setBrightness($displayId, $rawValue255) failed", t)
            false
        } finally {
            reply.recycle()
            request.recycle()
        }
    }

    private fun getAynDisplayBrightness(displayId: Int): Int {
        val controller = getSettingsControllerBinder() ?: return -1
        val request = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            request.writeInt(displayId)
            if (!controller.transact(TX_GET_DISPLAY_BRIGHTNESS, request, reply, 0)) return -1
            reply.readException()
            reply.readInt()
        } catch (_: Throwable) {
            -1
        } finally {
            reply.recycle()
            request.recycle()
        }
    }

    private fun setDisplayManagerBrightness(displayId: Int, brightness01: Float): Boolean {
        val dm = displayManager ?: return false
        return try {
            val method = DisplayManager::class.java.getMethod(
                "setBrightness",
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType
            )
            method.invoke(dm, displayId, brightness01)
            true
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        private const val TAG = "AynBrightness"
        private const val STATE_PREFS_NAME = "silk_brightness_state"
        private const val KEY_LAST_TOP_BRIGHTNESS = "last_top_brightness_percent"
        private const val KEY_LAST_BOTTOM_BRIGHTNESS = "last_bottom_brightness_percent"
        private const val WRITE_SETTLE_WINDOW_MS = 1_500L
        private const val UNSET = -1
        private const val DEFAULT_AYN_BOTTOM_DISPLAY_ID = 4
        private const val SETTINGS_CONTROLLER_SERVICE = "SettingsController"
        private const val TX_GET_DISPLAY_BRIGHTNESS = 16385
        private const val TX_SET_DISPLAY_BRIGHTNESS = 16386
        private const val KEY_DUAL_SCREEN_BRIGHTNESS_LEVEL = "dual_screen_brightness_level"
    }
}
