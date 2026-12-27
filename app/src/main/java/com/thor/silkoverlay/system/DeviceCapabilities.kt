package com.thor.silkoverlay.system

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import com.thor.silkoverlay.service.AegisNotificationListenerService

data class DeviceCapabilities(
    val hasSecondaryDisplay: Boolean,
    val hasPServer: Boolean,
    val hasMappingService: Boolean,
    val supports120Hz: Boolean,
    val supportsJoystickLed: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val hasMediaSessionAccess: Boolean
)

object DeviceCapabilitiesDetector {
    private const val KEY_LED_BRIGHTNESS = "led_light_brightness_percent"

    fun hasSecondaryDisplay(context: Context): Boolean {
        return try {
            val dm = context.getSystemService(DisplayManager::class.java) ?: return false
            dm.displays.any { it.displayId != Display.DEFAULT_DISPLAY }
        } catch (_: Throwable) {
            false
        }
    }

    fun detect(context: Context): DeviceCapabilities {
        val dm = try {
            context.getSystemService(DisplayManager::class.java)
        } catch (_: Throwable) {
            null
        }
        val displays = try {
            dm?.displays.orEmpty()
        } catch (_: Throwable) {
            emptyArray()
        }
        val hasSecondary = displays.any { it.displayId != Display.DEFAULT_DISPLAY }
        val defaultDisplay = displays.firstOrNull { it.displayId == Display.DEFAULT_DISPLAY }
        val supports120Hz = try {
            defaultDisplay?.supportedModes?.any { it.refreshRate >= 90f } == true
        } catch (_: Throwable) {
            false
        }
        val supportsLed = try {
            Settings.System.getString(context.contentResolver, KEY_LED_BRIGHTNESS) != null
        } catch (_: Throwable) {
            false
        }
        val ignoringBattery = try {
            val pm = context.getSystemService(PowerManager::class.java)
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } catch (_: Throwable) {
            false
        }
        return DeviceCapabilities(
            hasSecondaryDisplay = hasSecondary,
            hasPServer = AynPServerClient.isAvailable(),
            hasMappingService = AynMappingHomeClient.isServiceInstalled(context),
            supports120Hz = supports120Hz,
            supportsJoystickLed = supportsLed,
            isIgnoringBatteryOptimizations = ignoringBattery,
            hasMediaSessionAccess = AegisNotificationListenerService.isEnabled(context)
        )
    }
}
