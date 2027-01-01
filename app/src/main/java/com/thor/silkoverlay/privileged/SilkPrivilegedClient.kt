package com.thor.silkoverlay.privileged

import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import com.thor.silkoverlay.system.AynPServerClient

data class RawRunningTask(
    val taskId: Int,
    val displayId: Int,
    val isVisible: Boolean,
    val lastActiveTime: Long,
    val packageName: String,
    val topActivityClass: String?
)

/**
 * Manages the lifecycle and Binder IPC calls to [SilkPrivilegedHelperMain] (running under UID 0
 * via AYN Thor's PServerBinder).
 */
object SilkPrivilegedClient {
    private const val TAG = "SilkPrivClient"
    private const val START_COOLDOWN_MS = 2_000L
    private const val WAIT_FOR_BINDER_MS = 900L
    private const val SHORTCUT_DUMP_CACHE_TTL_MS = 45_000L

    private val lock = Object()
    private val clientDeathToken = Binder()

    @Volatile
    private var helperBinder: IBinder? = null

    @Volatile
    private var lastStartAttemptElapsedMs: Long = 0L

    @Volatile
    private var cachedShortcutsDump: String = ""

    @Volatile
    private var cachedShortcutsTimeMs: Long = 0L

    fun onBinderRegistered(binder: IBinder) {
        synchronized(lock) {
            if (helperBinder === binder && binder.isBinderAlive) return
            helperBinder = binder
            try {
                binder.linkToDeath({
                    synchronized(lock) {
                        if (helperBinder === binder) {
                            Log.w(TAG, "Privileged helper binder died")
                            helperBinder = null
                        }
                    }
                }, 0)
            } catch (_: Throwable) {
            }
            lock.notifyAll()
        }

        // Send our own death token so the helper terminates cleanly when our process dies.
        try {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
                data.writeStrongBinder(clientDeathToken)
                binder.transact(SilkPrivilegedHelperMain.TX_REGISTER_CLIENT, data, reply, 0)
                reply.readException()
                Log.i(TAG, "Privileged helper connected and death-linked")
            } finally {
                data.recycle()
                reply.recycle()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "TX_REGISTER_CLIENT failed", t)
        }
    }

    fun isConnected(): Boolean {
        val b = helperBinder
        return b != null && b.isBinderAlive
    }

    fun pingConnected(): Boolean {
        val b = helperBinder ?: return false
        return b.isBinderAlive && ping(b)
    }

    private fun ping(binder: IBinder): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            binder.transact(SilkPrivilegedHelperMain.TX_PING, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (_: Throwable) {
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun ensureStarted(context: Context) {
        if (isConnected()) return
        if (!AynPServerClient.isAvailable()) return

        val now = SystemClock.elapsedRealtime()
        synchronized(lock) {
            if (helperBinder?.isBinderAlive == true) return
            if (now - lastStartAttemptElapsedMs < START_COOLDOWN_MS) return
            lastStartAttemptElapsedMs = now
        }

        val apkPath = context.applicationInfo.sourceDir ?: return
        // Background inside a subshell with trailing `&` so `sh -c` exits immediately and
        // `init` (PID 1) adopts `app_process` without holding PServerBinder or main thread.
        val cmd = "(CLASSPATH=${AynPServerClient.shellQuote(apkPath)} " +
            "app_process /system/bin ${SilkPrivilegedHelperMain::class.java.name} " +
            "</dev/null >/dev/null 2>&1 &)"
        Thread({
            Log.i(TAG, "Launching privileged helper via PServerBinder")
            AynPServerClient.exec(cmd, wait = false)
        }, "SilkPrivLauncher").apply { isDaemon = true }.start()
    }

    private fun awaitBinder(context: Context, timeoutMs: Long = WAIT_FOR_BINDER_MS): IBinder? {
        val existing = helperBinder
        if (existing != null && existing.isBinderAlive) return existing
        ensureStarted(context)

        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        synchronized(lock) {
            while (helperBinder == null || helperBinder?.isBinderAlive != true) {
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0L) break
                try {
                    lock.wait(remaining)
                } catch (_: InterruptedException) {
                    break
                }
            }
            return helperBinder?.takeIf { it.isBinderAlive }
        }
    }

    /**
     * Removes all matching tasks (across displays 0 & 4 and Recents), force-stops [packageName],
     * and kills any lingering subprocesses via direct Binder calls inside UID 0 helper.
     */
    fun closePackageAndRemoveTasks(context: Context, packageName: String): Boolean {
        if (!AynPServerClient.isValidPackageName(packageName)) return false

        val binder = awaitBinder(context, timeoutMs = 450L)
        if (binder != null) {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
                data.writeString(packageName)
                binder.transact(SilkPrivilegedHelperMain.TX_CLOSE_PACKAGE, data, reply, 0)
                reply.readException()
                val ok = reply.readInt() == 1
                Log.i(TAG, "TX_CLOSE_PACKAGE($packageName) -> $ok")
                return ok
            } catch (t: Throwable) {
                Log.w(TAG, "TX_CLOSE_PACKAGE failed for $packageName", t)
                synchronized(lock) {
                    if (helperBinder === binder) helperBinder = null
                }
            } finally {
                data.recycle()
                reply.recycle()
            }
        }

        // Synchronous one-shot app_process fallback
        if (AynPServerClient.isAvailable()) {
            val apkPath = context.applicationInfo.sourceDir ?: return false
            val cmd = "CLASSPATH=${AynPServerClient.shellQuote(apkPath)} " +
                "app_process /system/bin ${SilkPrivilegedHelperMain::class.java.name} " +
                "--close ${AynPServerClient.shellQuote(packageName)}"
            val res = AynPServerClient.exec(cmd, wait = true)
            Log.i(TAG, "CLI fallback --close $packageName success=${res.isSuccess}")
            return res.isSuccess
        }
        return false
    }

    /**
     * Inspects running/recent task activities, raw baseIntent Parcel strings, process cmdlines,
     * and open game file descriptors for [packageName].
     */
    fun inspectPackageRuntime(context: Context, packageName: String): List<String> {
        if (!AynPServerClient.isValidPackageName(packageName)) return emptyList()
        val binder = awaitBinder(context, timeoutMs = 400L) ?: return emptyList()
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeString(packageName)
            binder.transact(SilkPrivilegedHelperMain.TX_INSPECT_PACKAGE, data, reply, 0)
            reply.readException()
            val list = ArrayList<String>()
            reply.readStringList(list)
            list
        } catch (t: Throwable) {
            Log.w(TAG, "TX_INSPECT_PACKAGE failed for $packageName", t)
            emptyList()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /**
     * Returns cached `dumpsys shortcut` output via the helper's direct `scBinder.dump(fd)` pipe.
     */
    fun getShortcutsDump(context: Context, forceRefresh: Boolean = false): String {
        val now = SystemClock.elapsedRealtime()
        if (!forceRefresh &&
            cachedShortcutsDump.isNotEmpty() &&
            now - cachedShortcutsTimeMs < SHORTCUT_DUMP_CACHE_TTL_MS
        ) {
            return cachedShortcutsDump
        }

        val binder = awaitBinder(context, timeoutMs = 400L) ?: return cachedShortcutsDump
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            binder.transact(SilkPrivilegedHelperMain.TX_DUMP_SHORTCUTS, data, reply, 0)
            reply.readException()
            val dump = reply.readString().orEmpty()
            if (dump.isNotEmpty()) {
                cachedShortcutsDump = dump
                cachedShortcutsTimeMs = now
            }
            dump
        } catch (t: Throwable) {
            Log.w(TAG, "TX_DUMP_SHORTCUTS failed", t)
            cachedShortcutsDump
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun listRunningTasks(context: Context, launcherPkg: String): List<RawRunningTask> {
        val binder = awaitBinder(context, timeoutMs = 400L) ?: return emptyList()
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeString(launcherPkg)
            binder.transact(SilkPrivilegedHelperMain.TX_LIST_TASKS, data, reply, 0)
            reply.readException()
            val lines = ArrayList<String>()
            reply.readStringList(lines)
            lines.mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 5) return@mapNotNull null
                val taskId = parts[0].toIntOrNull() ?: return@mapNotNull null
                val displayId = parts[1].toIntOrNull() ?: 0
                val isVisible = parts[2] == "1"
                val lastActive = parts[3].toLongOrNull() ?: 0L
                val pkg = parts[4].takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val cls = parts.getOrNull(5)?.takeIf { it.isNotBlank() }
                RawRunningTask(taskId, displayId, isVisible, lastActive, pkg, cls)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "TX_LIST_TASKS failed", t)
            emptyList()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun moveTaskToDisplay(context: Context, taskId: Int, targetDisplayId: Int): Boolean {
        val binder = awaitBinder(context, timeoutMs = 450L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeInt(taskId)
            data.writeInt(targetDisplayId)
            binder.transact(SilkPrivilegedHelperMain.TX_MOVE_TASK_TO_DISPLAY, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (t: Throwable) {
            Log.w(TAG, "TX_MOVE_TASK_TO_DISPLAY($taskId, $targetDisplayId) failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun swapDisplays(
        context: Context,
        topDisplayId: Int,
        bottomDisplayId: Int,
        launcherPkg: String
    ): Boolean {
        val binder = awaitBinder(context, timeoutMs = 500L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeInt(topDisplayId)
            data.writeInt(bottomDisplayId)
            data.writeString(launcherPkg)
            binder.transact(SilkPrivilegedHelperMain.TX_SWAP_DISPLAYS, data, reply, 0)
            reply.readException()
            val ok = reply.readInt() == 1
            Log.i(TAG, "TX_SWAP_DISPLAYS($topDisplayId <-> $bottomDisplayId) -> $ok")
            ok
        } catch (t: Throwable) {
            Log.w(TAG, "TX_SWAP_DISPLAYS failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun focusTask(context: Context, taskId: Int, displayId: Int): Boolean {
        val binder = awaitBinder(context, timeoutMs = 450L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeInt(taskId)
            data.writeInt(displayId)
            binder.transact(SilkPrivilegedHelperMain.TX_FOCUS_TASK, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (t: Throwable) {
            Log.w(TAG, "TX_FOCUS_TASK($taskId, $displayId) failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun closeSingleTask(
        context: Context,
        taskId: Int,
        packageName: String,
        protectDisplay0: Boolean = true
    ): Boolean {
        val binder = awaitBinder(context, timeoutMs = 450L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeInt(taskId)
            data.writeString(packageName)
            data.writeInt(if (protectDisplay0) 1 else 0)
            binder.transact(SilkPrivilegedHelperMain.TX_CLOSE_SINGLE_TASK, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (t: Throwable) {
            Log.w(TAG, "TX_CLOSE_SINGLE_TASK($taskId, $packageName) failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun launchShortcut(
        context: Context,
        packageName: String,
        shortcutId: String,
        displayId: Int
    ): Boolean {
        val binder = awaitBinder(context, timeoutMs = 450L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeString(packageName)
            data.writeString(shortcutId)
            data.writeInt(displayId)
            binder.transact(SilkPrivilegedHelperMain.TX_LAUNCH_SHORTCUT, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (t: Throwable) {
            Log.w(TAG, "TX_LAUNCH_SHORTCUT($packageName/$shortcutId, $displayId) failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun startIntentOnDisplay(context: Context, intent: Intent, displayId: Int): Boolean {
        val binder = awaitBinder(context, timeoutMs = 450L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeInt(1)
            intent.writeToParcel(data, 0)
            data.writeInt(displayId)
            binder.transact(SilkPrivilegedHelperMain.TX_START_INTENT, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (t: Throwable) {
            Log.w(TAG, "TX_START_INTENT($displayId) failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun openSystemRecents(context: Context): Boolean {
        val binder = awaitBinder(context, timeoutMs = 400L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            binder.transact(SilkPrivilegedHelperMain.TX_OPEN_RECENTS, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (t: Throwable) {
            Log.w(TAG, "TX_OPEN_RECENTS failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun setDisplayBrightness(
        context: Context,
        displayId: Int,
        brightness01: Float,
        settingPercent: Int
    ): Boolean {
        val binder = awaitBinder(context, timeoutMs = 300L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeInt(displayId)
            data.writeFloat(brightness01)
            data.writeInt(settingPercent)
            binder.transact(SilkPrivilegedHelperMain.TX_SET_DISPLAY_BRIGHTNESS, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (t: Throwable) {
            Log.w(TAG, "TX_SET_DISPLAY_BRIGHTNESS($displayId, $settingPercent) failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun getDisplayBrightness(context: Context, displayId: Int): Float {
        val binder = awaitBinder(context, timeoutMs = 250L) ?: return -1f
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeInt(displayId)
            binder.transact(SilkPrivilegedHelperMain.TX_GET_DISPLAY_BRIGHTNESS, data, reply, 0)
            reply.readException()
            reply.readFloat()
        } catch (t: Throwable) {
            Log.d(TAG, "TX_GET_DISPLAY_BRIGHTNESS($displayId) failed", t)
            -1f
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun putSystemSetting(
        context: Context,
        key: String,
        value: String,
        namespace: String = "system"
    ): Boolean {
        val binder = awaitBinder(context, timeoutMs = 300L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeString(namespace)
            data.writeString(key)
            data.writeString(value)
            binder.transact(SilkPrivilegedHelperMain.TX_PUT_SYSTEM_SETTING, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (t: Throwable) {
            Log.w(TAG, "TX_PUT_SYSTEM_SETTING($namespace/$key=$value) failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun goHomeOnDisplay(
        context: Context,
        displayId: Int,
        launcherPkg: String,
        protectDisplay0: Boolean = true
    ): Boolean {
        val binder = awaitBinder(context, timeoutMs = 450L) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeInt(displayId)
            data.writeString(launcherPkg)
            data.writeInt(if (protectDisplay0) 1 else 0)
            binder.transact(SilkPrivilegedHelperMain.TX_GO_HOME_ON_DISPLAY, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } catch (t: Throwable) {
            Log.w(TAG, "TX_GO_HOME_ON_DISPLAY($displayId, $launcherPkg) failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun toggleDisplayFocus(context: Context, topDisplayId: Int, bottomDisplayId: Int): Int {
        val binder = awaitBinder(context, timeoutMs = 450L) ?: return -1
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SilkPrivilegedHelperMain.DESCRIPTOR)
            data.writeInt(topDisplayId)
            data.writeInt(bottomDisplayId)
            binder.transact(SilkPrivilegedHelperMain.TX_TOGGLE_DISPLAY_FOCUS, data, reply, 0)
            reply.readException()
            reply.readInt()
        } catch (t: Throwable) {
            Log.w(TAG, "TX_TOGGLE_DISPLAY_FOCUS($topDisplayId <-> $bottomDisplayId) failed", t)
            -1
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
