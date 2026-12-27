package com.thor.silkoverlay.music

/**
 * Pure 2D controller navigation helper for the Music tab:
 * - Section 0 (Transport): [0] Shuffle | [1] Prev | [2] Play/Pause | [3] Next | [4] Repeat | [5] Open Square
 * - Section 1 (Seek Bar): interactive progress bar (◀ -10s / ▶ +10s)
 * - Section 2 (Library Grid): scrollable grid of Square browse items / queue fallback
 */
object MusicTabNav {
    const val SECTION_TRANSPORT = 0
    const val SECTION_SEEK = 1
    const val SECTION_LIBRARY = 2

    const val TRANSPORT_SHUFFLE = 0
    const val TRANSPORT_PREV = 1
    const val TRANSPORT_PLAY_PAUSE = 2
    const val TRANSPORT_NEXT = 3
    const val TRANSPORT_REPEAT = 4
    const val TRANSPORT_OPEN_SQUARE = 5
    const val TRANSPORT_COUNT = 6

    data class NavResult(
        val section: Int,
        val transportIndex: Int,
        val browseIndex: Int,
        val lastTransportIndex: Int,
        val focusTabBar: Boolean = false
    )

    fun move(
        section: Int,
        transportIdx: Int,
        browseIdx: Int,
        lastTransportIdx: Int,
        browseCount: Int,
        gridCols: Int,
        hasSeekBar: Boolean,
        dx: Int,
        dy: Int
    ): NavResult {
        val safeCols = gridCols.coerceAtLeast(1)
        val safeTransport = transportIdx.coerceIn(0, TRANSPORT_COUNT - 1)
        val safeLastTransport = lastTransportIdx.coerceIn(0, TRANSPORT_COUNT - 1)
        val safeBrowse = if (browseCount > 0) browseIdx.coerceIn(0, browseCount - 1) else 0
        val safeSection = when (section) {
            SECTION_SEEK -> if (hasSeekBar) SECTION_SEEK else SECTION_TRANSPORT
            SECTION_LIBRARY -> if (browseCount > 0) SECTION_LIBRARY else if (hasSeekBar) SECTION_SEEK else SECTION_TRANSPORT
            else -> SECTION_TRANSPORT
        }

        if (safeSection == SECTION_TRANSPORT) {
            if (dx != 0) {
                val next = (safeTransport + dx).coerceIn(0, TRANSPORT_COUNT - 1)
                return NavResult(SECTION_TRANSPORT, next, safeBrowse, next)
            }
            if (dy < 0) {
                return NavResult(
                    section = SECTION_TRANSPORT,
                    transportIndex = safeTransport,
                    browseIndex = safeBrowse,
                    lastTransportIndex = safeTransport,
                    focusTabBar = true
                )
            }
            if (dy > 0) {
                return when {
                    hasSeekBar -> NavResult(SECTION_SEEK, safeTransport, safeBrowse, safeTransport)
                    browseCount > 0 -> NavResult(SECTION_LIBRARY, safeTransport, safeBrowse, safeTransport)
                    else -> NavResult(SECTION_TRANSPORT, safeTransport, safeBrowse, safeTransport)
                }
            }
            return NavResult(SECTION_TRANSPORT, safeTransport, safeBrowse, safeTransport)
        }

        if (safeSection == SECTION_SEEK) {
            if (dy < 0) {
                return NavResult(SECTION_TRANSPORT, safeLastTransport, safeBrowse, safeLastTransport)
            }
            if (dy > 0) {
                return if (browseCount > 0) {
                    NavResult(SECTION_LIBRARY, safeTransport, safeBrowse, safeLastTransport)
                } else {
                    NavResult(SECTION_SEEK, safeTransport, safeBrowse, safeLastTransport)
                }
            }
            return NavResult(SECTION_SEEK, safeTransport, safeBrowse, safeLastTransport)
        }

        // SECTION_LIBRARY
        if (dx != 0) {
            val next = (safeBrowse + dx).coerceIn(0, browseCount - 1)
            return NavResult(SECTION_LIBRARY, safeTransport, next, safeLastTransport)
        }
        if (dy < 0) {
            return if (safeBrowse < safeCols) {
                val targetSection = if (hasSeekBar) SECTION_SEEK else SECTION_TRANSPORT
                val targetTransport = if (targetSection == SECTION_TRANSPORT) safeLastTransport else safeTransport
                NavResult(targetSection, targetTransport, safeBrowse, safeLastTransport)
            } else {
                NavResult(SECTION_LIBRARY, safeTransport, (safeBrowse - safeCols).coerceAtLeast(0), safeLastTransport)
            }
        }
        if (dy > 0) {
            val next = safeBrowse + safeCols
            return if (next < browseCount) {
                NavResult(SECTION_LIBRARY, safeTransport, next, safeLastTransport)
            } else {
                NavResult(SECTION_LIBRARY, safeTransport, safeBrowse, safeLastTransport)
            }
        }
        return NavResult(SECTION_LIBRARY, safeTransport, safeBrowse, safeLastTransport)
    }
}
