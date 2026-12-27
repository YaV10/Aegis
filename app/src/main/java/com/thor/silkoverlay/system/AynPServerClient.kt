package com.thor.silkoverlay.system

import android.annotation.SuppressLint
import android.os.IBinder
import android.os.Parcel
import android.util.Log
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
}
