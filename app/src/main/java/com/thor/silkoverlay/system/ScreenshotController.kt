package com.thor.silkoverlay.system

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.Display
import android.widget.Toast
import com.thor.silkoverlay.R
import com.thor.silkoverlay.SilkOverlayApp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Captures clean screenshots (with Silk Overlay removed beforehand) to Android's standard
 * `/sdcard/Pictures/Screenshots/` MediaStore gallery folder.
 *
 * - Display 0 (top screen): prefers `AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT` so
 *   Android 13 SystemUI shows its native shutter animation & share/edit thumbnail preview and
 *   bypasses `AccessibilityService.takeScreenshot`'s 1-second cooldown after dynamic accent sampling.
 *   Falls back to `takeScreenshot(0)` → `MediaStore`, then privileged `screencap -p`.
 * - Display 4 (bottom screen): captures via `AccessibilityService.takeScreenshot(displayId)`
 *   (with one automatic retry on rate-limit) and saves lossless PNG to `MediaStore`.
 */
object ScreenshotController {
    private const val TAG = "SilkScreenshot"
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SilkScreenshotIO").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    fun scheduleCaptureAfterDismiss(
        appContext: Context,
        handler: Handler = mainHandler,
        displayId: Int = Display.DEFAULT_DISPLAY,
        delayMs: Long = 160L
    ) {
        handler.postDelayed(
            { captureScreenAfterOverlayDismiss(appContext.applicationContext, displayId) },
            delayMs
        )
    }

    fun captureScreenAfterOverlayDismiss(
        appContext: Context,
        displayId: Int = Display.DEFAULT_DISPLAY
    ) {
        val svc = (appContext as? SilkOverlayApp)?.homeCoordinator?.getAccessibilityService()

        val resCtx = AegisLocaleManager.localizedResourcesContext(appContext)
        if (displayId == Display.DEFAULT_DISPLAY) {
            // 1. Native Android SystemUI screenshot (shutter animation + preview + MediaStore)
            if (svc != null && svc.performSystemScreenshotAction()) {
                Log.i(TAG, "Triggered native GLOBAL_ACTION_TAKE_SCREENSHOT on display 0")
                return
            }

            // 2. Fallback: AccessibilityService.takeScreenshot(0) -> MediaStore PNG
            if (svc != null) {
                svc.captureDisplayBitmap(Display.DEFAULT_DISPLAY, retryOnRateLimit = true) { bitmap ->
                    if (bitmap != null) {
                        saveBitmapToGallery(
                            appContext = appContext,
                            bitmap = bitmap,
                            fileSuffix = "",
                            successMessage = resCtx.getString(R.string.shot_saved)
                        )
                    } else {
                        captureDisplay0ViaScreencap(appContext)
                    }
                }
                return
            }

            // 3. Final fallback if AccessibilityService isn't attached
            captureDisplay0ViaScreencap(appContext)
            return
        }

        // Secondary display (AYN Thor bottom screen, displayId = 4)
        if (svc == null) {
            showToast(appContext, resCtx.getString(R.string.shot_unavailable))
            return
        }

        svc.captureDisplayBitmap(displayId, retryOnRateLimit = true) { bitmap ->
            if (bitmap != null) {
                saveBitmapToGallery(
                    appContext = appContext,
                    bitmap = bitmap,
                    fileSuffix = "_bas",
                    successMessage = resCtx.getString(R.string.shot_saved_bottom)
                )
            } else {
                showToast(appContext, resCtx.getString(R.string.shot_failed_bottom))
            }
        }
    }

    private fun saveBitmapToGallery(
        appContext: Context,
        bitmap: Bitmap,
        fileSuffix: String,
        successMessage: String
    ) {
        ioExecutor.execute {
            val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val fileName = "Screenshot_$timestamp$fileSuffix.png"
            val relativePath = Environment.DIRECTORY_PICTURES + "/Screenshots"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }

            var savedOk = false
            try {
                val resolver = appContext.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        savedOk = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "saveBitmapToGallery failed", t)
            } finally {
                bitmap.recycle()
            }

            if (savedOk) {
                Log.i(TAG, "Saved screenshot $fileName")
                showToast(appContext, successMessage)
            } else {
                showToast(appContext, AegisLocaleManager.localizedResourcesContext(appContext).getString(R.string.shot_failed))
            }
        }
    }

    private fun captureDisplay0ViaScreencap(appContext: Context) {
        ioExecutor.execute {
            val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Screenshots"
            )
            val targetPath = File(dir, "Screenshot_$timestamp.png").absolutePath
            val cmd = "mkdir -p '${dir.absolutePath}' && screencap -p '$targetPath'"
            val result = AynPServerClient.exec(cmd, wait = true)
            val targetFile = File(targetPath)
            val ok = result.isSuccess && targetFile.exists() && targetFile.length() > 0L
            if (ok) {
                try {
                    MediaScannerConnection.scanFile(
                        appContext,
                        arrayOf(targetPath),
                        arrayOf("image/png"),
                        null
                    )
                } catch (_: Throwable) {
                }
                Log.i(TAG, "Saved screencap fallback $targetPath (${targetFile.length()} bytes)")
                showToast(appContext, AegisLocaleManager.localizedResourcesContext(appContext).getString(R.string.shot_saved))
            } else {
                Log.w(TAG, "screencap fallback failed: ${result.exceptionOrNull()?.message}")
                showToast(appContext, AegisLocaleManager.localizedResourcesContext(appContext).getString(R.string.shot_failed))
            }
        }
    }

    private fun showToast(appContext: Context, message: String) {
        mainHandler.post {
            try {
                Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
            } catch (_: Throwable) {
            }
        }
    }
}
