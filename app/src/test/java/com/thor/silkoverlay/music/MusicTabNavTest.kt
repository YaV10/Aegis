package com.thor.silkoverlay.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicTabNavTest {

    @Test
    fun formatTrackTime_formatsMinutesHoursAndClampsNegative() {
        assertEquals("0:00", MusicFormatters.formatTrackTime(0L))
        assertEquals("0:00", MusicFormatters.formatTrackTime(-5000L))
        assertEquals("0:59", MusicFormatters.formatTrackTime(59_000L))
        assertEquals("1:05", MusicFormatters.formatTrackTime(65_000L))
        assertEquals("1:01:01", MusicFormatters.formatTrackTime(3_661_000L))
    }

    @Test
    fun progressFraction_andSeekPositionForStep_clampSafely() {
        assertEquals(0f, MusicFormatters.progressFraction(500L, 0L), 0.0001f)
        assertEquals(0.5f, MusicFormatters.progressFraction(50_000L, 100_000L), 0.0001f)
        assertEquals(1f, MusicFormatters.progressFraction(150_000L, 100_000L), 0.0001f)
        assertEquals(0L, MusicFormatters.seekPositionForStep(5_000L, 100_000L, -10_000L))
        assertEquals(100_000L, MusicFormatters.seekPositionForStep(95_000L, 100_000L, 10_000L))
        assertEquals(40_000L, MusicFormatters.seekPositionForStep(30_000L, 100_000L, 10_000L))
    }

    @Test
    fun transportNavigation_horizontalAndFocusTabBar() {
        val left = MusicTabNav.move(
            section = MusicTabNav.SECTION_TRANSPORT,
            transportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseIdx = 0,
            lastTransportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseCount = 6,
            gridCols = 2,
            hasSeekBar = true,
            dx = -1,
            dy = 0
        )
        assertEquals(MusicTabNav.SECTION_TRANSPORT, left.section)
        assertEquals(MusicTabNav.TRANSPORT_PREV, left.transportIndex)
        assertEquals(MusicTabNav.TRANSPORT_PREV, left.lastTransportIndex)
        assertFalse(left.focusTabBar)

        val up = MusicTabNav.move(
            section = MusicTabNav.SECTION_TRANSPORT,
            transportIdx = MusicTabNav.TRANSPORT_SHUFFLE,
            browseIdx = 0,
            lastTransportIdx = MusicTabNav.TRANSPORT_SHUFFLE,
            browseCount = 6,
            gridCols = 2,
            hasSeekBar = true,
            dx = 0,
            dy = -1
        )
        assertTrue(up.focusTabBar)
    }

    @Test
    fun verticalFlow_withAndWithoutSeekBar() {
        val toSeek = MusicTabNav.move(
            section = MusicTabNav.SECTION_TRANSPORT,
            transportIdx = MusicTabNav.TRANSPORT_NEXT,
            browseIdx = 0,
            lastTransportIdx = MusicTabNav.TRANSPORT_NEXT,
            browseCount = 6,
            gridCols = 2,
            hasSeekBar = true,
            dx = 0,
            dy = 1
        )
        assertEquals(MusicTabNav.SECTION_SEEK, toSeek.section)

        val backToTransport = MusicTabNav.move(
            section = MusicTabNav.SECTION_SEEK,
            transportIdx = MusicTabNav.TRANSPORT_NEXT,
            browseIdx = 0,
            lastTransportIdx = MusicTabNav.TRANSPORT_NEXT,
            browseCount = 6,
            gridCols = 2,
            hasSeekBar = true,
            dx = 0,
            dy = -1
        )
        assertEquals(MusicTabNav.SECTION_TRANSPORT, backToTransport.section)
        assertEquals(MusicTabNav.TRANSPORT_NEXT, backToTransport.transportIndex)

        val skipSeekToLibrary = MusicTabNav.move(
            section = MusicTabNav.SECTION_TRANSPORT,
            transportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseIdx = 0,
            lastTransportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseCount = 6,
            gridCols = 3,
            hasSeekBar = false,
            dx = 0,
            dy = 1
        )
        assertEquals(MusicTabNav.SECTION_LIBRARY, skipSeekToLibrary.section)
    }

    @Test
    fun libraryGrid_2colAnd3colNavigation() {
        val down2 = MusicTabNav.move(
            section = MusicTabNav.SECTION_LIBRARY,
            transportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseIdx = 1,
            lastTransportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseCount = 5,
            gridCols = 2,
            hasSeekBar = true,
            dx = 0,
            dy = 1
        )
        assertEquals(3, down2.browseIndex)

        val upFromTopRow3Col = MusicTabNav.move(
            section = MusicTabNav.SECTION_LIBRARY,
            transportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseIdx = 2,
            lastTransportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseCount = 8,
            gridCols = 3,
            hasSeekBar = true,
            dx = 0,
            dy = -1
        )
        assertEquals(MusicTabNav.SECTION_SEEK, upFromTopRow3Col.section)

        val upFromRow2 = MusicTabNav.move(
            section = MusicTabNav.SECTION_LIBRARY,
            transportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseIdx = 4,
            lastTransportIdx = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            browseCount = 8,
            gridCols = 3,
            hasSeekBar = true,
            dx = 0,
            dy = -1
        )
        assertEquals(MusicTabNav.SECTION_LIBRARY, upFromRow2.section)
        assertEquals(1, upFromRow2.browseIndex)
    }

    @Test
    fun fallbackSubtitleForType_mapsCommonMediaTypes() {
        assertEquals("Playlist", MusicFormatters.fallbackSubtitleForType(13, true))
        assertEquals("Playlists", MusicFormatters.fallbackSubtitleForType(24, true))
        assertEquals("Album", MusicFormatters.fallbackSubtitleForType(1, true))
        assertEquals("Artiste", MusicFormatters.fallbackSubtitleForType(2, true))
        assertEquals("Récents", MusicFormatters.fallbackSubtitleForType(20, true))
        assertEquals("Dossier", MusicFormatters.fallbackSubtitleForType(99, true))
        assertEquals("Musique", MusicFormatters.fallbackSubtitleForType(null, false, isFrench = true))
        assertEquals("Music", MusicFormatters.fallbackSubtitleForType(null, false, isFrench = false))
    }
}
