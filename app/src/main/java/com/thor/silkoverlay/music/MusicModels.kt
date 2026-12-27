package com.thor.silkoverlay.music

enum class MusicConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    NOT_INSTALLED,
    ERROR
}

enum class MusicRepeatMode {
    OFF,
    ALL,
    ONE
}

data class MusicBrowseItem(
    val mediaId: String,
    val title: String,
    val subtitle: String,
    val isBrowsable: Boolean,
    val isPlayable: Boolean,
    val artworkUri: String? = null,
    val mediaType: Int = 0
)

data class MusicBrowseBreadcrumb(
    val mediaId: String,
    val title: String
)

data class MusicPlaybackState(
    val connectionState: MusicConnectionState = MusicConnectionState.DISCONNECTED,
    val sourceLabel: String = "Square",
    val sourcePackage: String? = null,
    val isUsingSystemSession: Boolean = false,
    val isSquareInstalled: Boolean = false,
    val hasActiveTrack: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkKey: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: MusicRepeatMode = MusicRepeatMode.OFF,
    val upNextTitle: String? = null,
    val upNextArtist: String? = null,
    val canSkipPrevious: Boolean = false,
    val canSkipNext: Boolean = false,
    val canSeek: Boolean = false,
    val queueSize: Int = 0,
    val queueIndex: Int = -1,
    val libraryRootId: String? = null,
    val breadcrumbs: List<MusicBrowseBreadcrumb> = emptyList(),
    val browseItems: List<MusicBrowseItem> = emptyList(),
    val isLoadingBrowse: Boolean = false,
    val browseError: String? = null,
    val usingQueueFallback: Boolean = false
)

object MusicFormatters {
    fun formatTrackTime(ms: Long): String {
        val safeSec = (ms.coerceAtLeast(0L) / 1000L)
        val hours = safeSec / 3600L
        val minutes = (safeSec % 3600L) / 60L
        val seconds = safeSec % 60L
        return if (hours > 0L) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
    }

    fun progressFraction(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 0f
        return (positionMs.coerceIn(0L, durationMs).toFloat() / durationMs.toFloat())
            .coerceIn(0f, 1f)
    }

    fun seekPositionForStep(positionMs: Long, durationMs: Long, deltaMs: Long): Long {
        if (durationMs <= 0L) return 0L
        return (positionMs + deltaMs).coerceIn(0L, durationMs)
    }

    fun fallbackSubtitleForType(
        mediaType: Int?,
        isBrowsable: Boolean,
        isFrench: Boolean = true
    ): String = when (mediaType) {
        13 -> "Playlist"          // MediaMetadata.MEDIA_TYPE_PLAYLIST
        24 -> "Playlists"         // MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
        1, 21 -> "Album"          // MEDIA_TYPE_ALBUM / MEDIA_TYPE_FOLDER_ALBUMS
        2, 22 -> if (isFrench) "Artiste" else "Artist" // MEDIA_TYPE_ARTIST / MEDIA_TYPE_FOLDER_ARTISTS
        20 -> if (isFrench) "Récents" else "Recent"    // MEDIA_TYPE_FOLDER_MIXED
        else -> if (isBrowsable) (if (isFrench) "Dossier" else "Folder") else (if (isFrench) "Musique" else "Music")
    }
}
