package com.thor.silkoverlay.system

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.view.inputmethod.InputMethodManager
import com.thor.silkoverlay.R

data class ActiveAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isLauncher: Boolean
)

/**
 * Tracks the currently active game/app on the primary screen so Silk Overlay can display
 * its icon and title and close it cleanly.
 */
object ForegroundAppTracker {
    @Volatile
    private var lastObservedPackage: String? = null

    @Volatile
    private var lastObservedClassPackage: String? = null

    @Volatile
    private var lastObservedClassName: String? = null

    private val IGNORED_PACKAGES = setOf(
        "com.aegis.overlay",
        "com.thor.silkoverlay",
        "com.android.systemui",
        "com.odin.dualscreen.assistant",
        "com.retroidpocket.dualscreen.assistant",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller"
    )

    private val DUMPSYS_PKG_REGEX = Regex("""([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z][a-zA-Z0-9_]*)+)/""")

    fun onWindowStateChanged(context: Context, packageName: String?, className: String? = null) {
        if (packageName.isNullOrBlank()) return
        if (shouldIgnore(context, packageName)) return
        lastObservedPackage = packageName
        if (!className.isNullOrBlank() && !isTransientOrCompanionWindowClass(className)) {
            lastObservedClassPackage = packageName
            lastObservedClassName = className
        }
    }

    private fun isTransientOrCompanionWindowClass(className: String): Boolean {
        return className.startsWith("android.widget.") ||
            className.startsWith("android.view.") ||
            className.startsWith("android.inputmethodservice.") ||
            className == "android.app.Dialog" ||
            className.contains("Popup", ignoreCase = true) ||
            className.contains("Toast", ignoreCase = true) ||
            className.endsWith(".CompanionHostActivity") ||
            className.endsWith(".ScreenSetupActivity")
    }

    fun getLastObservedPackage(): String? = lastObservedPackage

    fun getLastObservedClassName(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        return if (lastObservedClassPackage == packageName) lastObservedClassName else null
    }

    fun resolveHomeLauncherPackage(context: Context): String? {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolved?.activityInfo?.packageName
        } catch (_: Throwable) {
            null
        }
    }

    fun isCurrentlyOnLauncher(context: Context): Boolean {
        val launcherPkg = resolveHomeLauncherPackage(context) ?: return false
        val activePkg = detectActivePackage(context) ?: return false
        return activePkg == launcherPkg
    }

    fun detectActivePackage(context: Context): String? {
        // 1. Live accessibility event observation
        val observed = lastObservedPackage
        if (!observed.isNullOrBlank() && !shouldIgnore(context, observed)) {
            return observed
        }

        // 2. UsageStatsManager fallback (last 60 seconds)
        val fromUsage = queryUsageStatsPackage(context)
        if (!fromUsage.isNullOrBlank() && !shouldIgnore(context, fromUsage)) {
            lastObservedPackage = fromUsage
            return fromUsage
        }

        // 3. AYN Thor PServerBinder dumpsys fallback
        val fromDumpsys = queryDumpsysTopPackage(context)
        if (!fromDumpsys.isNullOrBlank() && !shouldIgnore(context, fromDumpsys)) {
            lastObservedPackage = fromDumpsys
            return fromDumpsys
        }

        return resolveHomeLauncherPackage(context)
    }

    fun resolveActiveAppInfo(context: Context): ActiveAppInfo {
        val launcherPkg = resolveHomeLauncherPackage(context)
        val pkg = detectActivePackage(context) ?: launcherPkg ?: "android"
        val isLauncher = (launcherPkg != null && pkg == launcherPkg) || AppCloser.isProtectedPackage(pkg, launcherPkg)

        val pm = context.packageManager
        val label = try {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString()
        } catch (_: Throwable) {
            if (isLauncher) AegisLocaleManager.localizedResourcesContext(context).getString(R.string.common_home) else pkg
        }
        val icon = try {
            pm.getApplicationIcon(pkg)
        } catch (_: Throwable) {
            null
        }

        return ActiveAppInfo(
            packageName = pkg,
            label = if (isLauncher && label.isBlank()) AegisLocaleManager.localizedResourcesContext(context).getString(R.string.ov_home_badge) else label,
            icon = icon,
            isLauncher = isLauncher
        )
    }

    private fun shouldIgnore(context: Context, packageName: String): Boolean {
        if (packageName in IGNORED_PACKAGES) return true
        if (packageName == context.packageName) return true
        return try {
            val imm = context.getSystemService(InputMethodManager::class.java)
            imm?.enabledInputMethodList?.any { it.packageName == packageName } == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun queryUsageStatsPackage(context: Context): String? {
        return try {
            val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
            val end = System.currentTimeMillis()
            val start = end - 60_000L
            val events = usm.queryEvents(start, end) ?: return null
            val event = UsageEvents.Event()
            var latestPkg: String? = null
            var latestTime = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED &&
                    event.timeStamp >= latestTime &&
                    !event.packageName.isNullOrBlank() &&
                    !shouldIgnore(context, event.packageName)
                ) {
                    latestTime = event.timeStamp
                    latestPkg = event.packageName
                }
            }
            latestPkg
        } catch (_: Throwable) {
            null
        }
    }

    private fun queryDumpsysTopPackage(context: Context): String? {
        if (!AynPServerClient.isAvailable()) return null
        val out = AynPServerClient.exec(
            "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 5",
            wait = true
        ).getOrNull().orEmpty()
        for (line in out.lineSequence()) {
            val match = DUMPSYS_PKG_REGEX.find(line) ?: continue
            val pkg = match.groupValues[1]
            if (!shouldIgnore(context, pkg)) return pkg
        }
        return null
    }
}
