package com.thor.silkoverlay.system

import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import com.thor.silkoverlay.privileged.SilkPrivilegedClient

object AppCloser {
    private const val TAG = "AppCloser"

    val STATIC_PROTECTED_PACKAGES = setOf(
        "android",
        "com.aegis.overlay",
        "com.thor.silkoverlay",
        "com.android.systemui",
        "com.android.settings",
        "com.android.launcher3",
        "com.odin.dualscreen.assistant",
        "com.odin.gameassistant",
        "com.odin.mapping",
        "com.odin.settings",
        "com.retroidpocket.dualscreen.assistant",
        "com.retroidpocket.gamelauncher",
        "com.rp.gameassistant",
        "com.rp.mapping",
        "com.rp.settings"
    )

    fun isProtectedPackage(packageName: String?, launcherPackage: String?): Boolean {
        if (packageName.isNullOrBlank()) return true
        if (packageName in STATIC_PROTECTED_PACKAGES) return true
        if (launcherPackage != null && packageName == launcherPackage) return true
        return false
    }

    fun goToHomeLauncher(context: Context) {
        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            val opts = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle()
            context.startActivity(homeIntent, opts)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to launch home intent", t)
        }
    }

    fun goToHomeOnDisplay(
        context: Context,
        displayId: Int,
        protectDisplay0: Boolean = true
    ) {
        if (displayId == Display.DEFAULT_DISPLAY) {
            goToHomeLauncher(context)
            return
        }
        val appContext = context.applicationContext
        val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(appContext).orEmpty()
        Thread({
            if (SilkPrivilegedClient.goHomeOnDisplay(appContext, displayId, launcherPkg, protectDisplay0)) {
                return@Thread
            }
            launchSecondaryHomeFallback(appContext, displayId, launcherPkg)
        }, "SilkGoHomeD$displayId").apply { isDaemon = true }.start()
    }

    fun goToHomeBothScreens(context: Context, secondaryDisplayId: Int?) {
        val appContext = context.applicationContext
        Thread({
            goToHomeBothScreensSync(appContext, secondaryDisplayId)
        }, "SilkGoHomeBoth").apply { isDaemon = true }.start()
    }

    fun goToHomeBothScreensSync(context: Context, secondaryDisplayId: Int?) {
        val appContext = context.applicationContext
        val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(appContext).orEmpty()
        if (!SilkPrivilegedClient.goHomeOnDisplay(
                appContext,
                Display.DEFAULT_DISPLAY,
                launcherPkg,
                protectDisplay0 = false
            )
        ) {
            goToHomeLauncher(appContext)
        }
        if (secondaryDisplayId != null && secondaryDisplayId != Display.DEFAULT_DISPLAY) {
            if (!SilkPrivilegedClient.goHomeOnDisplay(
                    appContext,
                    secondaryDisplayId,
                    launcherPkg,
                    protectDisplay0 = false
                )
            ) {
                launchSecondaryHomeFallback(appContext, secondaryDisplayId, launcherPkg)
            }
        }
    }

    private fun launchSecondaryHomeFallback(
        appContext: Context,
        displayId: Int,
        launcherPkg: String
    ) {
        val opts = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
        try {
            val secIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_SECONDARY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            appContext.startActivity(secIntent, opts)
            return
        } catch (_: Throwable) {
        }
        if (launcherPkg == "rip.moth.cocoonshell") {
            try {
                val extIntent = Intent(Intent.ACTION_MAIN).apply {
                    component = ComponentName(
                        "rip.moth.cocoonshell",
                        "rip.moth.cocoonshell.ExternalDisplayActivity"
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                appContext.startActivity(extIntent, opts)
            } catch (t: Throwable) {
                Log.w(TAG, "ExternalDisplayActivity fallback failed on display $displayId", t)
            }
        }
    }

    /**
     * Transitions smoothly to the Home launcher (e.g., Cocoon) and force-stops the active app.
     * Protected vendor/system/launcher packages are never terminated.
     */
    fun closeApp(
        context: Context,
        packageName: String,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val appContext = context.applicationContext
        val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(appContext)
        if (isProtectedPackage(packageName, launcherPkg) || !AynPServerClient.isValidPackageName(packageName)) {
            Log.i(TAG, "Refusing to close protected/invalid package: $packageName")
            onComplete(false)
            return
        }

        // 1. Return to launcher first so Android doesn't immediately respawn the activity
        goToHomeLauncher(appContext)

        // 2. Remove tasks (all displays + Recents), force-stop, and kill stray processes
        Handler(Looper.getMainLooper()).postDelayed({
            Thread({
                var closed = SilkPrivilegedClient.closePackageAndRemoveTasks(appContext, packageName)
                if (!closed) {
                    closed = tryRootForceStop(packageName)
                }
                if (!closed && AynPServerClient.isAvailable()) {
                    val res = AynPServerClient.exec(
                        "am force-stop ${AynPServerClient.shellQuote(packageName)}",
                        wait = true
                    )
                    closed = res.isSuccess
                }
                if (!closed) {
                    try {
                        val am = appContext.getSystemService(ActivityManager::class.java)
                        am?.killBackgroundProcesses(packageName)
                        closed = true
                    } catch (t: Throwable) {
                        Log.w(TAG, "killBackgroundProcesses failed for $packageName", t)
                    }
                }
                Handler(Looper.getMainLooper()).post {
                    onComplete(closed)
                }
            }, "SilkAppCloser").apply { isDaemon = true }.start()
        }, 120L)
    }

    private fun tryRootForceStop(packageName: String): Boolean {
        return try {
            val proc = ProcessBuilder("su", "-c", "am force-stop ${AynPServerClient.shellQuote(packageName)}")
                .redirectErrorStream(true)
                .start()
            proc.waitFor() == 0
        } catch (_: Throwable) {
            false
        }
    }
}
