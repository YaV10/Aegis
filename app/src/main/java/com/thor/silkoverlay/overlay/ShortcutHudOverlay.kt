package com.thor.silkoverlay.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Lightweight, non-focusable, non-touchable Cocoon floating pill on Display 0 displayed
 * briefly when a global in-game shortcut executes without opening the full overlay.
 */
class ShortcutHudOverlay(private val appContext: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var rootPill: LinearLayout? = null
    private var titleView: TextView? = null
    private var progressBar: ProgressBar? = null
    private var percentView: TextView? = null

    private val autoHideRunnable = Runnable { hideImmediate() }

    fun showSlider(
        overlayContext: Context,
        useAccessibilityType: Boolean,
        title: String,
        percent: Int,
        accentColor: Int
    ) {
        val clamped = percent.coerceIn(0, 100)
        mainHandler.post {
            val view = ensurePill(overlayContext, useAccessibilityType, accentColor) ?: return@post
            titleView?.text = title
            progressBar?.visibility = View.VISIBLE
            progressBar?.progress = clamped
            updateProgressTint(accentColor)
            percentView?.visibility = View.VISIBLE
            percentView?.text = "$clamped%"
            view.visibility = View.VISIBLE
            scheduleHide()
        }
    }

    fun showMessage(
        overlayContext: Context,
        useAccessibilityType: Boolean,
        title: String,
        accentColor: Int
    ) {
        mainHandler.post {
            val view = ensurePill(overlayContext, useAccessibilityType, accentColor) ?: return@post
            titleView?.text = title
            progressBar?.visibility = View.GONE
            percentView?.visibility = View.GONE
            view.visibility = View.VISIBLE
            scheduleHide()
        }
    }

    fun hideImmediate() {
        mainHandler.removeCallbacks(autoHideRunnable)
        val v = rootPill
        val wm = windowManager
        rootPill = null
        windowManager = null
        titleView = null
        progressBar = null
        percentView = null
        if (v != null && wm != null) {
            try {
                wm.removeViewImmediate(v)
            } catch (_: Throwable) {
            }
        }
    }

    private fun scheduleHide() {
        mainHandler.removeCallbacks(autoHideRunnable)
        mainHandler.postDelayed(autoHideRunnable, AUTO_HIDE_MS)
    }

    private fun ensurePill(
        overlayContext: Context,
        useAccessibilityType: Boolean,
        accentColor: Int
    ): LinearLayout? {
        rootPill?.let { existing ->
            (existing.background as? GradientDrawable)?.setStroke(dp(1), Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
            return existing
        }

        val type = when {
            useAccessibilityType -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            Settings.canDrawOverlays(appContext) -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else -> return null
        }

        val displayManager = appContext.getSystemService(DisplayManager::class.java)
        val topDisplay = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val ctx = if (topDisplay != null && !useAccessibilityType) {
            overlayContext.createDisplayContext(topDisplay)
        } else {
            overlayContext
        }
        val wm = ctx.getSystemService(WindowManager::class.java) ?: return null

        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(9), dp(16), dp(9))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.argb(226, 20, 22, 28))
                setStroke(
                    dp(1),
                    Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                )
            }
            elevation = dp(12).toFloat()
        }

        val label = TextView(ctx).apply {
            setTextColor(Color.parseColor("#FAFAFA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
        }
        pill.addView(label)

        val pb = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            layoutParams = LinearLayout.LayoutParams(dp(120), dp(7)).apply {
                leftMargin = dp(12)
                rightMargin = dp(10)
            }
            visibility = View.GONE
        }
        pill.addView(pb)

        val pct = TextView(ctx).apply {
            setTextColor(Color.parseColor("#E6E8EE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
            visibility = View.GONE
        }
        pill.addView(pct)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(24)
            title = "SilkShortcutHud"
        }

        return try {
            wm.addView(pill, lp)
            windowManager = wm
            rootPill = pill
            titleView = label
            progressBar = pb
            percentView = pct
            pill
        } catch (_: Throwable) {
            null
        }
    }

    private fun updateProgressTint(accentColor: Int) {
        val pb = progressBar ?: return
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(Color.argb(72, 255, 255, 255))
        }
        val fg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(accentColor)
        }
        val clip = ClipDrawable(fg, Gravity.START, ClipDrawable.HORIZONTAL)
        pb.progressDrawable = LayerDrawable(arrayOf(bg, clip)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            appContext.resources.displayMetrics
        ).toInt()

    companion object {
        private const val AUTO_HIDE_MS = 1_150L
    }
}
