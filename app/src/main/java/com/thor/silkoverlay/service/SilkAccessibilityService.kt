package com.thor.silkoverlay.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.thor.silkoverlay.SilkOverlayApp
import com.thor.silkoverlay.system.AccentColorExtractor
import com.thor.silkoverlay.system.DynamicAccentColors
import com.thor.silkoverlay.system.ForegroundAppTracker
import java.util.concurrent.Executors

class SilkAccessibilityService : AccessibilityService() {

    private val app: SilkOverlayApp
        get() = application as SilkOverlayApp

    private val mainHandler = Handler(Looper.getMainLooper())

    private val screenshotExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SilkScreenAccent").apply { isDaemon = true }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.homeCoordinator.attachAccessibilityService(this)
        SilkMonitorService.start(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            val cls = event.className?.toString()
            ForegroundAppTracker.onWindowStateChanged(this, pkg, cls)
            if (!pkg.isNullOrBlank()) {
                val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(this)
                app.playtimeTracker.onForegroundAppChanged(
                    packageName = pkg,
                    isLauncher = (launcherPkg != null && pkg == launcherPkg)
                )
            }
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUp = event.action == KeyEvent.ACTION_UP
        if (!isDown && !isUp) return false

        return when (event.keyCode) {
            KeyEvent.KEYCODE_HOME -> {
                app.homeCoordinator.onFallbackHomeKey(
                    isDown = isDown,
                    isRepeat = event.repeatCount > 0
                )
            }
            KeyEvent.KEYCODE_BUTTON_MODE -> {
                if (isDown && event.repeatCount == 0) {
                    app.homeCoordinator.onGuideKeyPressed()
                }
                true
            }
            else -> app.homeCoordinator.onHardwareKeyEvent(event)
        }
    }

    fun captureDisplayAccent(onResult: (DynamicAccentColors?) -> Unit) {
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                screenshotExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBuffer = screenshot.hardwareBuffer
                        var result: DynamicAccentColors? = null
                        try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                            if (hwBitmap != null) {
                                val swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap.recycle()
                                if (swBitmap != null) {
                                    val scaled = Bitmap.createScaledBitmap(swBitmap, 48, 27, true)
                                    if (scaled !== swBitmap) swBitmap.recycle()
                                    val pixels = IntArray(scaled.width * scaled.height)
                                    scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
                                    result = AccentColorExtractor.extractFromArgbPixels(
                                        pixels,
                                        scaled.width,
                                        scaled.height
                                    )
                                    scaled.recycle()
                                }
                            }
                        } catch (t: Throwable) {
                            Log.d(TAG, "Screenshot accent extraction failed", t)
                        } finally {
                            try {
                                hwBuffer.close()
                            } catch (_: Throwable) {
                            }
                        }
                        onResult(result)
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.d(TAG, "takeScreenshot failed with errorCode=$errorCode")
                        onResult(null)
                    }
                }
            )
        } catch (t: Throwable) {
            Log.d(TAG, "takeScreenshot threw", t)
            onResult(null)
        }
    }

    fun performHomeAction(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun performBackAction(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun performRecentsAction(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun performSystemScreenshotAction(): Boolean = performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)

    fun captureDisplayBitmap(
        displayId: Int,
        retryOnRateLimit: Boolean = true,
        onResult: (Bitmap?) -> Unit
    ) {
        try {
            takeScreenshot(
                displayId,
                screenshotExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBuffer = screenshot.hardwareBuffer
                        var swBitmap: Bitmap? = null
                        try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                            if (hwBitmap != null) {
                                swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap.recycle()
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "captureDisplayBitmap copy failed for display=$displayId", t)
                        } finally {
                            try {
                                hwBuffer.close()
                            } catch (_: Throwable) {
                            }
                        }
                        onResult(swBitmap)
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "captureDisplayBitmap failed display=$displayId errorCode=$errorCode")
                        if (retryOnRateLimit && errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                            mainHandler.postDelayed(
                                { captureDisplayBitmap(displayId, retryOnRateLimit = false, onResult = onResult) },
                                950L
                            )
                        } else {
                            onResult(null)
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            Log.w(TAG, "captureDisplayBitmap threw for display=$displayId", t)
            onResult(null)
        }
    }

    override fun onInterrupt() {
        // Nothing to interrupt
    }

    override fun onDestroy() {
        app.homeCoordinator.attachAccessibilityService(null)
        screenshotExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SilkAccessibility"
    }
}
