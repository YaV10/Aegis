package com.thor.silkoverlay.system

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import com.thor.silkoverlay.cocoon.CocoonBitmapLoader
import com.thor.silkoverlay.cocoon.CocoonMediaPaths
import com.thor.silkoverlay.service.SilkAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Captures the live screen image right before the overlay attaches (via AccessibilityService
 * takeScreenshot) with a hard 32 ms latency budget and smart caching / icon / wallpaper fallbacks.
 */
class DynamicScreenAccentManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val initialAccent = readPersistedAccent()
    private val _currentAccent = MutableStateFlow(initialAccent)
    val currentAccent: StateFlow<DynamicAccentColors> = _currentAccent.asStateFlow()

    @Volatile
    private var lastPackageName: String? = null
    @Volatile
    private var lastCaptureUptimeMs: Long = 0L
    @Volatile
    private var lastLiveColors: DynamicAccentColors? = null

    fun captureBeforeOverlayShow(
        accessibilityService: SilkAccessibilityService?,
        activeApp: ActiveAppInfo,
        cocoonMedia: CocoonMediaPaths? = null,
        onReady: (DynamicAccentColors) -> Unit
    ) {
        val fallback = resolveFallbackAccent(activeApp, cocoonMedia)

        if (accessibilityService == null) {
            updateAccent(fallback, fromLiveCapture = false, packageName = activeApp.packageName)
            onReady(fallback)
            return
        }

        val delivered = AtomicBoolean(false)
        val timeoutRunnable = Runnable {
            if (delivered.compareAndSet(false, true)) {
                updateAccent(fallback, fromLiveCapture = false, packageName = activeApp.packageName)
                onReady(fallback)
            }
        }
        mainHandler.postDelayed(timeoutRunnable, MAX_CAPTURE_WAIT_MS)

        accessibilityService.captureDisplayAccent { extracted ->
            mainHandler.post {
                mainHandler.removeCallbacks(timeoutRunnable)
                val resolved = extracted ?: fallback
                if (extracted != null) {
                    updateAccent(extracted, fromLiveCapture = true, packageName = activeApp.packageName)
                } else if (!delivered.get()) {
                    updateAccent(fallback, fromLiveCapture = false, packageName = activeApp.packageName)
                }
                if (delivered.compareAndSet(false, true)) {
                    onReady(resolved)
                }
            }
        }
    }

    private fun resolveFallbackAccent(
        activeApp: ActiveAppInfo,
        cocoonMedia: CocoonMediaPaths?
    ): DynamicAccentColors {
        val now = SystemClock.uptimeMillis()
        val cached = lastLiveColors
        if (cached != null &&
            lastPackageName == activeApp.packageName &&
            now - lastCaptureUptimeMs in 0L..CACHE_TTL_MS
        ) {
            return cached
        }

        // Prefer Cocoon Hero or Icon artwork for the game when available
        val cocoonArtwork = cocoonMedia?.heroFile ?: cocoonMedia?.iconFile
        if (cocoonArtwork != null) {
            try {
                val bmp = CocoonBitmapLoader.loadArgbBitmap(cocoonArtwork, maxSize = 64)
                if (bmp != null) {
                    val pixels = IntArray(bmp.width * bmp.height)
                    bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                    val extracted = AccentColorExtractor.extractFromArgbPixels(pixels, bmp.width, bmp.height)
                    bmp.recycle()
                    return extracted
                }
            } catch (t: Throwable) {
                Log.d(TAG, "Cocoon artwork accent extraction failed", t)
            }
        }

        // App icon fallback when game/app is active
        val icon = activeApp.icon
        if (icon != null && !activeApp.isLauncher) {
            try {
                val bmp = icon.toBitmap(width = 32, height = 32, config = Bitmap.Config.ARGB_8888)
                val pixels = IntArray(bmp.width * bmp.height)
                bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                val extracted = AccentColorExtractor.extractFromArgbPixels(pixels, bmp.width, bmp.height)
                bmp.recycle()
                return extracted
            } catch (t: Throwable) {
                Log.d(TAG, "App icon accent extraction failed", t)
            }
        }

        // System wallpaper fallback
        try {
            val wm = WallpaperManager.getInstance(appContext)
            val wpColors = wm?.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            val primary = wpColors?.primaryColor?.toArgb()
            if (primary != null) {
                return AccentColorExtractor.fromSeedArgb(primary)
            }
        } catch (_: Throwable) {
        }

        return _currentAccent.value
    }

    private fun updateAccent(
        colors: DynamicAccentColors,
        fromLiveCapture: Boolean,
        packageName: String
    ) {
        _currentAccent.value = colors
        if (fromLiveCapture) {
            lastLiveColors = colors
            lastPackageName = packageName
            lastCaptureUptimeMs = SystemClock.uptimeMillis()
        }
        prefs.edit()
            .putInt(KEY_START_ARGB, colors.startArgb)
            .putInt(KEY_END_ARGB, colors.endArgb)
            .putInt(KEY_ON_ACCENT_ARGB, colors.onAccentArgb)
            .apply()
    }

    private fun readPersistedAccent(): DynamicAccentColors {
        val defaultStart = CocoonAccentPalette.FRESH.startHex.toInt()
        val defaultEnd = CocoonAccentPalette.FRESH.endHex.toInt()
        val start = prefs.getInt(KEY_START_ARGB, defaultStart)
        val end = prefs.getInt(KEY_END_ARGB, defaultEnd)
        val onAccent = prefs.getInt(
            KEY_ON_ACCENT_ARGB,
            AccentColorExtractor.chooseOnAccentArgb(start, end)
        )
        return DynamicAccentColors(start, end, onAccent)
    }

    companion object {
        private const val TAG = "DynamicAccent"
        private const val PREFS_NAME = "silk_dynamic_accent"
        private const val KEY_START_ARGB = "start_argb"
        private const val KEY_END_ARGB = "end_argb"
        private const val KEY_ON_ACCENT_ARGB = "on_accent_argb"
        private const val MAX_CAPTURE_WAIT_MS = 32L
        private const val CACHE_TTL_MS = 20_000L
    }
}
