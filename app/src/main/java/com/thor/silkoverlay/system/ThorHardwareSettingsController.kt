package com.thor.silkoverlay.system

import android.content.Context
import android.provider.Settings
import com.thor.silkoverlay.privileged.SilkPrivilegedClient
import java.util.concurrent.Executors
import kotlin.math.roundToInt

data class DetailedHardwareState(
    val topBrightnessPercent: Int = 60,
    val bottomBrightnessPercent: Int = 60,
    val mediaVolumePercent: Int = 50,
    val secondaryVolumePercent: Int = 0,
    val notificationVolumePercent: Int = 50,
    val is120Hz: Boolean = false,
    val nightLightEnabled: Boolean = false,
    val joystickLedPercent: Int = 7,
    val hapticsEnabled: Boolean = true
)

/**
 * Reads and updates AYN Thor hardware display, LED, refresh rate, and haptic settings
 * via Android Settings (falling back asynchronously to PServerBinder if write perms are restricted).
 */
class ThorHardwareSettingsController(context: Context) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SilkHwSettings").apply { isDaemon = true }
    }

    fun readState(
        brightnessController: AynDisplayBrightnessController,
        volumeController: DualVolumeController
    ): DetailedHardwareState {
        val peakHz = try {
            Settings.System.getFloat(appContext.contentResolver, KEY_PEAK_REFRESH_RATE, 60f)
        } catch (_: Throwable) {
            60f
        }
        val night = try {
            Settings.Secure.getInt(appContext.contentResolver, KEY_NIGHT_DISPLAY_ACTIVATED, 0) == 1
        } catch (_: Throwable) {
            false
        }
        val ledFloat = try {
            Settings.System.getFloat(appContext.contentResolver, KEY_LED_BRIGHTNESS, 0.07f)
        } catch (_: Throwable) {
            0.07f
        }
        val vib = try {
            Settings.System.getInt(appContext.contentResolver, KEY_VIBRATE_ON, 1) == 1
        } catch (_: Throwable) {
            true
        }

        return DetailedHardwareState(
            topBrightnessPercent = brightnessController.readTopScreenPercent(),
            bottomBrightnessPercent = brightnessController.readBottomScreenPercent(),
            mediaVolumePercent = volumeController.readCurrentPercent(),
            secondaryVolumePercent = volumeController.readSecondaryScreenPercent(),
            notificationVolumePercent = volumeController.readNotificationPercent(),
            is120Hz = peakHz >= 90f,
            nightLightEnabled = night,
            joystickLedPercent = (ledFloat.coerceIn(0f, 1f) * 100f).roundToInt(),
            hapticsEnabled = vib
        )
    }

    fun setRefreshRate120Hz(enable120: Boolean) {
        val hz = if (enable120) 120.0f else 60.0f
        executor.execute {
            val wroteMin = SilkPrivilegedClient.putSystemSetting(appContext, KEY_MIN_REFRESH_RATE, hz.toString()) ||
                putSystemFloat(KEY_MIN_REFRESH_RATE, hz)
            val wrotePeak = SilkPrivilegedClient.putSystemSetting(appContext, KEY_PEAK_REFRESH_RATE, hz.toString()) ||
                putSystemFloat(KEY_PEAK_REFRESH_RATE, hz)
            if ((!wroteMin || !wrotePeak) && AynPServerClient.isAvailable()) {
                AynPServerClient.exec("settings put system $KEY_MIN_REFRESH_RATE $hz", wait = false)
                AynPServerClient.exec("settings put system $KEY_PEAK_REFRESH_RATE $hz", wait = false)
            }
        }
    }

    fun setNightLight(enabled: Boolean) {
        val v = if (enabled) 1 else 0
        executor.execute {
            val ok = SilkPrivilegedClient.putSystemSetting(appContext, KEY_NIGHT_DISPLAY_ACTIVATED, v.toString(), "secure") ||
                try {
                    Settings.Secure.putInt(appContext.contentResolver, KEY_NIGHT_DISPLAY_ACTIVATED, v)
                } catch (_: Throwable) {
                    false
                }
            if (!ok && AynPServerClient.isAvailable()) {
                AynPServerClient.exec("settings put secure $KEY_NIGHT_DISPLAY_ACTIVATED $v", wait = false)
            }
        }
    }

    fun setJoystickLedPercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        val f = (clamped / 100f).coerceIn(0f, 1f)
        executor.execute {
            val ok = SilkPrivilegedClient.putSystemSetting(appContext, KEY_LED_BRIGHTNESS, f.toString()) ||
                putSystemFloat(KEY_LED_BRIGHTNESS, f)
            if (!ok && AynPServerClient.isAvailable()) {
                AynPServerClient.exec("settings put system $KEY_LED_BRIGHTNESS $f", wait = false)
            }
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        val v = if (enabled) 1 else 0
        executor.execute {
            val ok = SilkPrivilegedClient.putSystemSetting(appContext, KEY_VIBRATE_ON, v.toString()) ||
                try {
                    if (Settings.System.canWrite(appContext)) {
                        Settings.System.putInt(appContext.contentResolver, KEY_VIBRATE_ON, v)
                    } else {
                        false
                    }
                } catch (_: Throwable) {
                    false
                }
            if (!ok && AynPServerClient.isAvailable()) {
                AynPServerClient.exec("settings put system $KEY_VIBRATE_ON $v", wait = false)
            }
        }
    }

    private fun putSystemFloat(key: String, value: Float): Boolean {
        return try {
            if (Settings.System.canWrite(appContext)) {
                Settings.System.putFloat(appContext.contentResolver, key, value)
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun release() {
        executor.shutdownNow()
    }

    companion object {
        private const val KEY_MIN_REFRESH_RATE = "min_refresh_rate"
        private const val KEY_PEAK_REFRESH_RATE = "peak_refresh_rate"
        private const val KEY_NIGHT_DISPLAY_ACTIVATED = "night_display_activated"
        private const val KEY_LED_BRIGHTNESS = "led_light_brightness_percent"
        private const val KEY_VIBRATE_ON = "vibrate_on"
    }
}
