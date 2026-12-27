package com.thor.silkoverlay.cocoon

import java.util.Locale

object DurationFormatter {
    fun formatSession(durationMs: Long): String {
        if (durationMs <= 0L) return "0 s"
        val totalSeconds = durationMs / 1000L
        if (totalSeconds < 60L) {
            return "$totalSeconds s"
        }
        val totalMinutes = totalSeconds / 60L
        if (totalMinutes < 60L) {
            return "$totalMinutes min"
        }
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return String.format(Locale.FRANCE, "%d h %02d min", hours, minutes)
    }

    fun formatTotal(durationMs: Long): String {
        if (durationMs < 60_000L) return "< 1 min"
        val totalMinutes = durationMs / 60_000L
        if (totalMinutes < 60L) {
            return "$totalMinutes min"
        }
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (minutes == 0L) {
            "$hours h"
        } else {
            String.format(Locale.FRANCE, "%d h %02d min", hours, minutes)
        }
    }
}
