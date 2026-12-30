package com.thor.silkoverlay.music

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log

data class DiscoveredMusicPlayer(
    val packageName: String,
    val serviceClassName: String,
    val label: String,
    val isMedia3Library: Boolean,
    val priority: Int
)

/**
 * Discovers installed music apps exposing AndroidX Media3 `MediaLibraryService`
 * or standard Android `MediaBrowserService`, filtering out non-music system services
 * (Bluetooth AVRCP, browsers, voice assistants, social feeds).
 */
object MusicPlayerDiscovery {
    private const val TAG = "MusicPlayerDiscovery"
    const val AUTO_PACKAGE = "auto"

    private const val ACTION_MEDIA3_LIBRARY = "androidx.media3.session.MediaLibraryService"
    private const val ACTION_MEDIA_BROWSER = "android.media.browse.MediaBrowserService"

    private val EXCLUDED_PACKAGES = setOf(
        "com.android.bluetooth",
        "com.google.android.googlequicksearchbox",
        "com.brave.browser",
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "ai.perplexity.app.android",
        "com.android.systemui",
        "com.aegis.overlay",
        "com.thor.silkoverlay"
    )

    private val STREAMING_PRIORITY_PACKAGES = setOf(
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.apple.android.music",
        "com.aspiro.tidal",
        "deezer.android.app",
        "com.amazon.mp3"
    )

    private val DEDICATED_PLAYER_PACKAGES = setOf(
        "com.maxmpz.audioplayer", // Poweramp
        "app.symfonik.music.player", // Symfonium
        "in.krosbits.musicolet", // Musicolet
        "tv.plex.labs.plexamp", // Plexamp
        "org.videolan.vlc", // VLC
        "com.soundcloud.android", // SoundCloud
        "com.dd3boh.outertune", // OuterTune
        "com.metrolist.music", // Metrolist
        "com.maxrave.simpmusic", // SimpMusic
        "org.oxycblt.auxio" // Auxio
    )

    private val CLOSED_BROWSE_PACKAGES = setOf(
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.apple.android.music",
        "com.aspiro.tidal",
        "deezer.android.app",
        "com.amazon.mp3",
        "com.soundcloud.android"
    )

    private val OPEN_LIBRARY_PACKAGES = setOf(
        SquareMusicController.SQUARE_PACKAGE,
        "com.maxmpz.audioplayer", // Poweramp
        "app.symfonik.music.player", // Symfonium
        "in.krosbits.musicolet", // Musicolet
        "tv.plex.labs.plexamp", // Plexamp
        "org.videolan.vlc", // VLC
        "com.dd3boh.outertune", // OuterTune
        "com.metrolist.music", // Metrolist
        "com.maxrave.simpmusic", // SimpMusic
        "org.oxycblt.auxio" // Auxio
    )

    fun isExcludedPackage(packageName: String): Boolean =
        packageName.isBlank() || packageName in EXCLUDED_PACKAGES

    fun supportsThirdPartyBrowse(player: DiscoveredMusicPlayer): Boolean {
        if (player.packageName in CLOSED_BROWSE_PACKAGES) return false
        return player.packageName in OPEN_LIBRARY_PACKAGES || player.isMedia3Library
    }

    fun priorityFor(packageName: String, isMedia3Library: Boolean): Int = when {
        packageName == SquareMusicController.SQUARE_PACKAGE -> 100
        packageName in STREAMING_PRIORITY_PACKAGES -> 90
        packageName in DEDICATED_PLAYER_PACKAGES -> 80
        isMedia3Library -> 60
        else -> 40
    }

    fun resolvePreferred(
        players: List<DiscoveredMusicPlayer>,
        preferredPackage: String
    ): DiscoveredMusicPlayer? {
        if (players.isEmpty()) return null
        if (preferredPackage.isNotBlank() && preferredPackage != AUTO_PACKAGE) {
            players.firstOrNull { it.packageName == preferredPackage }?.let { return it }
        }
        return players.maxWithOrNull(
            compareBy<DiscoveredMusicPlayer> { it.priority }
                .thenByDescending { it.isMedia3Library }
        )
    }

    fun discover(context: Context): List<DiscoveredMusicPlayer> {
        val pm = context.packageManager
        val byPkg = LinkedHashMap<String, DiscoveredMusicPlayer>()

        fun scan(action: String, isMedia3: Boolean) {
            val services = try {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(Intent(action), PackageManager.MATCH_ALL)
            } catch (_: Throwable) {
                emptyList()
            }
            for (ri in services) {
                val si = ri.serviceInfo ?: continue
                val pkg = si.packageName ?: continue
                if (isExcludedPackage(pkg)) continue
                val existing = byPkg[pkg]
                if (existing != null && (existing.isMedia3Library || !isMedia3)) continue
                val label = try {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(appInfo).toString().ifBlank { pkg }
                } catch (_: Throwable) {
                    pkg
                }
                byPkg[pkg] = DiscoveredMusicPlayer(
                    packageName = pkg,
                    serviceClassName = si.name,
                    label = label,
                    isMedia3Library = isMedia3,
                    priority = priorityFor(pkg, isMedia3)
                )
            }
        }

        scan(ACTION_MEDIA3_LIBRARY, isMedia3 = true)
        scan(ACTION_MEDIA_BROWSER, isMedia3 = false)

        val sorted = byPkg.values.sortedWith(
            compareByDescending<DiscoveredMusicPlayer> { it.priority }
                .thenBy { it.label.lowercase() }
        )
        Log.i(
            TAG,
            "Discovered ${sorted.size} music player(s): " +
                sorted.joinToString { "${it.packageName}(m3=${it.isMedia3Library},p=${it.priority})" }
        )
        return sorted
    }
}
