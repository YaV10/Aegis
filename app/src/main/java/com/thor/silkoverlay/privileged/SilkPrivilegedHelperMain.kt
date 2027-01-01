package com.thor.silkoverlay.privileged

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.AttributionSource
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import com.thor.silkoverlay.cocoon.CocoonShortcutParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.lang.reflect.Method
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Privileged helper executed via `app_process` under PServerBinder (UID 0).
 *
 * Uses direct Android Binder interfaces (IActivityTaskManager, IActivityManager, shortcut service)
 * instead of spawning `am`/`dumpsys` shell subprocesses, avoiding Android 13 SELinux fifo_file
 * denials when terminating games or inspecting active tasks.
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object SilkPrivilegedHelperMain {
    private const val TAG = "SilkPrivHelper"
    const val DESCRIPTOR = "com.thor.silkoverlay.privileged.ISilkHelper"
    private val d0GuardGeneration = AtomicLong(0L)

    const val TX_PING = IBinder.FIRST_CALL_TRANSACTION
    const val TX_REGISTER_CLIENT = IBinder.FIRST_CALL_TRANSACTION + 1
    const val TX_CLOSE_PACKAGE = IBinder.FIRST_CALL_TRANSACTION + 2
    const val TX_INSPECT_PACKAGE = IBinder.FIRST_CALL_TRANSACTION + 3
    const val TX_DUMP_SHORTCUTS = IBinder.FIRST_CALL_TRANSACTION + 4
    const val TX_LIST_TASKS = IBinder.FIRST_CALL_TRANSACTION + 5
    const val TX_MOVE_TASK_TO_DISPLAY = IBinder.FIRST_CALL_TRANSACTION + 6
    const val TX_SWAP_DISPLAYS = IBinder.FIRST_CALL_TRANSACTION + 7
    const val TX_FOCUS_TASK = IBinder.FIRST_CALL_TRANSACTION + 8
    const val TX_CLOSE_SINGLE_TASK = IBinder.FIRST_CALL_TRANSACTION + 9
    const val TX_LAUNCH_SHORTCUT = IBinder.FIRST_CALL_TRANSACTION + 10
    const val TX_START_INTENT = IBinder.FIRST_CALL_TRANSACTION + 11
    const val TX_OPEN_RECENTS = IBinder.FIRST_CALL_TRANSACTION + 12
    const val TX_SET_DISPLAY_BRIGHTNESS = IBinder.FIRST_CALL_TRANSACTION + 13
    const val TX_GET_DISPLAY_BRIGHTNESS = IBinder.FIRST_CALL_TRANSACTION + 14
    const val TX_PUT_SYSTEM_SETTING = IBinder.FIRST_CALL_TRANSACTION + 15
    const val TX_GO_HOME_ON_DISPLAY = IBinder.FIRST_CALL_TRANSACTION + 16
    const val TX_TOGGLE_DISPLAY_FOCUS = IBinder.FIRST_CALL_TRANSACTION + 17

    private val NON_USER_TASK_PACKAGES = setOf(
        "android",
        "com.aegis.overlay",
        "com.thor.silkoverlay",
        "com.android.systemui",
        "com.android.launcher3",
        "com.odin.dualscreen.assistant",
        "com.retroidpocket.dualscreen.assistant",
        "com.stormpanda.betterdualscreenassistant",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller"
    )

    private const val MAX_SHORTCUTS_DUMP_CHARS = 400_000
    private const val MAX_FD_CLUES = 120
    private const val MAX_PARCEL_STRINGS = 160

    private val IGNORED_FD_PREFIXES = listOf(
        "/dev/",
        "/proc/",
        "/sys/",
        "/system/",
        "/system_ext/",
        "/apex/",
        "/vendor/",
        "/product/",
        "/odm/",
        "/data/app/",
        "/data/dalvik-cache/",
        "/data/resource-cache/",
        "/memfd:",
        "socket:",
        "anon_inode:",
        "pipe:"
    )

    private val IGNORED_FD_SUFFIXES = listOf(
        ".so", ".apk", ".dex", ".vdex", ".odex", ".oat", ".art", ".jar",
        ".ttf", ".otf", ".ttc", ".db", ".db-wal", ".db-shm", ".db-journal",
        ".lock", ".lck", ".tmp"
    )

    @Volatile
    private var clientToken: IBinder? = null

    @JvmStatic
    fun main(args: Array<String>) {
        exemptHiddenApis()

        // One-shot CLI fallback: `--close <packageName>`
        if (args.size >= 2 && args[0] == "--close") {
            val ok = closePackageInternal(args[1])
            Log.i(TAG, "CLI --close ${args[1]} -> $ok")
            return
        }

        // One-shot CLI test hook: `--toggle-focus <topId> <bottomId>`
        if (args.size >= 3 && args[0] == "--toggle-focus") {
            val topId = args[1].toIntOrNull() ?: 0
            val bottomId = args[2].toIntOrNull() ?: 4
            val res = toggleDisplayFocusInternal(topId, bottomId)
            Log.i(TAG, "CLI --toggle-focus $topId $bottomId -> $res")
            return
        }

        if (Looper.myLooper() == null) {
            Looper.prepareMainLooper()
        }

        val helperBinder = HelperBinder()
        val registered = registerWithHostApp(helperBinder)
        if (!registered) {
            Log.w(TAG, "Failed to register helper binder with ${SilkBinderProvider.AUTHORITY}; exiting")
            return
        }

        Log.i(TAG, "SilkPrivilegedHelperMain running (uid=${Process.myUid()}, pid=${Process.myPid()})")
        Looper.loop()
    }

    private fun exemptHiddenApis() {
        try {
            val vmRuntimeClass = Class.forName("dalvik.system.VMRuntime")
            val runtime = vmRuntimeClass.getDeclaredMethod("getRuntime").invoke(null)
            vmRuntimeClass
                .getDeclaredMethod("setHiddenApiExemptions", Array<String>::class.java)
                .invoke(runtime, arrayOf("L"))
        } catch (t: Throwable) {
            Log.w(TAG, "setHiddenApiExemptions failed", t)
        }
    }

    private fun getActivityManager(): Any? {
        return try {
            Class.forName("android.app.ActivityManager")
                .getMethod("getService")
                .invoke(null)
        } catch (t: Throwable) {
            Log.w(TAG, "IActivityManager unavailable", t)
            null
        }
    }

    private fun getActivityTaskManager(): Any? {
        return try {
            Class.forName("android.app.ActivityTaskManager")
                .getMethod("getService")
                .invoke(null)
        } catch (t: Throwable) {
            Log.w(TAG, "IActivityTaskManager unavailable", t)
            null
        }
    }

    private fun getServiceBinder(name: String): IBinder? {
        return try {
            Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, name) as? IBinder
        } catch (t: Throwable) {
            Log.w(TAG, "ServiceManager.getService($name) failed", t)
            null
        }
    }

    private fun registerWithHostApp(helperBinder: IBinder): Boolean {
        val iam = getActivityManager() ?: return false
        val token = Binder()
        var holder: Any? = null
        return try {
            val getProviderMethod = iam.javaClass.methods.firstOrNull {
                it.name == "getContentProviderExternal" && it.parameterTypes.size == 4
            } ?: run {
                Log.w(TAG, "getContentProviderExternal not found")
                return false
            }

            holder = getProviderMethod.invoke(
                iam,
                SilkBinderProvider.AUTHORITY,
                0,
                token,
                "*silk*"
            )
            if (holder == null) {
                Log.w(TAG, "getContentProviderExternal returned null holder")
                return false
            }

            val providerField = holder.javaClass.getField("provider")
            val iContentProvider = providerField.get(holder) ?: run {
                Log.w(TAG, "ContentProviderHolder.provider is null")
                return false
            }

            val extras = Bundle().apply {
                putBinder(SilkBinderProvider.EXTRA_BINDER, helperBinder)
            }

            val callMethod = iContentProvider.javaClass.methods.firstOrNull {
                it.name == "call" &&
                    it.parameterTypes.size == 5 &&
                    it.parameterTypes[0].name == "android.content.AttributionSource"
            }
            val result: Bundle? = if (callMethod != null) {
                val attributionSource = AttributionSource.Builder(Process.myUid())
                    .setPackageName("com.android.shell")
                    .build()
                callMethod.invoke(
                    iContentProvider,
                    attributionSource,
                    SilkBinderProvider.AUTHORITY,
                    SilkBinderProvider.METHOD_REGISTER_BINDER,
                    null,
                    extras
                ) as? Bundle
            } else {
                val legacyCall = iContentProvider.javaClass.methods.firstOrNull {
                    it.name == "call" && it.parameterTypes.size == 4
                }
                legacyCall?.invoke(
                    iContentProvider,
                    "com.android.shell",
                    SilkBinderProvider.METHOD_REGISTER_BINDER,
                    null,
                    extras
                ) as? Bundle
            }

            result?.getBoolean(SilkBinderProvider.EXTRA_OK, false) == true
        } catch (t: Throwable) {
            Log.w(TAG, "registerWithHostApp failed", t)
            false
        } finally {
            if (holder != null) {
                try {
                    val removeAsUser = iam.javaClass.methods.firstOrNull {
                        it.name == "removeContentProviderExternalAsUser" && it.parameterTypes.size == 3
                    }
                    if (removeAsUser != null) {
                        removeAsUser.invoke(iam, SilkBinderProvider.AUTHORITY, token, 0)
                    } else {
                        val remove = iam.javaClass.methods.firstOrNull {
                            it.name == "removeContentProviderExternal" && it.parameterTypes.size == 2
                        }
                        remove?.invoke(iam, SilkBinderProvider.AUTHORITY, token)
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    private class HelperBinder : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            return when (code) {
                TX_PING -> {
                    data.enforceInterface(DESCRIPTOR)
                    reply?.writeNoException()
                    reply?.writeInt(1)
                    true
                }
                TX_REGISTER_CLIENT -> {
                    data.enforceInterface(DESCRIPTOR)
                    val token = data.readStrongBinder()
                    if (token != null) {
                        clientToken = token
                        try {
                            token.linkToDeath({
                                Log.i(TAG, "Client process died; exiting privileged helper")
                                Process.killProcess(Process.myPid())
                            }, 0)
                        } catch (_: Throwable) {
                            Process.killProcess(Process.myPid())
                        }
                    }
                    reply?.writeNoException()
                    true
                }
                TX_CLOSE_PACKAGE -> {
                    data.enforceInterface(DESCRIPTOR)
                    val pkg = data.readString().orEmpty()
                    val ok = if (pkg.isNotBlank()) closePackageInternal(pkg) else false
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_INSPECT_PACKAGE -> {
                    data.enforceInterface(DESCRIPTOR)
                    val pkg = data.readString().orEmpty()
                    val clues = if (pkg.isNotBlank()) inspectPackageInternal(pkg) else emptyList()
                    reply?.writeNoException()
                    reply?.writeStringList(clues)
                    true
                }
                TX_DUMP_SHORTCUTS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val dump = dumpShortcutsInternal()
                    reply?.writeNoException()
                    reply?.writeString(dump)
                    true
                }
                TX_LIST_TASKS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val launcherPkg = data.readString().orEmpty()
                    val tasks = listUserTasksInternal(launcherPkg)
                    reply?.writeNoException()
                    reply?.writeStringList(tasks)
                    true
                }
                TX_MOVE_TASK_TO_DISPLAY -> {
                    data.enforceInterface(DESCRIPTOR)
                    val taskId = data.readInt()
                    val targetDisplayId = data.readInt()
                    val ok = moveTaskToDisplayInternal(taskId, targetDisplayId)
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_SWAP_DISPLAYS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val topDisplayId = data.readInt()
                    val bottomDisplayId = data.readInt()
                    val launcherPkg = data.readString().orEmpty()
                    val ok = swapDisplaysInternal(topDisplayId, bottomDisplayId, launcherPkg)
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_FOCUS_TASK -> {
                    data.enforceInterface(DESCRIPTOR)
                    val taskId = data.readInt()
                    val displayId = data.readInt()
                    val ok = focusTaskInternal(taskId, displayId)
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_CLOSE_SINGLE_TASK -> {
                    data.enforceInterface(DESCRIPTOR)
                    val taskId = data.readInt()
                    val pkg = data.readString().orEmpty()
                    val protectDisplay0 = if (data.dataAvail() > 0) data.readInt() != 0 else true
                    val ok = closeSingleTaskInternal(taskId, pkg, protectDisplay0)
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_LAUNCH_SHORTCUT -> {
                    data.enforceInterface(DESCRIPTOR)
                    val pkg = data.readString().orEmpty()
                    val shortcutId = data.readString().orEmpty()
                    val displayId = data.readInt()
                    val ok = launchShortcutInternal(pkg, shortcutId, displayId)
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_START_INTENT -> {
                    data.enforceInterface(DESCRIPTOR)
                    val hasIntent = data.readInt() != 0
                    val intent = if (hasIntent) Intent.CREATOR.createFromParcel(data) else null
                    val displayId = data.readInt()
                    val ok = if (intent != null) startIntentInternal(intent, displayId) else false
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_OPEN_RECENTS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val ok = openRecentsInternal()
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_SET_DISPLAY_BRIGHTNESS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val displayId = data.readInt()
                    val brightness01 = data.readFloat()
                    val settingPercent = data.readInt()
                    val ok = setDisplayBrightnessInternal(displayId, brightness01, settingPercent)
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_GET_DISPLAY_BRIGHTNESS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val displayId = data.readInt()
                    val brightness01 = getDisplayBrightnessInternal(displayId)
                    reply?.writeNoException()
                    reply?.writeFloat(brightness01)
                    true
                }
                TX_PUT_SYSTEM_SETTING -> {
                    data.enforceInterface(DESCRIPTOR)
                    val namespace = data.readString().orEmpty().ifBlank { "system" }
                    val key = data.readString().orEmpty()
                    val value = data.readString().orEmpty()
                    val ok = if (key.isNotBlank()) putSettingInternal(namespace, key, value) else false
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_GO_HOME_ON_DISPLAY -> {
                    data.enforceInterface(DESCRIPTOR)
                    val displayId = data.readInt()
                    val launcherPkg = data.readString().orEmpty()
                    val protectDisplay0 = if (data.dataAvail() > 0) data.readInt() != 0 else true
                    val ok = goHomeOnDisplayInternal(displayId, launcherPkg, protectDisplay0)
                    reply?.writeNoException()
                    reply?.writeInt(if (ok) 1 else 0)
                    true
                }
                TX_TOGGLE_DISPLAY_FOCUS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val topDisplayId = data.readInt()
                    val bottomDisplayId = data.readInt()
                    val focusedDisplayId = toggleDisplayFocusInternal(topDisplayId, bottomDisplayId)
                    reply?.writeNoException()
                    reply?.writeInt(focusedDisplayId)
                    true
                }
                else -> super.onTransact(code, data, reply, flags)
            }
        }
    }

    private fun closePackageInternal(packageName: String): Boolean {
        d0GuardGeneration.incrementAndGet()
        var didSomething = false
        val iatm = getActivityTaskManager()
        val iam = getActivityManager()

        // 1. Remove matching tasks across all displays (0, 4, etc.) and Recents
        if (iatm != null) {
            val taskIds = LinkedHashSet<Int>()
            collectMatchingTaskIds(iatm, packageName, taskIds)
            val removeTaskMethod = iatm.javaClass.methods.firstOrNull {
                it.name == "removeTask" && it.parameterTypes.size == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            if (removeTaskMethod != null) {
                for (taskId in taskIds) {
                    try {
                        val removed = removeTaskMethod.invoke(iatm, taskId) as? Boolean ?: false
                        Log.i(TAG, "removeTask($taskId) for $packageName -> $removed")
                        if (removed) didSomething = true
                    } catch (t: Throwable) {
                        Log.w(TAG, "removeTask($taskId) failed", t)
                    }
                }
            }
        }

        // 2. Force-stop package via IActivityManager
        if (iam != null) {
            try {
                val forceStopMethod = iam.javaClass.methods.firstOrNull {
                    it.name == "forceStopPackage" &&
                        it.parameterTypes.size == 2 &&
                        it.parameterTypes[0] == String::class.java &&
                        it.parameterTypes[1] == Int::class.javaPrimitiveType
                }
                if (forceStopMethod != null) {
                    forceStopMethod.invoke(iam, packageName, 0)
                    didSomething = true
                    Log.i(TAG, "forceStopPackage($packageName, 0) done")
                }
            } catch (t: Throwable) {
                Log.w(TAG, "forceStopPackage($packageName) failed", t)
            }
        }

        // 3. Kill any surviving main or child processes (e.g. :game, :galaxy_game, secondary screen)
        val killedPids = killMatchingProcesses(packageName)
        if (killedPids > 0) {
            didSomething = true
            Log.i(TAG, "Killed $killedPids stray process(es) for $packageName")
        }

        return didSomething
    }

    private fun collectMatchingTaskIds(iatm: Any, packageName: String, outIds: MutableSet<Int>) {
        // Running tasks (captures both display 0 and display 4)
        for (task in queryRunningTasks(iatm)) {
            if (taskMatchesPackage(task, packageName)) {
                readTaskId(task)?.let { outIds.add(it) }
            }
        }
        // Recent tasks (removes cards from Recents switcher)
        for (task in queryRecentTasks(iatm)) {
            if (taskMatchesPackage(task, packageName)) {
                readTaskId(task)?.let { outIds.add(it) }
            }
        }
    }

    private fun queryRunningTasks(iatm: Any): List<Any> {
        return try {
            val methods = iatm.javaClass.methods.filter { it.name == "getTasks" }
            val result = methods.firstOrNull { it.parameterTypes.size == 1 }?.invoke(iatm, 60)
                ?: methods.firstOrNull { it.parameterTypes.size == 3 }?.invoke(iatm, 60, false, false)
                ?: methods.firstOrNull { it.parameterTypes.size == 4 }?.invoke(iatm, 60, false, false, -1)
            if (result == null) return emptyList()
            unwrapTaskList(result)
        } catch (t: Throwable) {
            Log.w(TAG, "getTasks failed", t)
            emptyList()
        }
    }

    private fun queryRecentTasks(iatm: Any): List<Any> {
        return try {
            val method = iatm.javaClass.methods.firstOrNull {
                it.name == "getRecentTasks" && it.parameterTypes.size == 3
            } ?: return emptyList()
            val result = method.invoke(iatm, 60, 0, 0) ?: return emptyList()
            unwrapTaskList(result)
        } catch (t: Throwable) {
            Log.w(TAG, "getRecentTasks failed", t)
            emptyList()
        }
    }

    private fun unwrapTaskList(obj: Any): List<Any> {
        if (obj is List<*>) return obj.filterNotNull()
        return try {
            val getList = obj.javaClass.getMethod("getList")
            (getList.invoke(obj) as? List<*>)?.filterNotNull() ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun readTaskId(taskInfo: Any): Int? {
        return try {
            val f = taskInfo.javaClass.getField("taskId")
            f.getInt(taskInfo).takeIf { it >= 0 }
        } catch (_: Throwable) {
            try {
                val f = taskInfo.javaClass.getField("id")
                f.getInt(taskInfo).takeIf { it >= 0 }
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun readField(obj: Any, name: String): Any? {
        return try {
            obj.javaClass.getField(name).get(obj)
        } catch (_: Throwable) {
            null
        }
    }

    private fun readComponentPkg(component: Any?): String? {
        if (component == null) return null
        return try {
            component.javaClass.getMethod("getPackageName").invoke(component) as? String
        } catch (_: Throwable) {
            null
        }
    }

    private fun readComponentClass(component: Any?): String? {
        if (component == null) return null
        return try {
            component.javaClass.getMethod("getClassName").invoke(component) as? String
        } catch (_: Throwable) {
            null
        }
    }

    private fun taskMatchesPackage(taskInfo: Any, packageName: String): Boolean {
        val baseIntent = readField(taskInfo, "baseIntent") as? Intent
        val baseIntentPkg = baseIntent?.component?.packageName ?: baseIntent?.`package`
        if (baseIntentPkg == packageName) return true
        for (fieldName in listOf("topActivity", "baseActivity", "origActivity", "realActivity")) {
            if (readComponentPkg(readField(taskInfo, fieldName)) == packageName) return true
        }
        return false
    }

    private fun isTaskAlive(taskInfo: Any): Boolean {
        val isRunning = try {
            val field = taskInfo.javaClass.getField("isRunning")
            field.getBoolean(taskInfo)
        } catch (_: Throwable) {
            true
        }
        val numActivities = readTaskInt(taskInfo, "numActivities", 1)
        return isRunning && numActivities > 0
    }

    private fun extractTaskClues(task: Any, prefix: String, out: MutableSet<String>) {
        for (fieldName in listOf("topActivity", "origActivity", "realActivity", "baseActivity")) {
            val cls = readComponentClass(readField(task, fieldName))
            if (!cls.isNullOrBlank()) out.add("$prefix$cls")
        }

        val taskDesc = readField(task, "taskDescription")
        if (taskDesc != null) {
            val label = try {
                taskDesc.javaClass.getMethod("getLabel").invoke(taskDesc) as? String
            } catch (_: Throwable) {
                null
            }
            if (!label.isNullOrBlank()) out.add("$prefix$label")
        }

        val baseIntent = readField(task, "baseIntent") as? Intent
        if (baseIntent != null) {
            baseIntent.action?.takeIf { it.isNotBlank() }?.let { out.add("$prefix$it") }
            baseIntent.dataString?.takeIf { it.isNotBlank() }?.let { out.add("$prefix$it") }
            baseIntent.component?.className?.takeIf { it.isNotBlank() }?.let { out.add("$prefix$it") }

            // Extract raw UTF-16LE + ASCII strings directly from marshalled Intent Parcel
            // without invoking Bundle.unparcel() (safe against custom Parcelables).
            val parcel = Parcel.obtain()
            try {
                baseIntent.writeToParcel(parcel, 0)
                val bytes = parcel.marshall()
                val extracted = extractStringsFromParcelBytes(bytes)
                for (s in extracted) {
                    if (out.size >= MAX_PARCEL_STRINGS + 60) break
                    out.add("$prefix$s")
                }
            } catch (t: Throwable) {
                Log.d(TAG, "baseIntent parcel scan failed", t)
            } finally {
                parcel.recycle()
            }
        }
    }

    private fun inspectPackageInternal(packageName: String): List<String> {
        val clues = LinkedHashSet<String>()
        val iatm = getActivityTaskManager()

        if (iatm != null) {
            // 1. Live root/running tasks first, deduplicated by taskId
            val liveSeen = LinkedHashSet<Int>()
            val liveTasks = mutableListOf<Any>()
            for (task in queryAllRootOrRunningTasks(iatm) + queryRunningTasks(iatm)) {
                val tid = readTaskId(task)
                if (tid != null) {
                    if (liveSeen.add(tid)) liveTasks.add(task)
                } else {
                    liveTasks.add(task)
                }
            }

            for (task in liveTasks) {
                if (!taskMatchesPackage(task, packageName)) continue
                if (!isTaskAlive(task)) continue
                val displayId = readTaskInt(task, "displayId", 0).coerceAtLeast(0)
                val isVisible = readTaskBoolean(task, "isVisible", "visible")
                val prefix = when {
                    displayId == 0 && isVisible -> "LIVE_D0:"
                    isVisible -> "LIVE_VIS:"
                    else -> "LIVE_TASK:"
                }
                extractTaskClues(task, prefix, clues)
            }
        }

        // 2. Scan matching processes for subprocess names and open game files/directories
        val procDir = File("/proc")
        val pidDirs = procDir.listFiles { f -> f.isDirectory && f.name.all { it.isDigit() } } ?: emptyArray()
        var fdCount = 0
        for (pidDir in pidDirs) {
            val cmdline = readProcCmdline(pidDir) ?: continue
            if (cmdline != packageName && !cmdline.startsWith("$packageName:")) continue
            clues.add("PROC_FD:$cmdline")

            if (fdCount >= MAX_FD_CLUES) continue
            val fdDir = File(pidDir, "fd")
            val fds = fdDir.listFiles() ?: continue
            for (fd in fds) {
                if (fdCount >= MAX_FD_CLUES) break
                val target = try {
                    Os.readlink(fd.absolutePath)
                } catch (_: Throwable) {
                    continue
                }
                if (isInterestingFdTarget(target)) {
                    if (clues.add("PROC_FD:$target")) fdCount++
                }
            }
        }

        // 3. Historical RecentTasks strictly as last-resort SINGLE most-recent task
        if (iatm != null) {
            val latestRecentTask = queryRecentTasks(iatm).firstOrNull { taskMatchesPackage(it, packageName) }
            if (latestRecentTask != null) {
                extractTaskClues(latestRecentTask, "RECENT_TASK:", clues)
            }
        }

        return clues.toList()
    }

    private fun isInterestingFdTarget(raw: String?): Boolean {
        if (raw.isNullOrBlank() || raw.length < 4) return false
        val lower = raw.lowercase()
        if (IGNORED_FD_PREFIXES.any { lower.startsWith(it) }) return false
        if (IGNORED_FD_SUFFIXES.any { lower.endsWith(it) }) return false
        return true
    }

    private fun killMatchingProcesses(packageName: String): Int {
        var killed = 0
        val procDir = File("/proc")
        val pidDirs = procDir.listFiles { f -> f.isDirectory && f.name.all { it.isDigit() } } ?: return 0
        val myPid = Process.myPid()
        for (pidDir in pidDirs) {
            val pid = pidDir.name.toIntOrNull() ?: continue
            if (pid == myPid) continue
            val cmdline = readProcCmdline(pidDir) ?: continue
            if (cmdline == packageName || cmdline.startsWith("$packageName:")) {
                try {
                    Process.killProcess(pid)
                    killed++
                } catch (t: Throwable) {
                    Log.w(TAG, "killProcess($pid, $cmdline) failed", t)
                }
            }
        }
        return killed
    }

    private fun readProcCmdline(pidDir: File): String? {
        return try {
            val bytes = File(pidDir, "cmdline").readBytes()
            if (bytes.isEmpty()) return null
            val end = bytes.indexOf(0.toByte()).let { if (it < 0) bytes.size else it }
            String(bytes, 0, end, StandardCharsets.UTF_8).trim().takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun dumpShortcutsInternal(): String {
        val scBinder = getServiceBinder("shortcut") ?: return ""
        var pipe: Array<ParcelFileDescriptor>? = null
        return try {
            pipe = ParcelFileDescriptor.createPipe()
            val readFd = pipe[0]
            val writeFd = pipe[1]
            val out = ByteArrayOutputStream()

            val reader = Thread({
                try {
                    FileInputStream(readFd.fileDescriptor).use { input ->
                        val buf = ByteArray(8192)
                        while (out.size() < MAX_SHORTCUTS_DUMP_CHARS) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            val toWrite = minOf(n, MAX_SHORTCUTS_DUMP_CHARS - out.size())
                            out.write(buf, 0, toWrite)
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    try {
                        readFd.close()
                    } catch (_: Throwable) {
                    }
                }
            }, "SilkShortcutDumpReader").apply { isDaemon = true }
            reader.start()

            try {
                scBinder.dump(writeFd.fileDescriptor, emptyArray())
            } finally {
                try {
                    writeFd.close()
                } catch (_: Throwable) {
                }
            }

            reader.join(3_000L)
            String(out.toByteArray(), StandardCharsets.UTF_8)
        } catch (t: Throwable) {
            Log.w(TAG, "dumpShortcutsInternal failed", t)
            ""
        } finally {
            pipe?.forEach {
                try {
                    it.close()
                } catch (_: Throwable) {
                }
            }
        }
    }

    /**
     * Pure Kotlin scanner that extracts printable UTF-16LE (Android Parcel strings) and ASCII
     * sequences from raw marshalled Parcel bytes without triggering Bundle.unparcel().
     */
    fun extractStringsFromParcelBytes(bytes: ByteArray, minLength: Int = 4): List<String> {
        val results = LinkedHashSet<String>()
        if (bytes.isEmpty()) return emptyList()

        // Pass 1: UTF-16LE printable sequences (even and odd byte alignments)
        for (offset in 0..1) {
            val sb = StringBuilder()
            var i = offset
            while (i + 1 < bytes.size) {
                val lo = bytes[i].toInt() and 0xFF
                val hi = bytes[i + 1].toInt() and 0xFF
                val ch = (hi shl 8) or lo
                if (ch in 0x20..0x7E) {
                    sb.append(ch.toChar())
                } else {
                    if (sb.length >= minLength) {
                        val candidate = sb.toString().trim()
                        if (candidate.length >= minLength) results.add(candidate)
                    }
                    sb.setLength(0)
                }
                i += 2
            }
            if (sb.length >= minLength) {
                val candidate = sb.toString().trim()
                if (candidate.length >= minLength) results.add(candidate)
            }
        }

        // Pass 2: ASCII printable runs
        val ascii = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 0x20..0x7E) {
                ascii.append(c.toChar())
            } else {
                if (ascii.length >= minLength) {
                    val candidate = ascii.toString().trim()
                    if (candidate.length >= minLength) results.add(candidate)
                }
                ascii.setLength(0)
            }
        }
        if (ascii.length >= minLength) {
            val candidate = ascii.toString().trim()
            if (candidate.length >= minLength) results.add(candidate)
        }

        return results.toList().take(MAX_PARCEL_STRINGS)
    }

    private data class HelperTaskRecord(
        val taskId: Int,
        val displayId: Int,
        val isVisible: Boolean,
        val lastActiveTime: Long,
        val packageName: String,
        val topActivityClass: String?
    )

    private fun queryAllRootOrRunningTasks(iatm: Any): List<Any> {
        try {
            val allRootMethod = iatm.javaClass.methods.firstOrNull {
                it.name == "getAllRootTaskInfos" && it.parameterTypes.isEmpty()
            }
            val rootRes = allRootMethod?.invoke(iatm)
            if (rootRes != null) {
                val list = unwrapTaskList(rootRes)
                if (list.isNotEmpty()) return list
            }
        } catch (t: Throwable) {
            Log.w(TAG, "getAllRootTaskInfos failed; falling back to getTasks", t)
        }
        return queryRunningTasks(iatm)
    }

    private fun readActivityType(taskInfo: Any): Int {
        return try {
            val cfg = readField(taskInfo, "configuration") ?: return 0
            val winCfg = readField(cfg, "windowConfiguration") ?: return 0
            (winCfg.javaClass.getMethod("getActivityType").invoke(winCfg) as? Int) ?: 0
        } catch (_: Throwable) {
            0
        }
    }

    private fun readTaskBoolean(taskInfo: Any, vararg names: String): Boolean {
        for (name in names) {
            try {
                val field = taskInfo.javaClass.getField(name)
                return field.getBoolean(taskInfo)
            } catch (_: Throwable) {
            }
            try {
                val method = taskInfo.javaClass.getMethod(name)
                return (method.invoke(taskInfo) as? Boolean) == true
            } catch (_: Throwable) {
            }
        }
        return false
    }

    private fun readTaskLong(taskInfo: Any, name: String): Long {
        return try {
            taskInfo.javaClass.getField(name).getLong(taskInfo)
        } catch (_: Throwable) {
            0L
        }
    }

    private fun readTaskInt(taskInfo: Any, name: String, default: Int = 0): Int {
        return try {
            taskInfo.javaClass.getField(name).getInt(taskInfo)
        } catch (_: Throwable) {
            default
        }
    }

    private fun parseUserTaskRecord(taskInfo: Any, launcherPkg: String): HelperTaskRecord? {
        val taskId = readTaskId(taskInfo) ?: return null
        val activityType = readActivityType(taskInfo)
        // Skip HOME (2), RECENTS (3), ASSISTANT (4), DREAM (5)
        if (activityType in 2..5) return null

        val topCmp = readField(taskInfo, "topActivity")
        val baseCmp = readField(taskInfo, "baseActivity")
        val origCmp = readField(taskInfo, "origActivity")
        val realCmp = readField(taskInfo, "realActivity")
        val childIds = readField(taskInfo, "childTaskIds") as? IntArray

        // Skip empty organizer containers (e.g., Task #2 type=undefined with no activity)
        if (topCmp == null && baseCmp == null && (childIds == null || childIds.isEmpty())) {
            return null
        }

        val baseIntent = readField(taskInfo, "baseIntent") as? Intent
        val pkg = readComponentPkg(topCmp)
            ?: readComponentPkg(baseCmp)
            ?: readComponentPkg(origCmp)
            ?: readComponentPkg(realCmp)
            ?: baseIntent?.component?.packageName
            ?: baseIntent?.`package`
            ?: return null

        if (pkg in NON_USER_TASK_PACKAGES) return null
        if (launcherPkg.isNotBlank() && pkg == launcherPkg) return null

        val topClass = readComponentClass(topCmp)
            ?: readComponentClass(baseCmp)
            ?: baseIntent?.component?.className
        val displayId = readTaskInt(taskInfo, "displayId", 0).coerceAtLeast(0)
        val visible = readTaskBoolean(taskInfo, "isVisible", "visible")
        val lastActiveTime = readTaskLong(taskInfo, "lastActiveTime")

        return HelperTaskRecord(
            taskId = taskId,
            displayId = displayId,
            isVisible = visible,
            lastActiveTime = lastActiveTime,
            packageName = pkg,
            topActivityClass = topClass
        )
    }

    private fun collectUserTasks(launcherPkg: String): List<HelperTaskRecord> {
        val iatm = getActivityTaskManager() ?: return emptyList()
        val seen = LinkedHashSet<Int>()
        val result = mutableListOf<HelperTaskRecord>()
        for (raw in queryAllRootOrRunningTasks(iatm)) {
            val rec = parseUserTaskRecord(raw, launcherPkg) ?: continue
            if (seen.add(rec.taskId)) {
                result.add(rec)
            }
        }
        return result
    }

    private fun listUserTasksInternal(launcherPkg: String): List<String> {
        return collectUserTasks(launcherPkg).map { r ->
            val safeCls = r.topActivityClass.orEmpty().replace('\t', ' ').replace('\n', ' ')
            "${r.taskId}\t${r.displayId}\t${if (r.isVisible) 1 else 0}\t${r.lastActiveTime}\t${r.packageName}\t$safeCls"
        }
    }

    private fun invokeMoveRootTask(iatm: Any, taskId: Int, targetDisplayId: Int): Boolean {
        return try {
            val moveMethod = iatm.javaClass.methods.firstOrNull {
                it.name == "moveRootTaskToDisplay" &&
                    it.parameterTypes.size == 2 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType
            } ?: return false
            moveMethod.invoke(iatm, taskId, targetDisplayId)
            Log.i(TAG, "moveRootTaskToDisplay($taskId -> display $targetDisplayId) done")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "moveRootTaskToDisplay($taskId -> $targetDisplayId) failed", t)
            false
        }
    }

    private fun invokeSetFocusedRootTask(iatm: Any, taskId: Int) {
        try {
            val method = iatm.javaClass.methods.firstOrNull {
                it.name == "setFocusedRootTask" &&
                    it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            method?.invoke(iatm, taskId)
        } catch (t: Throwable) {
            Log.d(TAG, "setFocusedRootTask($taskId) failed", t)
        }
    }

    private fun invokeStartActivityFromRecents(iatm: Any, taskId: Int, displayId: Int): Boolean {
        return try {
            val opts = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
            val method = iatm.javaClass.methods.firstOrNull {
                it.name == "startActivityFromRecents" &&
                    it.parameterTypes.size == 2 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            } ?: return false
            val res = method.invoke(iatm, taskId, opts) as? Int ?: 0
            Log.i(TAG, "startActivityFromRecents($taskId, display=$displayId) -> $res")
            res >= 0
        } catch (t: Throwable) {
            Log.w(TAG, "startActivityFromRecents($taskId, $displayId) failed", t)
            false
        }
    }

    private fun moveTaskToDisplayInternal(taskId: Int, targetDisplayId: Int): Boolean {
        val iatm = getActivityTaskManager() ?: return false
        var ok = invokeMoveRootTask(iatm, taskId, targetDisplayId)
        if (ok) {
            invokeSetFocusedRootTask(iatm, taskId)
        } else {
            ok = invokeStartActivityFromRecents(iatm, taskId, targetDisplayId)
        }
        return ok
    }

    private fun swapDisplaysInternal(topDisplayId: Int, bottomDisplayId: Int, launcherPkg: String): Boolean {
        val iatm = getActivityTaskManager() ?: return false
        val tasks = collectUserTasks(launcherPkg)
        val topTask = tasks.firstOrNull { it.displayId == topDisplayId && it.isVisible }
            ?: tasks.firstOrNull { it.displayId == topDisplayId }
        val bottomTask = tasks.firstOrNull { it.displayId == bottomDisplayId && it.isVisible }
            ?: tasks.firstOrNull { it.displayId == bottomDisplayId }

        Log.i(
            TAG,
            "swapDisplays($topDisplayId <-> $bottomDisplayId): top=${topTask?.packageName}#${topTask?.taskId}, bottom=${bottomTask?.packageName}#${bottomTask?.taskId}"
        )

        return when {
            topTask != null && bottomTask != null -> {
                val ok1 = invokeMoveRootTask(iatm, topTask.taskId, bottomDisplayId)
                val ok2 = invokeMoveRootTask(iatm, bottomTask.taskId, topDisplayId)
                invokeSetFocusedRootTask(iatm, topTask.taskId)
                invokeSetFocusedRootTask(iatm, bottomTask.taskId)
                ok1 || ok2
            }
            topTask != null -> {
                val ok = invokeMoveRootTask(iatm, topTask.taskId, bottomDisplayId)
                if (ok) invokeSetFocusedRootTask(iatm, topTask.taskId)
                ok
            }
            bottomTask != null -> {
                val ok = invokeMoveRootTask(iatm, bottomTask.taskId, topDisplayId)
                if (ok) invokeSetFocusedRootTask(iatm, bottomTask.taskId)
                ok
            }
            else -> false
        }
    }

    private fun focusTaskInternal(taskId: Int, displayId: Int): Boolean {
        val iatm = getActivityTaskManager() ?: return false
        val ok = invokeStartActivityFromRecents(iatm, taskId, displayId)
        invokeSetFocusedRootTask(iatm, taskId)
        return ok
    }

    private fun toggleDisplayFocusInternal(topDisplayId: Int, bottomDisplayId: Int): Int {
        val iatm = getActivityTaskManager() ?: return -1
        val lockBefore = getSettingInternal("system", "screen_focus_lock")
        val focusChangeBefore = getSettingInternal("system", "focus_change")

        val currentFocusedDisplayId = try {
            val focusedInfo = iatm.javaClass.methods.firstOrNull {
                it.name == "getFocusedRootTaskInfo" && it.parameterTypes.isEmpty()
            }?.invoke(iatm)
            if (focusedInfo != null) {
                readTaskInt(focusedInfo, "displayId", topDisplayId)
            } else {
                topDisplayId
            }
        } catch (t: Throwable) {
            Log.w(TAG, "getFocusedRootTaskInfo failed", t)
            topDisplayId
        }

        val targetDisplayId = when (lockBefore) {
            "1" -> bottomDisplayId
            "2" -> topDisplayId
            else -> if (currentFocusedDisplayId == bottomDisplayId) topDisplayId else bottomDisplayId
        }

        var invoked = false
        var lockAfter = lockBefore
        if (lockBefore == "1" || lockBefore == "2") {
            val newLock = if (targetDisplayId == bottomDisplayId) "2" else "1"
            if (putSettingInternal("system", "screen_focus_lock", newLock)) {
                lockAfter = newLock
                invoked = true
            }
        }

        val allRaw = queryAllRootOrRunningTasks(iatm)
        var bestTaskId: Int? = null
        var bestVisible = false
        var bestActive = Long.MIN_VALUE
        for (raw in allRaw) {
            val topCmp = readField(raw, "topActivity")
            val baseCmp = readField(raw, "baseActivity")
            if (topCmp == null && baseCmp == null) continue
            val dId = readTaskInt(raw, "displayId", 0).coerceAtLeast(0)
            if (dId != targetDisplayId) continue
            val taskId = readTaskId(raw) ?: continue
            val visible = readTaskBoolean(raw, "isVisible", "visible")
            val lastActive = readTaskLong(raw, "lastActiveTime")
            val isBetter = (visible && !bestVisible) || (visible == bestVisible && lastActive > bestActive)
            if (isBetter) {
                bestTaskId = taskId
                bestVisible = visible
                bestActive = lastActive
            }
        }

        if (bestTaskId != null) {
            invokeSetFocusedRootTask(iatm, bestTaskId)
            invoked = true
            try {
                iatm.javaClass.methods.firstOrNull {
                    it.name == "setFocusedTask" &&
                        it.parameterTypes.size == 1 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType
                }?.invoke(iatm, bestTaskId)
                invoked = true
            } catch (t: Throwable) {
                Log.w(TAG, "setFocusedTask($bestTaskId) failed", t)
            }
        }

        try {
            val wmBinder = getServiceBinder("window")
            if (wmBinder != null) {
                val iwm = Class.forName("android.view.IWindowManager\$Stub")
                    .getMethod("asInterface", IBinder::class.java)
                    .invoke(null, wmBinder)
                iwm?.javaClass?.methods?.firstOrNull {
                    it.name == "moveDisplayToTop" &&
                        it.parameterTypes.size == 1 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType
                }?.invoke(iwm, targetDisplayId)
                invoked = true
            }
        } catch (t: Throwable) {
            Log.d(TAG, "IWindowManager.moveDisplayToTop($targetDisplayId) failed", t)
        }

        val touchFocusOk = injectFocusTouchOnDisplay(targetDisplayId)
        if (touchFocusOk) invoked = true

        val focusChangeAfter = getSettingInternal("system", "focus_change")
        Log.i(
            TAG,
            "toggleDisplayFocus($currentFocusedDisplayId -> $targetDisplayId, taskId=$bestTaskId, lock=$lockBefore->$lockAfter, focusChange=$focusChangeBefore->$focusChangeAfter, touchFocus=$touchFocusOk, invoked=$invoked)"
        )
        return if (invoked) targetDisplayId else -1
    }

    private fun injectFocusTouchOnDisplay(displayId: Int): Boolean {
        val inputBinder = getServiceBinder("input") ?: return false
        val iim = try {
            Class.forName("android.hardware.input.IInputManager\$Stub")
                .getMethod("asInterface", IBinder::class.java)
                .invoke(null, inputBinder)
        } catch (t: Throwable) {
            Log.w(TAG, "IInputManager unavailable", t)
            return false
        } ?: return false

        val injectMethod = iim.javaClass.methods.firstOrNull {
            it.name == "injectInputEvent" &&
                it.parameterTypes.size == 2 &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType
        } ?: run {
            Log.w(TAG, "IInputManager.injectInputEvent(InputEvent, int) not found")
            return false
        }

        val setDisplayIdMethod = try {
            MotionEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
        } catch (t: Throwable) {
            Log.w(TAG, "MotionEvent.setDisplayId unavailable", t)
            return false
        }

        val now = SystemClock.uptimeMillis()
        var downEvent: MotionEvent? = null
        var cancelEvent: MotionEvent? = null
        return try {
            downEvent = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 1f, 1f, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            setDisplayIdMethod.invoke(downEvent, displayId)
            val downOk = injectMethod.invoke(iim, downEvent as InputEvent, 2) as? Boolean ?: false

            cancelEvent = MotionEvent.obtain(now, now + 1L, MotionEvent.ACTION_CANCEL, 1f, 1f, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            setDisplayIdMethod.invoke(cancelEvent, displayId)
            val cancelOk = injectMethod.invoke(iim, cancelEvent as InputEvent, 2) as? Boolean ?: false

            Log.i(TAG, "injectFocusTouchOnDisplay($displayId): down=$downOk, cancel=$cancelOk")
            downOk || cancelOk
        } catch (t: Throwable) {
            Log.w(TAG, "injectFocusTouchOnDisplay($displayId) failed", t)
            false
        } finally {
            downEvent?.recycle()
            cancelEvent?.recycle()
        }
    }

    private fun findTopVisibleUserTaskOnDisplay(
        iatm: Any,
        displayId: Int,
        launcherPkg: String,
        excludeTaskId: Int = -1
    ): Int? {
        for (task in queryAllRootOrRunningTasks(iatm)) {
            val taskDisplay = readTaskInt(task, "displayId", 0).coerceAtLeast(0)
            if (taskDisplay != displayId) continue
            val isVisible = readTaskBoolean(task, "isVisible", "visible", "isRunning")
            if (!isVisible) continue
            val taskId = readTaskId(task) ?: continue
            if (taskId == excludeTaskId) continue
            if (readActivityType(task) == 2) continue
            if (launcherPkg.isNotBlank() && taskMatchesPackage(task, launcherPkg)) continue
            if (taskMatchesPackage(task, "com.aegis.overlay")) continue
            return taskId
        }
        return null
    }

    private fun isDisplayTopLauncherOrHome(iatm: Any, displayId: Int, launcherPkg: String): Boolean {
        for (task in queryAllRootOrRunningTasks(iatm)) {
            val taskDisplay = readTaskInt(task, "displayId", 0).coerceAtLeast(0)
            if (taskDisplay != displayId) continue
            val isVisible = readTaskBoolean(task, "isVisible", "visible", "isRunning")
            if (!isVisible) continue
            if (readActivityType(task) == 2) return true
            if (launcherPkg.isNotBlank() && taskMatchesPackage(task, launcherPkg)) return true
            return false
        }
        return false
    }

    private fun readTaskPackage(taskInfo: Any): String? {
        val baseIntent = readField(taskInfo, "baseIntent") as? Intent
        val basePkg = baseIntent?.component?.packageName ?: baseIntent?.`package`
        if (!basePkg.isNullOrBlank()) return basePkg
        val topActivity = readField(taskInfo, "topActivity") as? ComponentName
        if (!topActivity?.packageName.isNullOrBlank()) return topActivity?.packageName
        val baseActivity = readField(taskInfo, "baseActivity") as? ComponentName
        return baseActivity?.packageName?.takeIf { it.isNotBlank() }
    }

    private fun resolveHomePackageFromTasks(iatm: Any): String {
        for (task in queryAllRootOrRunningTasks(iatm)) {
            if (readActivityType(task) == 2) {
                val basePkg = readTaskPackage(task)
                if (!basePkg.isNullOrBlank()) return basePkg
            }
        }
        return "rip.moth.cocoonshell"
    }

    private fun spawnDisplay0RestoreGuard(topTaskId: Int, launcherPkg: String, reason: String) {
        val gen = d0GuardGeneration.incrementAndGet()
        Thread({
            val delays = longArrayOf(90L, 140L, 220L)
            for (delayMs in delays) {
                if (d0GuardGeneration.get() != gen) return@Thread
                try {
                    Thread.sleep(delayMs)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                if (d0GuardGeneration.get() != gen) return@Thread
                val iatm = getActivityTaskManager() ?: return@Thread
                if (isDisplayTopLauncherOrHome(iatm, 0, launcherPkg)) {
                    val stillExists = queryAllRootOrRunningTasks(iatm).any { readTaskId(it) == topTaskId }
                    if (stillExists) {
                        val restored = invokeStartActivityFromRecents(iatm, topTaskId, 0)
                        Log.i(TAG, "Restored Display 0 task #$topTaskId after $reason (ok=$restored, delay=${delayMs}ms)")
                    }
                }
            }
        }, "SilkD0Guard").apply {
            isDaemon = true
            start()
        }
    }

    private fun closeSingleTaskInternal(
        taskId: Int,
        packageName: String,
        protectDisplay0: Boolean = true
    ): Boolean {
        val iatm = getActivityTaskManager()
        val iam = getActivityManager()
        var ok = false
        var protectedTopTaskId: Int? = null
        var guardLauncherPkg = "rip.moth.cocoonshell"

        if (!protectDisplay0) {
            d0GuardGeneration.incrementAndGet()
        }

        if (iatm != null) {
            val targetTask = queryAllRootOrRunningTasks(iatm).firstOrNull { readTaskId(it) == taskId }
            val targetDisplay = targetTask?.let { readTaskInt(it, "displayId", 0).coerceAtLeast(0) } ?: 0
            if (targetDisplay == 0) {
                d0GuardGeneration.incrementAndGet()
            } else if (protectDisplay0) {
                guardLauncherPkg = resolveHomePackageFromTasks(iatm)
                protectedTopTaskId = findTopVisibleUserTaskOnDisplay(
                    iatm = iatm,
                    displayId = 0,
                    launcherPkg = guardLauncherPkg,
                    excludeTaskId = taskId
                )
            }
            try {
                val removeTaskMethod = iatm.javaClass.methods.firstOrNull {
                    it.name == "removeTask" &&
                        it.parameterTypes.size == 1 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType
                }
                val removed = removeTaskMethod?.invoke(iatm, taskId) as? Boolean ?: false
                Log.i(TAG, "closeSingleTask removeTask($taskId, $packageName) -> $removed")
                if (removed) ok = true
            } catch (t: Throwable) {
                Log.w(TAG, "closeSingleTask removeTask($taskId) failed", t)
            }
        }

        // Only force-stop if no other running task belongs to this package
        if (packageName.isNotBlank() && iatm != null) {
            val remaining = queryAllRootOrRunningTasks(iatm).any { task ->
                readTaskId(task) != taskId && taskMatchesPackage(task, packageName)
            }
            if (!remaining) {
                try {
                    val forceStop = iam?.javaClass?.methods?.firstOrNull {
                        it.name == "forceStopPackage" &&
                            it.parameterTypes.size == 2 &&
                            it.parameterTypes[0] == String::class.java &&
                            it.parameterTypes[1] == Int::class.javaPrimitiveType
                    }
                    forceStop?.invoke(iam, packageName, 0)
                    killMatchingProcesses(packageName)
                    ok = true
                    Log.i(TAG, "closeSingleTask forceStopped $packageName (no tasks left)")
                } catch (t: Throwable) {
                    Log.w(TAG, "closeSingleTask forceStop($packageName) failed", t)
                }
            }
        }

        if (protectDisplay0 && protectedTopTaskId != null) {
            spawnDisplay0RestoreGuard(protectedTopTaskId, guardLauncherPkg, "closeSingleTask($taskId)")
        }
        return ok
    }

    private fun launchShortcutInternal(packageName: String, shortcutId: String, displayId: Int): Boolean {
        val opts = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()

        // Primary: ILauncherApps.startShortcut(...)
        try {
            val binder = getServiceBinder("launcherapps")
            if (binder != null) {
                val stubClass = Class.forName("android.content.pm.ILauncherApps\$Stub")
                val launcherApps = stubClass.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
                if (launcherApps != null) {
                    val m7 = launcherApps.javaClass.methods.firstOrNull {
                        it.name == "startShortcut" && it.parameterTypes.size == 7
                    }
                    val ok: Boolean = if (m7 != null) {
                        (m7.invoke(
                            launcherApps,
                            "com.android.shell",
                            packageName,
                            null,
                            shortcutId,
                            null as Rect?,
                            opts,
                            0
                        ) as? Boolean) == true
                    } else {
                        val m6 = launcherApps.javaClass.methods.firstOrNull {
                            it.name == "startShortcut" && it.parameterTypes.size == 6
                        }
                        if (m6 != null) {
                            (m6.invoke(
                                launcherApps,
                                "com.android.shell",
                                packageName,
                                shortcutId,
                                null as Rect?,
                                opts,
                                0
                            ) as? Boolean) == true
                        } else {
                            false
                        }
                    }
                    if (ok) {
                        Log.i(TAG, "ILauncherApps.startShortcut($packageName, $shortcutId, display=$displayId) -> true")
                        return true
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "ILauncherApps.startShortcut failed for $packageName/$shortcutId", t)
        }

        // Fallback: reconstruct Intent from `dumpsys shortcut`
        return try {
            val dump = dumpShortcutsInternal()
            val canonical = CocoonShortcutParser.canonicalizeShortcutId(shortcutId)
            val entry = CocoonShortcutParser.parseDumpsysOutput(dump).firstOrNull {
                it.packageName == packageName &&
                    (it.shortcutId.equals(shortcutId, ignoreCase = true) ||
                        it.canonicalShortcutId.equals(canonical, ignoreCase = true))
            } ?: return false
            val cmpClass = entry.intentComponentClass ?: return false
            val intent = Intent(entry.intentAction ?: Intent.ACTION_MAIN).apply {
                component = ComponentName(packageName, cmpClass)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                entry.shortcutValues.forEach { (k, v) -> putExtra(k, v) }
            }
            startIntentInternal(intent, displayId)
        } catch (t: Throwable) {
            Log.w(TAG, "Shortcut fallback intent failed for $packageName/$shortcutId", t)
            false
        }
    }

    private fun startIntentInternal(intent: Intent, displayId: Int): Boolean {
        val iatm = getActivityTaskManager() ?: return false
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val opts = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
            val m11 = iatm.javaClass.methods.firstOrNull {
                it.name == "startActivity" && it.parameterTypes.size == 11
            }
            val res: Int = if (m11 != null) {
                (m11.invoke(
                    iatm,
                    null,
                    "com.android.shell",
                    null,
                    intent,
                    intent.type,
                    null,
                    null,
                    0,
                    0,
                    null,
                    opts
                ) as? Int) ?: -1
            } else {
                val m10 = iatm.javaClass.methods.firstOrNull {
                    it.name == "startActivity" && it.parameterTypes.size == 10
                }
                if (m10 != null) {
                    (m10.invoke(
                        iatm,
                        null,
                        "com.android.shell",
                        intent,
                        intent.type,
                        null,
                        null,
                        0,
                        0,
                        null,
                        opts
                    ) as? Int) ?: -1
                } else {
                    -1
                }
            }
            Log.i(TAG, "startIntent(${intent.component ?: intent.`package`}, display=$displayId) -> $res")
            res >= 0
        } catch (t: Throwable) {
            Log.w(TAG, "startIntentInternal failed for ${intent.component ?: intent.`package`}", t)
            false
        }
    }

    private fun openRecentsInternal(): Boolean {
        // Primary fallback: toggle overview via IStatusBarService.toggleRecentApps()
        try {
            val sbBinder = getServiceBinder("statusbar")
            if (sbBinder != null) {
                val stub = Class.forName("com.android.internal.statusbar.IStatusBarService\$Stub")
                val svc = stub.getMethod("asInterface", IBinder::class.java).invoke(null, sbBinder)
                svc?.javaClass?.getMethod("toggleRecentApps")?.invoke(svc)
                Log.i(TAG, "IStatusBarService.toggleRecentApps() invoked")
                return true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "toggleRecentApps failed", t)
        }
        // Secondary fallback: launch Quickstep RecentsActivity directly
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(
                    "com.android.launcher3",
                    "com.android.quickstep.RecentsActivity"
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startIntentInternal(intent, 0)
        } catch (t: Throwable) {
            Log.w(TAG, "RecentsActivity fallback failed", t)
            false
        }
    }

    private fun getDisplayManagerService(): Any? {
        return try {
            val binder = getServiceBinder("display") ?: return null
            val stub = Class.forName("android.hardware.display.IDisplayManager\$Stub")
            stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        } catch (t: Throwable) {
            Log.w(TAG, "IDisplayManager unavailable", t)
            null
        }
    }

    private fun setDisplayBrightnessInternal(
        displayId: Int,
        brightness01: Float,
        settingPercent: Int
    ): Boolean {
        val clampedFloat = brightness01.coerceIn(0.005f, 1.0f)
        val clampedPct = settingPercent.coerceIn(0, 100)
        var binderOk = false
        val idm = getDisplayManagerService()
        if (idm != null) {
            try {
                val method = idm.javaClass.methods.firstOrNull {
                    it.name == "setBrightness" &&
                        it.parameterTypes.size == 2 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                        it.parameterTypes[1] == Float::class.javaPrimitiveType
                }
                if (method != null) {
                    method.invoke(idm, displayId, clampedFloat)
                    binderOk = true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "IDisplayManager.setBrightness($displayId, $clampedFloat) failed", t)
            }
        }

        val settingOk = if (displayId == 0) {
            val raw255 = (1 + (clampedPct / 100f) * 254f).roundToInt().coerceIn(1, 255)
            putSettingInternal("system", "screen_brightness_mode", "0")
            putSettingInternal("system", "screen_brightness", raw255.toString())
        } else {
            putSettingInternal("system", "dual_screen_brightness_level", clampedPct.toString())
        }
        return binderOk || settingOk
    }

    private fun getDisplayBrightnessInternal(displayId: Int): Float {
        val idm = getDisplayManagerService() ?: return -1f
        try {
            val getMethod = idm.javaClass.methods.firstOrNull {
                it.name == "getBrightness" &&
                    it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            if (getMethod != null) {
                val res = getMethod.invoke(idm, displayId) as? Float
                if (res != null && !res.isNaN() && res in 0f..1f) return res
            }
        } catch (t: Throwable) {
            Log.d(TAG, "IDisplayManager.getBrightness($displayId) failed", t)
        }

        return try {
            val infoMethod = idm.javaClass.methods.firstOrNull {
                it.name == "getBrightnessInfo" &&
                    it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            val info = infoMethod?.invoke(idm, displayId) ?: return -1f
            val field = info.javaClass.getField("brightness")
            val v = field.getFloat(info)
            if (!v.isNaN() && v in 0f..1f) v else -1f
        } catch (t: Throwable) {
            Log.d(TAG, "IDisplayManager.getBrightnessInfo($displayId) failed", t)
            -1f
        }
    }

    private fun getSettingInternal(namespace: String, key: String): String? {
        val ns = namespace.lowercase().let {
            if (it == "secure" || it == "global") it else "system"
        }
        val result = callSettingsProvider(ns, "GET_$ns", key, null) ?: return null
        return try {
            result.getString("value")
        } catch (_: Throwable) {
            null
        }
    }

    private fun putSettingInternal(namespace: String, key: String, value: String): Boolean {
        val ns = namespace.lowercase().let {
            if (it == "secure" || it == "global") it else "system"
        }
        val extras = Bundle().apply { putString("value", value) }
        return callSettingsProvider(ns, "PUT_$ns", key, extras) != null
    }

    private fun callSettingsProvider(
        ns: String,
        methodName: String,
        key: String,
        extras: Bundle?
    ): Bundle? {
        val iam = getActivityManager() ?: return null
        val token = Binder()
        var holder: Any? = null

        return try {
            val getProviderMethod = iam.javaClass.methods.firstOrNull {
                it.name == "getContentProviderExternal" && it.parameterTypes.size == 4
            } ?: return null
            holder = getProviderMethod.invoke(iam, "settings", 0, token, "SilkPrivHelper") ?: return null
            val provider = holder.javaClass.getField("provider").get(holder) ?: return null

            val callerPkg = if (Process.myUid() == Process.SHELL_UID) "com.android.shell" else "android"
            val callAttr = provider.javaClass.methods.firstOrNull {
                it.name == "call" &&
                    it.parameterTypes.size == 5 &&
                    it.parameterTypes[0].name == "android.content.AttributionSource"
            }
            val res = if (callAttr != null) {
                val attributionSource = AttributionSource.Builder(Process.myUid())
                    .setPackageName(callerPkg)
                    .build()
                callAttr.invoke(provider, attributionSource, "settings", methodName, key, extras)
            } else {
                val callLegacy = provider.javaClass.methods.firstOrNull {
                    it.name == "call" && it.parameterTypes.size == 5
                }
                if (callLegacy != null) {
                    callLegacy.invoke(provider, callerPkg, "settings", methodName, key, extras)
                } else {
                    val call4 = provider.javaClass.methods.firstOrNull {
                        it.name == "call" && it.parameterTypes.size == 4
                    }
                    if (call4 != null) {
                        call4.invoke(provider, callerPkg, methodName, key, extras)
                    } else {
                        return null
                    }
                }
            }
            (res as? Bundle) ?: Bundle.EMPTY
        } catch (t: Throwable) {
            Log.w(TAG, "callSettingsProvider($ns/$methodName/$key) failed", t)
            null
        } finally {
            if (holder != null) {
                try {
                    val removeAsUser = iam.javaClass.methods.firstOrNull {
                        it.name == "removeContentProviderExternalAsUser" && it.parameterTypes.size == 3
                    }
                    if (removeAsUser != null) {
                        removeAsUser.invoke(iam, "settings", token, 0)
                    } else {
                        val remove = iam.javaClass.methods.firstOrNull {
                            it.name == "removeContentProviderExternal" && it.parameterTypes.size == 2
                        }
                        remove?.invoke(iam, "settings", token)
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun goHomeOnDisplayInternal(
        displayId: Int,
        launcherPkg: String,
        protectDisplay0: Boolean = true
    ): Boolean {
        if (!protectDisplay0 || displayId == 0) {
            d0GuardGeneration.incrementAndGet()
        }
        val iatm = getActivityTaskManager() ?: return false
        val effectiveLauncher = launcherPkg.ifBlank { resolveHomePackageFromTasks(iatm) }
        val protectedTopTaskId = if (protectDisplay0 && displayId != 0) {
            findTopVisibleUserTaskOnDisplay(iatm, 0, effectiveLauncher)
        } else {
            null
        }

        // 1. Bring an existing Home or launcher task on target display to front
        for (task in queryAllRootOrRunningTasks(iatm)) {
            val taskDisplay = readTaskInt(task, "displayId", 0).coerceAtLeast(0)
            if (taskDisplay != displayId) continue
            val isHomeType = readActivityType(task) == 2
            val isLauncherPkg = effectiveLauncher.isNotBlank() && taskMatchesPackage(task, effectiveLauncher)
            if (!isHomeType && !isLauncherPkg) continue
            val taskId = readTaskId(task) ?: continue
            val brought = invokeStartActivityFromRecents(iatm, taskId, displayId)
            invokeSetFocusedRootTask(iatm, taskId)
            if (brought) {
                Log.i(TAG, "goHomeOnDisplay($displayId) focused existing task #$taskId ($effectiveLauncher)")
                if (protectedTopTaskId != null) {
                    spawnDisplay0RestoreGuard(protectedTopTaskId, effectiveLauncher, "goHomeOnDisplay($displayId)")
                }
                return true
            }
        }

        // 2. Secondary display specific Home intents (never touch Display 0)
        if (displayId != 0) {
            val secondaryHome = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_SECONDARY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            if (startIntentInternal(secondaryHome, displayId)) {
                if (protectedTopTaskId != null) {
                    spawnDisplay0RestoreGuard(protectedTopTaskId, effectiveLauncher, "goHomeOnDisplay($displayId)")
                }
                return true
            }
            if (effectiveLauncher == "rip.moth.cocoonshell") {
                val cocoonExt = Intent(Intent.ACTION_MAIN).apply {
                    component = ComponentName(
                        "rip.moth.cocoonshell",
                        "rip.moth.cocoonshell.ExternalDisplayActivity"
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                if (startIntentInternal(cocoonExt, displayId)) {
                    if (protectedTopTaskId != null) {
                        spawnDisplay0RestoreGuard(protectedTopTaskId, effectiveLauncher, "goHomeOnDisplay($displayId)")
                    }
                    return true
                }
            }
        }

        // 3. Fallback: standard CATEGORY_HOME targeted to displayId
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val started = startIntentInternal(homeIntent, displayId)
        if (protectedTopTaskId != null) {
            spawnDisplay0RestoreGuard(protectedTopTaskId, effectiveLauncher, "goHomeOnDisplay($displayId)")
        }
        return started
    }
}
