package com.thor.silkoverlay.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicPlayerDiscoveryTest {

    @Test
    fun excludesSystemAndNonMusicPackages() {
        assertTrue(MusicPlayerDiscovery.isExcludedPackage("com.android.bluetooth"))
        assertTrue(MusicPlayerDiscovery.isExcludedPackage("com.brave.browser"))
        assertTrue(MusicPlayerDiscovery.isExcludedPackage("com.google.android.googlequicksearchbox"))
        assertTrue(MusicPlayerDiscovery.isExcludedPackage("com.zhiliaoapp.musically"))
        assertTrue(MusicPlayerDiscovery.isExcludedPackage("com.aegis.overlay"))
        assertTrue(MusicPlayerDiscovery.isExcludedPackage("com.thor.silkoverlay"))
        assertFalse(MusicPlayerDiscovery.isExcludedPackage("dev.lelonio.square"))
        assertFalse(MusicPlayerDiscovery.isExcludedPackage("com.spotify.music"))
        assertFalse(MusicPlayerDiscovery.isExcludedPackage("org.videolan.vlc"))
    }

    @Test
    fun ranksPlayersByPriority() {
        val square = MusicPlayerDiscovery.priorityFor("dev.lelonio.square", isMedia3Library = true)
        val spotify = MusicPlayerDiscovery.priorityFor("com.spotify.music", isMedia3Library = false)
        val poweramp = MusicPlayerDiscovery.priorityFor("com.maxmpz.audioplayer", isMedia3Library = false)
        val genericM3 = MusicPlayerDiscovery.priorityFor("com.example.m3player", isMedia3Library = true)
        val generic = MusicPlayerDiscovery.priorityFor("com.example.player", isMedia3Library = false)

        assertTrue(square > spotify)
        assertTrue(spotify > poweramp)
        assertTrue(poweramp > genericM3)
        assertTrue(genericM3 > generic)
    }

    @Test
    fun resolvePreferred_handlesAutoExplicitAndFallback() {
        val players = listOf(
            DiscoveredMusicPlayer("com.example.player", "Svc", "Generic", false, 40),
            DiscoveredMusicPlayer("com.maxmpz.audioplayer", "Svc", "Poweramp", false, 80),
            DiscoveredMusicPlayer("com.spotify.music", "Svc", "Spotify", false, 90),
            DiscoveredMusicPlayer("dev.lelonio.square", "Svc", "Square", true, 100)
        )

        assertEquals(
            "dev.lelonio.square",
            MusicPlayerDiscovery.resolvePreferred(players, MusicPlayerDiscovery.AUTO_PACKAGE)?.packageName
        )
        assertEquals(
            "com.maxmpz.audioplayer",
            MusicPlayerDiscovery.resolvePreferred(players, "com.maxmpz.audioplayer")?.packageName
        )
        assertEquals(
            "dev.lelonio.square",
            MusicPlayerDiscovery.resolvePreferred(players, "com.uninstalled.app")?.packageName
        )
        assertNull(MusicPlayerDiscovery.resolvePreferred(emptyList(), MusicPlayerDiscovery.AUTO_PACKAGE))
    }
}
