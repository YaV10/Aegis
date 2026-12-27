package com.thor.silkoverlay.system

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.os.IBinder
import android.os.Parcel
import android.provider.Settings
import android.util.Log
import com.thor.silkoverlay.service.AegisNotificationListenerService
import com.thor.silkoverlay.service.SilkAccessibilityService
import java.nio.charset.StandardCharsets

/**
 * Client for the AYN Thor vendor privileged binder service ("PServerBinder").
 *
 * Protocol:
 * - Service name: "PServerBinder"
 * - Transaction code: 0
 * - Request parcel: writeStringArray(arrayOf(command, waitFlag)) where waitFlag is "1" or "0"
 * - Reply parcel: createByteArray() stdout UTF-8 bytes
 */
@SuppressLint("PrivateApi")
object AynPServerClient {
    private const val TAG = "AynPServerClient"
    private const val SERVICE_NAME = "PServerBinder"
    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    @Volatile
    private var cachedBinder: IBinder? = null

    fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

    fun isValidPackageName(pkg: String): Boolean = PACKAGE_NAME_REGEX.matches(pkg)

    private fun getBinder(): IBinder? {
        val current = cachedBinder
        if (current != null && current.isBinderAlive) return current
        return try {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, SERVICE_NAME) as? IBinder
            if (binder != null) {
                cachedBinder = binder
            } else if (cachedBinder === current) {
                cachedBinder = null
            }
            binder
        } catch (t: Throwable) {
            Log.d(TAG, "$SERVICE_NAME unavailable", t)
            null
        }
    }

    fun isAvailable(): Boolean = getBinder() != null

    fun exec(command: String, wait: Boolean = true): Result<String> {
        val binder = getBinder()
            ?: return Result.failure(IllegalStateException("$SERVICE_NAME is not available"))
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeStringArray(arrayOf(command, if (wait) "1" else "0"))
            binder.transact(0, data, reply, 0)
            val bytes = reply.createByteArray()
            val output = if (bytes != null) {
                String(bytes, StandardCharsets.UTF_8).trimEnd()
            } else {
                ""
            }
            Result.success(output)
        } catch (t: Throwable) {
            Log.w(TAG, "PServerBinder exec failed: $command", t)
            Result.failure(t)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /**
     * Grants all required permissions for Silk Overlay on AYN Thor and appends
     * [SilkAccessibilityService] to enabled_accessibility_services without clobbering others.
     */
    fun ensurePermissionsGranted(context: Context): Boolean {
        if (!isAvailable()) return false
        val pkg = context.packageName
        if (!isValidPackageName(pkg)) return false
        val qPkg = shellQuote(pkg)

        val commands = listOf(
            "appops set $qPkg SYSTEM_ALERT_WINDOW allow",
            "appops set --uid $qPkg SYSTEM_ALERT_WINDOW allow",
            "appops set $qPkg WRITE_SETTINGS allow",
            "appops set --uid $qPkg WRITE_SETTINGS allow",
            "appops set $qPkg GET_USAGE_STATS allow",
            "appops set $qPkg MANAGE_EXTERNAL_STORAGE allow",
            "appops set --uid $qPkg MANAGE_EXTERNAL_STORAGE allow",
            "pm grant $qPkg android.permission.WRITE_SECURE_SETTINGS",
            "pm grant $qPkg android.permission.PACKAGE_USAGE_STATS",
            "pm grant $qPkg android.permission.POST_NOTIFICATIONS",
            "cmd notification allow_listener $pkg/${AegisNotificationListenerService::class.java.name}",
            "dumpsys deviceidle whitelist +$pkg"
        )
        commands.forEach { exec(it, wait = true) }

        enableAccessibilityServiceSafely(context)
        return true
    }

    private fun enableAccessibilityServiceSafely(context: Context) {
        val target = ComponentName(context, SilkAccessibilityService::class.java).flattenToString()
        val existing = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
        } catch (_: Throwable) {
            exec("settings get secure enabled_accessibility_services", wait = true)
                .getOrDefault("")
                .takeUnless { it == "null" }
                .orEmpty()
        }

        val entries = existing
            .split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            .toMutableList()

        val shortTarget = ComponentName(context, SilkAccessibilityService::class.java).flattenToShortString()
        val alreadyEnabled = entries.any {
            it.equals(target, ignoreCase = true) || it.equals(shortTarget, ignoreCase = true)
        }
        if (!alreadyEnabled) {
            entries.add(target)
        }

        val merged = entries.joinToString(":")
        exec("settings put secure enabled_accessibility_services ${shellQuote(merged)}", wait = true)
        exec("settings put secure accessibility_enabled 1", wait = true)
    }
}
