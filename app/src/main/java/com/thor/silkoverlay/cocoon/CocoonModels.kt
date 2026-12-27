package com.thor.silkoverlay.cocoon

import java.io.File

data class CocoonLaunchRecord(
    val timestampMs: Long,
    val gameTitle: String,
    val romFileName: String?,
    val romStem: String?,
    val platformSlug: String?,
    val playerName: String?,
    val playerPackage: String?,
    val gameKey: String,
    val romUri: String? = null,
    val resolvedFilePath: String? = null,
    val intentAction: String? = null,
    val intentDataUri: String? = null,
    val intentComponent: String? = null,
    val intentExtrasKeys: List<String> = emptyList()
)

data class CocoonMediaPaths(
    val heroFile: File? = null,
    val logoFile: File? = null,
    val iconFile: File? = null,
    val matchedPlatform: String? = null
)

data class GameOverlayMetadata(
    val gameKey: String,
    val title: String,
    val subtitle: String,
    val platformBadge: String,
    val isLiveGame: Boolean,
    val isLastPlayedPreview: Boolean,
    val media: CocoonMediaPaths,
    val currentSessionMs: Long,
    val totalPlaytimeMs: Long
)

object CocoonPlatformNames {
    fun normalizeSlug(raw: String?): String? {
        val clean = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when (clean) {
            "3ds" -> "n3ds"
            "steam" -> "windows"
            "vita" -> "psvita"
            "gamecube" -> "gc"
            else -> clean
        }
    }

    fun prettyName(slug: String?): String {
        return when (normalizeSlug(slug)) {
            "ps2" -> "PlayStation 2"
            "gc" -> "GameCube"
            "n3ds" -> "Nintendo 3DS"
            "switch" -> "Nintendo Switch"
            "wii" -> "Nintendo Wii"
            "psvita" -> "PS Vita"
            "xbox360" -> "Xbox 360"
            "windows" -> "PC / Steam"
            "android_app", "android" -> "Android"
            "shortcut" -> "Raccourci"
            "psp" -> "PSP"
            "nds" -> "Nintendo DS"
            "gba" -> "Game Boy Advance"
            "snes" -> "Super Nintendo"
            "n64" -> "Nintendo 64"
            null -> "App"
            else -> slug!!.uppercase()
        }
    }
}
