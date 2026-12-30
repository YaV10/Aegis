package com.thor.silkoverlay.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import android.view.KeyEvent
import com.thor.silkoverlay.overlay.SilkOverlayWindowManager
import com.thor.silkoverlay.system.AppCloser
import com.thor.silkoverlay.system.AynMappingHomeClient
import com.thor.silkoverlay.system.AynPServerClient
import com.thor.silkoverlay.system.DeviceCapabilitiesDetector
import com.thor.silkoverlay.system.ForegroundAppTracker
import com.thor.silkoverlay.system.GlobalShortcutAction
import com.thor.silkoverlay.system.GlobalShortcutChordEngine
import com.thor.silkoverlay.system.HomeKeyStateMachine
import com.thor.silkoverlay.system.OverlayPreferences

/**
 * Coordinates Home button interception from AYN Thor's mapping service ("com.odin.mapping"),
 * AccessibilityService fallback key events, optional AYN physical TCC button broadcasts, and
 * thread-safe zero-leak global chord shortcuts (Home/Back + button).
 */
class HomeInputCoordinator(
    private val appContext: Context,
    private val preferences: OverlayPreferences,
    private val overlayManager: SilkOverlayWindowManager
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val chordLock = Object()
    private var pendingRunnable: Runnable? = null
    private val chordRunnables = mutableMapOf<String, Runnable>()
    private val lastMappingEventMs = mutableMapOf<Int, Pair<Long, Boolean>>()

    @Volatile
    private var accessibilityServiceRef: SilkAccessibilityService? = null

    val isMappingConnected: Boolean
        get() = mappingClient.isConnected

    val isAccessibilityActive: Boolean
        get() = accessibilityServiceRef != null

    private val stateMachine = HomeKeyStateMachine(
        schedule = { delayMs, action ->
            pendingRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable { action() }
            pendingRunnable = r
            mainHandler.postDelayed(r, delayMs)
        },
        cancelAll = {
            pendingRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingRunnable = null
        },
        modeProvider = { preferences.config.value.activationMode },
        isOverlayOpen = { overlayManager.isShowing },
        shouldInterceptNow = {
            preferences.config.value.overlayEnabled &&
                (preferences.config.value.interceptOnLauncher ||
                    !ForegroundAppTracker.isCurrentlyOnLauncher(appContext))
        },
        onToggleOverlay = {
            mainHandler.post {
                if (!preferences.config.value.overlayEnabled) {
                    passThroughHome()
                    return@post
                }
                performLightHaptic()
                toggleOverlay()
            }
        },
        onPassThroughHome = {
            mainHandler.post { passThroughHome() }
        },
        onEmergencyHide = {
            mainHandler.post {
                overlayManager.forceRemoveImmediate()
            }
        }
    )

    private val chordEngine: GlobalShortcutChordEngine = GlobalShortcutChordEngine(
        schedule = { tag, delayMs, action ->
            synchronized(chordLock) {
                chordRunnables.remove(tag)?.let { mainHandler.removeCallbacks(it) }
                val r = Runnable {
                    synchronized(chordLock) {
                        chordRunnables.remove(tag)
                        action()
                    }
                }
                chordRunnables[tag] = r
                mainHandler.postDelayed(r, delayMs)
            }
        },
        cancel = { tag ->
            synchronized(chordLock) {
                chordRunnables.remove(tag)?.let { mainHandler.removeCallbacks(it) }
            }
        },
        nowMs = { SystemClock.uptimeMillis() },
        isEnabled = {
            preferences.config.value.globalShortcutsEnabled &&
                (accessibilityServiceRef != null || mappingClient.extraListenerRegistered) &&
                !isForegroundAppIgnoredForShortcuts()
        },
        bindingsProvider = {
            val hasDual = DeviceCapabilitiesDetector.hasSecondaryDisplay(appContext)
            preferences.config.value.globalShortcuts.filter { binding ->
                hasDual || !binding.action.requiresDualScreen
            }
        },
        isOverlayOpen = { overlayManager.isShowing },
        homeModeProvider = { preferences.config.value.activationMode },
        onExecuteAction = { action ->
            mainHandler.post { executeGlobalShortcut(action) }
        },
        onHomeStandaloneEvent = { isDown, isRepeat ->
            stateMachine.onHomeEvent(isDown = isDown, isRepeat = isRepeat)
        },
        onBackShortTapPassthrough = {
            mainHandler.post {
                val svc = accessibilityServiceRef
                if (svc != null && svc.performBackAction()) {
                    return@post
                }
                if (AynPServerClient.isAvailable()) {
                    AynPServerClient.exec("input keyevent 4", wait = false)
                }
            }
        },
        onHomeQuickTapOpenOverlay = {
            mainHandler.post {
                if (!preferences.config.value.overlayEnabled) {
                    passThroughHome()
                    return@post
                }
                performLightHaptic()
                toggleOverlay()
            }
        }
    )

    private val mappingClient = AynMappingHomeClient(
        context = appContext,
        onHomeEvent = { isDown ->
            synchronized(chordLock) {
                chordEngine.onKeyEvent(KeyEvent.KEYCODE_HOME, isDown = isDown, isRepeat = false)
            }
        },
        onControllerKeyEvent = { keyCode: Int, isDown: Boolean, isRepeat: Boolean ->
            if (overlayManager.isShowing) {
                false
            } else {
                val consumed = synchronized(chordLock) {
                    val result = chordEngine.onKeyEvent(keyCode, isDown = isDown, isRepeat = isRepeat)
                    lastMappingEventMs[keyCode] = SystemClock.uptimeMillis() to result
                    result
                }
                consumed
            }
        }
    )

    fun start() {
        mappingClient.bind()
    }

    fun stop() {
        synchronized(chordLock) {
            chordEngine.reset()
            lastMappingEventMs.clear()
        }
        stateMachine.resetPending()
        mappingClient.unbind()
    }

    fun attachAccessibilityService(service: SilkAccessibilityService?) {
        accessibilityServiceRef = service
        Log.i(TAG, "SilkAccessibilityService attached=${service != null}")
        if (service != null) {
            mappingClient.bind()
        }
    }

    fun onFallbackHomeKey(isDown: Boolean, isRepeat: Boolean): Boolean {
        // Avoid double-processing if AYN's mapping binder is actively handling HOME
        if (mappingClient.isConnected) return false
        return synchronized(chordLock) {
            chordEngine.onKeyEvent(KeyEvent.KEYCODE_HOME, isDown = isDown, isRepeat = isRepeat)
        }
    }

    fun onHardwareKeyEvent(event: KeyEvent): Boolean {
        if (overlayManager.isShowing) return false
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUp = event.action == KeyEvent.ACTION_UP
        if (!isDown && !isUp) return false
        val now = SystemClock.uptimeMillis()
        return synchronized(chordLock) {
            val recent = lastMappingEventMs[event.keyCode]
            if (recent != null && now - recent.first <= DEDUP_WINDOW_MS) {
                return@synchronized recent.second
            }
            chordEngine.onKeyEvent(
                keyCode = event.keyCode,
                isDown = isDown,
                isRepeat = event.repeatCount > 0
            )
        }
    }

    private fun isForegroundAppIgnoredForShortcuts(): Boolean {
        val ignored = preferences.config.value.ignoredShortcutPackages
        if (ignored.isEmpty()) return false
        val currentPkg = ForegroundAppTracker.getLastObservedPackage() ?: return false
        return currentPkg in ignored
    }

    private fun executeGlobalShortcut(action: GlobalShortcutAction) {
        Log.i(TAG, "Executing global shortcut: $action")
        performLightHaptic()
        val svc = accessibilityServiceRef
        overlayManager.executeGlobalShortcut(
            action = action,
            overlayContext = svc ?: appContext,
            useAccessibilityType = svc != null
        )
    }

    fun onGuideKeyPressed() {
        if (!preferences.config.value.overlayEnabled) return
        performLightHaptic()
        toggleOverlay()
    }

    fun onTccButtonEvent(isDown: Boolean, isLongPress: Boolean) {
        if (!preferences.config.value.overlayEnabled || !preferences.config.value.listenAynTccButton) return
        if (!isDown && !isLongPress) {
            performLightHaptic()
            toggleOverlay()
        }
    }

    private fun passThroughHome() {
        val svc = accessibilityServiceRef
        if (svc != null && svc.performHomeAction()) return
        AppCloser.goToHomeLauncher(appContext)
    }

    fun toggleOverlay() {
        val svc = accessibilityServiceRef
        if (svc != null) {
            overlayManager.toggle(overlayContext = svc, useAccessibilityType = true)
        } else {
            overlayManager.toggle(overlayContext = appContext, useAccessibilityType = false)
        }
    }

    fun showOverlayPreview() {
        val svc = accessibilityServiceRef
        if (svc != null) {
            overlayManager.show(overlayContext = svc, useAccessibilityType = true)
        } else {
            overlayManager.show(overlayContext = appContext, useAccessibilityType = false)
        }
    }

    fun openAndroidRecents(): Boolean {
        val svc = accessibilityServiceRef
        return svc?.performRecentsAction() == true
    }

    fun getAccessibilityService(): SilkAccessibilityService? = accessibilityServiceRef

    private fun performLightHaptic() {
        try {
            val vm = appContext.getSystemService(VibratorManager::class.java)
            vm?.defaultVibrator?.vibrate(
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            )
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "SilkHomeCoord"
        private const val DEDUP_WINDOW_MS = 45L
    }
}
