package com.thor.silkoverlay.cocoon

import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Pure Kotlin parser for /sdcard/Cocoon/launch_debug.log.
 * Extracts game titles, ROM filenames, platform folders, emulator names/packages,
 * and launch timestamps so Silk Overlay knows the exact game running inside an emulator.
 */
object CocoonLaunchLogParser {
    private val TIMESTAMP_REGEX = Regex("""^\[(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3})]""")
    private val LAUNCH_HEADER_REGEX = Regex("""Launch:\s*(.+?)\s*═*\s*$""")
    private val GAME_LINE_REGEX = Regex("""\[INFO]\s*Game:\s*(.+?)(?:\s*\|\s*File:\s*(.+))?$""")
    private val PLAYER_LINE_REGEX = Regex("""\[INFO]\s*Player:\s*(.+)\s+\(([a-zA-Z0-9_.]+)(?:/[^)]*)?\)\s*$""")
    private val RESOLVED_FILE_REGEX = Regex("""\[INFO]\s*Resolved file:\s*(.+?)(?:\s*\(exists=.*)?$""")
    private val FILE_PATH_REGEX = Regex("""\[INFO]\s*\{file\.path\}\s*(?:→|->)\s*(.+)$""")
    private val FILE_URI_REGEX = Regex("""\[INFO]\s*\{file\.uri\}\s*(?:→|->)\s*(\S+)""")
    private val ROM_URI_REGEX = Regex("""\[INFO]\s*ROM URI:\s*(\S+)""")
    private val INTENT_LINE_REGEX = Regex("""\[INFO]\s*Intent:\s*action=([^,]+),\s*data=([^,]+),\s*component=ComponentInfo\{([^\}]+)\}""")
    private val INTENT_EXTRAS_REGEX = Regex("""\[INFO]\s*Intent extras:\s*(.+)$""")

    private val PLATFORM_FROM_PATH_REGEX = Regex("""(?i)/ROMs[^/]*/([^/]+)/""")
    private val PLATFORM_FROM_ENCODED_URI_REGEX = Regex("""(?i)%2FROMs[^%]*%2F([^%/]+)%2F""")

    fun parseLines(lines: Sequence<String>): List<CocoonLaunchRecord> {
        val records = mutableListOf<CocoonLaunchRecord>()
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

        var currentTimestampMs: Long? = null
        var currentTitle: String? = null
        var currentRomFile: String? = null
        var currentPlatform: String? = null
        var currentPlayerName: String? = null
        var currentPlayerPkg: String? = null
        var currentRomUri: String? = null
        var currentResolvedPath: String? = null
        var currentIntentAction: String? = null
        var currentIntentData: String? = null
        var currentIntentCmp: String? = null
        var currentExtrasKeys: List<String> = emptyList()

        fun flushCurrent() {
            val ts = currentTimestampMs ?: return
            val title = currentTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return
            val romFile = currentRomFile?.trim()?.takeIf { it.isNotEmpty() }
            val romStem = romFile?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotEmpty() }
            val platform = CocoonPlatformNames.normalizeSlug(currentPlatform)
            val keyBase = (romStem ?: title).lowercase(Locale.ROOT)
            val gameKey = "${platform ?: currentPlayerPkg ?: "app"}:$keyBase"

            records.add(
                CocoonLaunchRecord(
                    timestampMs = ts,
                    gameTitle = title,
                    romFileName = romFile,
                    romStem = romStem,
                    platformSlug = platform,
                    playerName = currentPlayerName?.trim()?.takeIf { it.isNotEmpty() },
                    playerPackage = currentPlayerPkg?.trim()?.takeIf { it.isNotEmpty() },
                    gameKey = gameKey,
                    romUri = currentRomUri?.trim()?.takeIf { it.isNotEmpty() },
                    resolvedFilePath = currentResolvedPath?.trim()?.takeIf { it.isNotEmpty() },
                    intentAction = currentIntentAction?.trim()?.takeIf { it.isNotEmpty() },
                    intentDataUri = currentIntentData?.trim()?.takeIf { it.isNotEmpty() && it != "null" },
                    intentComponent = currentIntentCmp?.trim()?.takeIf { it.isNotEmpty() },
                    intentExtrasKeys = currentExtrasKeys
                )
            )
            currentTimestampMs = null
            currentTitle = null
            currentRomFile = null
            currentPlatform = null
            currentPlayerName = null
            currentPlayerPkg = null
            currentRomUri = null
            currentResolvedPath = null
            currentIntentAction = null
            currentIntentData = null
            currentIntentCmp = null
            currentExtrasKeys = emptyList()
        }

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            val launchMatch = LAUNCH_HEADER_REGEX.find(line)
            if (launchMatch != null && line.contains("════")) {
                flushCurrent()
                currentTimestampMs = parseTimestampMs(sdf, line) ?: 0L
                currentTitle = launchMatch.groupValues[1].trim()
                continue
            }

            if (currentTimestampMs == null) continue

            GAME_LINE_REGEX.find(line)?.let { m ->
                val title = m.groupValues[1].trim()
                if (title.isNotEmpty()) currentTitle = title
                val file = m.groupValues.getOrNull(2)?.trim()
                if (!file.isNullOrEmpty()) currentRomFile = file
                return@let
            }

            PLAYER_LINE_REGEX.find(line)?.let { m ->
                currentPlayerName = m.groupValues[1].trim()
                currentPlayerPkg = m.groupValues[2].trim()
                return@let
            }

            RESOLVED_FILE_REGEX.find(line)?.let { m ->
                val path = m.groupValues[1].trim()
                if (path.isNotEmpty()) currentResolvedPath = path
                if (currentPlatform == null) {
                    PLATFORM_FROM_PATH_REGEX.find(path)?.let { pm ->
                        currentPlatform = pm.groupValues[1]
                    }
                }
            }

            FILE_PATH_REGEX.find(line)?.let { m ->
                val path = m.groupValues[1].trim()
                if (path.isNotEmpty()) currentResolvedPath = path
            }

            FILE_URI_REGEX.find(line)?.let { m ->
                val uri = m.groupValues[1].trim()
                if (uri.isNotEmpty()) currentRomUri = uri
            }

            ROM_URI_REGEX.find(line)?.let { m ->
                val uri = m.groupValues[1].trim()
                if (currentRomUri == null && uri.isNotEmpty()) currentRomUri = uri
                if (currentPlatform == null) {
                    PLATFORM_FROM_ENCODED_URI_REGEX.find(uri)?.let { pm ->
                        currentPlatform = pm.groupValues[1]
                    } ?: PLATFORM_FROM_PATH_REGEX.find(uri)?.let { pm ->
                        currentPlatform = pm.groupValues[1]
                    }
                }
            }

            INTENT_LINE_REGEX.find(line)?.let { m ->
                currentIntentAction = m.groupValues[1].trim()
                currentIntentData = m.groupValues[2].trim()
                currentIntentCmp = m.groupValues[3].trim()
            }

            INTENT_EXTRAS_REGEX.find(line)?.let { m ->
                val raw = m.groupValues[1].trim()
                currentExtrasKeys = if (raw.equals("none", ignoreCase = true) || raw.isEmpty()) {
                    emptyList()
                } else {
                    raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                }
            }
        }

        flushCurrent()
        return records.sortedBy { it.timestampMs }
    }

    private fun parseTimestampMs(sdf: SimpleDateFormat, line: String): Long? {
        val tsText = TIMESTAMP_REGEX.find(line)?.groupValues?.getOrNull(1) ?: return null
        return try {
            sdf.parse(tsText)?.time
        } catch (_: Throwable) {
            null
        }
    }
}
