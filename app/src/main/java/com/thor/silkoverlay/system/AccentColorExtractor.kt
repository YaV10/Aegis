package com.thor.silkoverlay.system

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.PI
import kotlin.math.atan2

data class DynamicAccentColors(
    val startArgb: Int,
    val endArgb: Int,
    val onAccentArgb: Int
)

/**
 * Pure Kotlin color extractor that analyzes an ARGB pixel buffer and builds
 * a vibrant, readable Cocoon 3.0 vertical accent gradient.
 */
object AccentColorExtractor {
    private const val HUE_BINS = 24
    private const val DEGREES_PER_BIN = 360f / HUE_BINS
    private const val MONOCHROME_START_ARGB = 0xFFB4BECC.toInt()
    private const val MONOCHROME_END_ARGB = 0xFF636E7E.toInt()
    private const val DARK_TEXT_ARGB = 0xFF101A1C.toInt()
    private const val LIGHT_TEXT_ARGB = 0xFFFAFAFA.toInt()

    fun monochromeFallback(): DynamicAccentColors = DynamicAccentColors(
        startArgb = MONOCHROME_START_ARGB,
        endArgb = MONOCHROME_END_ARGB,
        onAccentArgb = chooseOnAccentArgb(MONOCHROME_START_ARGB, MONOCHROME_END_ARGB)
    )

    fun extractFromArgbPixels(
        pixels: IntArray,
        width: Int,
        height: Int
    ): DynamicAccentColors {
        if (pixels.isEmpty() || width <= 0 || height <= 0) {
            return monochromeFallback()
        }

        val binWeights = FloatArray(HUE_BINS)
        val binSin = FloatArray(HUE_BINS)
        val binCos = FloatArray(HUE_BINS)
        val binSatSum = FloatArray(HUE_BINS)
        var totalWeight = 0f

        val thirdXStart = width / 3
        val thirdXEnd = (width * 2) / 3
        val thirdYStart = height / 3
        val thirdYEnd = (height * 2) / 3

        val totalPixels = min(pixels.size, width * height)
        for (idx in 0 until totalPixels) {
            val argb = pixels[idx]
            val alpha = (argb ushr 24) and 0xFF
            if (alpha < 128) continue

            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f

            val (hue, sat, light) = rgbToHsl(r, g, b)
            if (light < 0.12f || light > 0.90f || sat < 0.16f) continue

            val x = idx % width
            val y = idx / width
            val centerBias = if (x in thirdXStart..thirdXEnd && y in thirdYStart..thirdYEnd) 1.3f else 1.0f
            val lightScore = (1f - abs(light - 0.52f) * 1.35f).coerceAtLeast(0.15f)
            val vibrancy = sat * sat * lightScore * centerBias

            val bin = ((hue / DEGREES_PER_BIN).toInt() % HUE_BINS + HUE_BINS) % HUE_BINS
            val rad = hue * (PI / 180.0)
            binWeights[bin] += vibrancy
            binSin[bin] += (sin(rad) * vibrancy).toFloat()
            binCos[bin] += (cos(rad) * vibrancy).toFloat()
            binSatSum[bin] += sat * vibrancy
            totalWeight += vibrancy
        }

        if (totalWeight < 0.25f) {
            return monochromeFallback()
        }

        // Smooth circularly across adjacent bins to find the dominant hue cluster
        var winningBin = 0
        var bestSmoothed = -1f
        for (i in 0 until HUE_BINS) {
            val prev = (i - 1 + HUE_BINS) % HUE_BINS
            val next = (i + 1) % HUE_BINS
            val smoothed = binWeights[prev] * 0.25f + binWeights[i] + binWeights[next] * 0.25f
            if (smoothed > bestSmoothed) {
                bestSmoothed = smoothed
                winningBin = i
            }
        }

        var sumSin = 0f
        var sumCos = 0f
        var sumSat = 0f
        var clusterWeight = 0f
        for (offset in -1..1) {
            val idx = (winningBin + offset + HUE_BINS) % HUE_BINS
            sumSin += binSin[idx]
            sumCos += binCos[idx]
            sumSat += binSatSum[idx]
            clusterWeight += binWeights[idx]
        }

        if (clusterWeight <= 0.0001f) {
            return monochromeFallback()
        }

        var winHue = (atan2(sumSin.toDouble(), sumCos.toDouble()) * (180.0 / PI)).toFloat()
        if (winHue < 0f) winHue += 360f
        val winSat = (sumSat / clusterWeight).coerceIn(0f, 1f)

        return buildCocoonGradient(winHue, winSat)
    }

    fun fromSeedArgb(seedArgb: Int): DynamicAccentColors {
        val r = ((seedArgb ushr 16) and 0xFF) / 255f
        val g = ((seedArgb ushr 8) and 0xFF) / 255f
        val b = (seedArgb and 0xFF) / 255f
        val (hue, sat, _) = rgbToHsl(r, g, b)
        return if (sat < 0.14f) {
            monochromeFallback()
        } else {
            buildCocoonGradient(hue, sat)
        }
    }

    fun chooseOnAccentArgb(startArgb: Int, endArgb: Int): Int {
        val midR = (((startArgb ushr 16) and 0xFF) + ((endArgb ushr 16) and 0xFF)) / 510f
        val midG = (((startArgb ushr 8) and 0xFF) + ((endArgb ushr 8) and 0xFF)) / 510f
        val midB = ((startArgb and 0xFF) + (endArgb and 0xFF)) / 510f
        val luminance = relativeLuminance(midR, midG, midB)
        return if (luminance > 0.36f) DARK_TEXT_ARGB else LIGHT_TEXT_ARGB
    }

    private fun buildCocoonGradient(winHue: Float, winSat: Float): DynamicAccentColors {
        val startHue = (winHue - 6f + 360f) % 360f
        val endHue = (winHue + 6f) % 360f
        val startArgb = hslToArgb(
            hue = startHue,
            sat = (winSat * 0.85f).coerceIn(0.55f, 0.86f),
            light = 0.75f
        )
        val endArgb = hslToArgb(
            hue = endHue,
            sat = (winSat * 1.05f).coerceIn(0.68f, 0.94f),
            light = 0.50f
        )
        return DynamicAccentColors(
            startArgb = startArgb,
            endArgb = endArgb,
            onAccentArgb = chooseOnAccentArgb(startArgb, endArgb)
        )
    }

    /**
     * Builds a rich glossy 2-tone gradient faithfully anchored on a user-chosen HSB/Hex color.
     */
    fun fromCustomArgb(argb: Int): DynamicAccentColors {
        val (h, s, b) = argbToHsb(argb)
        val endArgb = hsbToArgb(h, s, b)
        val startArgb = if (s < 0.08f) {
            hsbToArgb(h, s, (b + 0.16f).coerceIn(0.20f, 0.98f))
        } else {
            hsbToArgb(
                hue = (h - 8f + 360f) % 360f,
                sat = (s * 0.78f).coerceIn(0.05f, 0.95f),
                brightness = (b + 0.18f).coerceIn(0.28f, 1.0f)
            )
        }
        return DynamicAccentColors(
            startArgb = startArgb,
            endArgb = endArgb,
            onAccentArgb = chooseOnAccentArgb(startArgb, endArgb)
        )
    }

    fun parseHexColor(raw: String): Int? {
        val cleaned = raw.trim().removePrefix("#").uppercase()
        if (cleaned.length != 6 || !cleaned.all { it in '0'..'9' || it in 'A'..'F' }) return null
        val rgb = cleaned.toIntOrNull(16) ?: return null
        return (0xFF shl 24) or rgb
    }

    fun formatHexColor(argb: Int): String =
        String.format("#%06X", argb and 0xFFFFFF)

    fun argbToHsb(argb: Int): Triple<Float, Float, Float> {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val brightness = maxC
        val sat = if (maxC <= 0.00001f) 0f else (delta / maxC).coerceIn(0f, 1f)
        if (delta <= 0.00001f) return Triple(0f, 0f, brightness)
        var hue = when (maxC) {
            r -> ((g - b) / delta) + (if (g < b) 6f else 0f)
            g -> ((b - r) / delta) + 2f
            else -> ((r - g) / delta) + 4f
        }
        hue = (hue * 60f) % 360f
        if (hue < 0f) hue += 360f
        return Triple(hue, sat, brightness)
    }

    fun hsbToArgb(hue: Float, sat: Float, brightness: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = sat.coerceIn(0f, 1f)
        val v = brightness.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    internal fun rgbToHsl(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val light = (maxC + minC) / 2f

        if (delta <= 0.00001f) {
            return Triple(0f, 0f, light)
        }

        val sat = if (light > 0.5f) {
            delta / (2f - maxC - minC)
        } else {
            delta / (maxC + minC)
        }.coerceIn(0f, 1f)

        var hue = when (maxC) {
            r -> ((g - b) / delta) + (if (g < b) 6f else 0f)
            g -> ((b - r) / delta) + 2f
            else -> ((r - g) / delta) + 4f
        }
        hue = (hue * 60f) % 360f
        if (hue < 0f) hue += 360f

        return Triple(hue, sat, light)
    }

    internal fun hslToArgb(hue: Float, sat: Float, light: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = sat.coerceIn(0f, 1f)
        val l = light.coerceIn(0f, 1f)

        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f

        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun relativeLuminance(r: Float, g: Float, b: Float): Float {
        fun linearize(c: Float): Float =
            if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        return 0.2126f * linearize(r) + 0.7152f * linearize(g) + 0.0722f * linearize(b)
    }
}
