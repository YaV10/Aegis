package com.thor.silkoverlay.cocoon

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import com.thor.silkoverlay.R
import com.thor.silkoverlay.privileged.SilkPrivilegedClient
import com.thor.silkoverlay.system.AegisLocaleManager
import com.thor.silkoverlay.system.ActiveAppInfo
import com.thor.silkoverlay.system.ForegroundAppTracker
import org.json.JSONObject
import java.io.File
import java.util.Locale

private data class LastPlayedSnapshot(
    val timestampMs: Long,
    val gameKey: String,
    val title: String,
    val subtitle: String,
    val platformBadge: String,
    val platformSlug: String?,
    val romStem: String?,
    val packageName: String?,
    val pinnedStem: String?
)

/**
 * Tracks active game sessions and computes total playtime compatible with Cocoon Shell:
 * - Parses /sdcard/Cocoon/launch_debug.log to identify the exact ROM inside multi-game emulators.
 * - Resolves shortcut-based emulators (Peanuts Native, Asterwake, WiiDS, Vita3K+, etc.) via
 *   CocoonShortcutResolver (runtime Binder clues, `dumpsys shortcut`, UsageEvents SHORTCUT_INVOCATION,
 *   and accessibility window className).
 * - Persists a cumulative local ledger (silk_playtime_ledger.json) and the last played snapshot
 *   so shortcut games also appear under `DERNIER JEU LANCÉ` on the launcher.
 * - Also reads any exported <playtime> values from gamelist.xml inside /sdcard/Cocoon if present.
 */
class GameSessionAndPlaytimeTracker(
    context: Context,
    val mediaResolver: CocoonMediaResolver = CocoonMediaResolver()
) {
    private val appContext = context.applicationContext
    private val usageStatsManager = appContext.getSystemService(UsageStatsManager::class.java)
    private val ledgerFile = File(appContext.filesDir, LEDGER_FILE_NAME)
    private val lastPlayedPrefs = appContext.getSharedPreferences(LAST_PLAYED_PREFS, Context.MODE_PRIVATE)

    private var cachedRecords: List<CocoonLaunchRecord> = emptyList()
    private var cachedLogLength: Long = -1L
    private var cachedLogModified: Long = -1L

    private var cachedShortcutCatalog: List<ShortcutCatalogEntry> = emptyList()
    private var cachedShortcutDumpRef: String = ""

    @Volatile
    var onShortcutGameResolved: ((packageName: String, shortcutId: String, title: String, subtitle: String, platformBadge: String, pinnedStem: String, timestampMs: Long) -> Unit)? = null

    private var cachedGamelistPlaytimeMs: Map<String, Long> = emptyMap()
    private var lastGamelistScanMs: Long = 0L

    // Live foreground session state
    private var sessionPackage: String? = null
    private var sessionGameKey: String? = null
    private var sessionLaunchTimestampMs: Long = 0L
    private var sessionAccumulatedMs: Long = 0L
    private var sessionResumeElapsedMs: Long? = null
    private var sessionLastPauseWallMs: Long = 0L

    private val ledgerTotalsMs: MutableMap<String, Long> = loadLedger()

    init {
        Thread({
            try {
                getShortcutCatalog(allowPrivilegedIpc = true)
            } catch (_: Throwable) {
            }
        }, "SilkShortcutPrime").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun onForegroundAppChanged(packageName: String?, isLauncher: Boolean) {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()

        if (isLauncher || packageName.isNullOrBlank()) {
            pauseCurrentSession(nowWall, nowElapsed)
            return
        }

        if (sessionPackage == packageName) {
            val latestLaunch = getLaunchRecords().lastOrNull { it.playerPackage == packageName }
            val newLaunchDetected = latestLaunch != null &&
                latestLaunch.timestampMs > sessionLaunchTimestampMs + 2_000L &&
                latestLaunch.gameKey != sessionGameKey
            val longAbsence = sessionResumeElapsedMs == null &&
                sessionLastPauseWallMs > 0L &&
                (nowWall - sessionLastPauseWallMs) > SESSION_PAUSE_TIMEOUT_MS

            if (newLaunchDetected || longAbsence) {
                finalizeCurrentSession(nowElapsed)
                startNewSession(packageName, latestLaunch?.gameKey, latestLaunch?.timestampMs ?: nowWall, nowElapsed)
            } else if (sessionResumeElapsedMs == null) {
                sessionResumeElapsedMs = nowElapsed
            }
            return
        }

        // Switching to a different app pauses the previous one cleanly
        pauseCurrentSession(nowWall, nowElapsed)
        val latestLaunch = getLaunchRecords().lastOrNull { it.playerPackage == packageName }
        startNewSession(packageName, latestLaunch?.gameKey, latestLaunch?.timestampMs ?: nowWall, nowElapsed)
    }

    @Synchronized
    fun onAppClosed(packageName: String) {
        if (sessionPackage == packageName) {
            finalizeCurrentSession(SystemClock.elapsedRealtime())
        }
    }

    @Synchronized
    fun getCurrentSessionDurationMs(gameKey: String): Long {
        if (sessionGameKey != gameKey) return 0L
        val liveExtra = sessionResumeElapsedMs?.let { (SystemClock.elapsedRealtime() - it).coerceAtLeast(0L) } ?: 0L
        return sessionAccumulatedMs + liveExtra
    }

    /**
     * Resolves display metadata, media paths, session timer, and total playtime for [activeApp].
     * Pass [allowPrivilegedIpc] = false on the UI thread for an instant frame-0 snapshot, then
     * re-run with `true` on a background thread for live Task/Intent/FD/Shortcut inspection.
     */
    fun resolveMetadata(
        activeApp: ActiveAppInfo,
        allowPrivilegedIpc: Boolean = true
    ): GameOverlayMetadata {
        val nowWall = System.currentTimeMillis()
        val records = getLaunchRecords()

        // Case 1: User is on launcher — show last played game (ROM or shortcut)
        if (activeApp.isLauncher) {
            return resolveLauncherPreview(activeApp, records, nowWall)
        }

        // Check if this package has a recent Cocoon ROM launch record
        val recentRomRecord = records.lastOrNull { record ->
            record.playerPackage == activeApp.packageName &&
                (nowWall - record.timestampMs) in -5_000L..RECENT_LAUNCH_MATCH_WINDOW_MS
        }
        val latestShortcutInvocation = queryLatestShortcutInvocation(activeApp.packageName, nowWall)
        val preferShortcut = latestShortcutInvocation != null &&
            (recentRomRecord == null || latestShortcutInvocation.second >= recentRomRecord.timestampMs)

        // Case 2: Shortcut-based game (Peanuts Native, Asterwake, WiiDS, Vita3K+, etc.)
        val mediaPinnedStems = mediaResolver.listPinnedStemsForPackage(activeApp.packageName)
        val shouldTryShortcut = preferShortcut ||
            mediaPinnedStems.isNotEmpty() ||
            activeApp.packageName in KNOWN_SHORTCUT_PACKAGES

        if (shouldTryShortcut && (recentRomRecord == null || preferShortcut)) {
            val shortcutMeta = tryResolveShortcutGame(
                activeApp = activeApp,
                mediaPinnedStems = mediaPinnedStems,
                latestShortcutInvocation = latestShortcutInvocation,
                nowWall = nowWall,
                allowPrivilegedIpc = allowPrivilegedIpc
            )
            if (shortcutMeta != null) {
                saveLastPlayedSnapshot(
                    LastPlayedSnapshot(
                        timestampMs = maxOf(latestShortcutInvocation?.second ?: nowWall, nowWall),
                        gameKey = shortcutMeta.gameKey,
                        title = shortcutMeta.title,
                        subtitle = shortcutMeta.subtitle,
                        platformBadge = shortcutMeta.platformBadge,
                        platformSlug = shortcutMeta.media.matchedPlatform,
                        romStem = null,
                        packageName = activeApp.packageName,
                        pinnedStem = shortcutMeta.gameKey.removePrefix("shortcut:")
                    )
                )
                return shortcutMeta
            }
            // If this is a multi-shortcut emulator and we couldn't disambiguate it yet,
            // DO NOT fall back to an older ROM record or arbitrary pinned_* file.
            if (mediaPinnedStems.size > 1 || activeApp.packageName in KNOWN_SHORTCUT_PACKAGES) {
                val unknownKey = "shortcut_pending:${activeApp.packageName.lowercase(Locale.ROOT)}"
                ensureSessionSynced(activeApp.packageName, unknownKey, nowWall)
                val sessionMs = getCurrentSessionDurationMs(unknownKey)
                val resCtx = AegisLocaleManager.localizedResourcesContext(appContext)
                return GameOverlayMetadata(
                    gameKey = unknownKey,
                    title = activeApp.label,
                    subtitle = if (allowPrivilegedIpc) resCtx.getString(R.string.ov_game_unidentified) else resCtx.getString(R.string.ov_detecting_game),
                    platformBadge = CocoonShortcutParser.resolvePlatformBadge(activeApp.packageName, null, null),
                    isLiveGame = true,
                    isLastPlayedPreview = false,
                    media = CocoonMediaPaths(),
                    currentSessionMs = sessionMs,
                    totalPlaytimeMs = sessionMs
                )
            }
        }

        // Case 3: Game launched via Cocoon into an emulator (launch_debug.log)
        val matchedRecord = recentRomRecord ?: records.lastOrNull { it.playerPackage == activeApp.packageName }
        if (matchedRecord != null) {
            ensureSessionSynced(activeApp.packageName, matchedRecord.gameKey, matchedRecord.timestampMs)
            val media = mediaResolver.resolveMedia(
                platformSlug = matchedRecord.platformSlug,
                romStem = matchedRecord.romStem,
                gameTitle = matchedRecord.gameTitle,
                packageName = activeApp.packageName
            )
            val sessionMs = getCurrentSessionDurationMs(matchedRecord.gameKey)
            val totalMs = maxOf(
                computeTotalPlaytimeMs(matchedRecord, records, nowWall),
                sessionMs
            )
            val badge = CocoonPlatformNames.prettyName(matchedRecord.platformSlug)
            saveLastPlayedSnapshot(
                LastPlayedSnapshot(
                    timestampMs = matchedRecord.timestampMs,
                    gameKey = matchedRecord.gameKey,
                    title = matchedRecord.gameTitle,
                    subtitle = matchedRecord.playerName ?: activeApp.label,
                    platformBadge = badge,
                    platformSlug = matchedRecord.platformSlug,
                    romStem = matchedRecord.romStem,
                    packageName = activeApp.packageName,
                    pinnedStem = null
                )
            )
            return GameOverlayMetadata(
                gameKey = matchedRecord.gameKey,
                title = matchedRecord.gameTitle,
                subtitle = matchedRecord.playerName ?: activeApp.label,
                platformBadge = badge,
                isLiveGame = true,
                isLastPlayedPreview = false,
                media = media,
                currentSessionMs = sessionMs,
                totalPlaytimeMs = totalMs
            )
        }

        // Case 4: Native Android app / game (not launched via emulator ROM or multi-shortcut)
        val gameKey = "android_app:${activeApp.packageName.lowercase(Locale.ROOT)}"
        ensureSessionSynced(activeApp.packageName, gameKey, nowWall)
        val media = mediaResolver.resolveMedia(
            platformSlug = "android_app",
            romStem = null,
            gameTitle = activeApp.label,
            packageName = activeApp.packageName
        )
        val sessionMs = getCurrentSessionDurationMs(gameKey)
        val totalMs = maxOf(
            queryAggregatedPackageTimeMs(activeApp.packageName, nowWall),
            ledgerTotalsMs[gameKey] ?: 0L,
            sessionMs
        )

        val hasMedia = media.heroFile != null || media.logoFile != null || media.iconFile != null
        if (hasMedia || isAndroidGamePackage(activeApp.packageName)) {
            val resCtx = AegisLocaleManager.localizedResourcesContext(appContext)
            saveLastPlayedSnapshot(
                LastPlayedSnapshot(
                    timestampMs = nowWall,
                    gameKey = gameKey,
                    title = activeApp.label,
                    subtitle = resCtx.getString(R.string.ov_android_game),
                    platformBadge = "Android",
                    platformSlug = "android_app",
                    romStem = null,
                    packageName = activeApp.packageName,
                    pinnedStem = null
                )
            )
        }

        return GameOverlayMetadata(
            gameKey = gameKey,
            title = activeApp.label,
            subtitle = activeApp.packageName,
            platformBadge = "Android",
            isLiveGame = true,
            isLastPlayedPreview = false,
            media = media,
            currentSessionMs = sessionMs,
            totalPlaytimeMs = totalMs
        )
    }

    private fun resolveLauncherPreview(
        activeApp: ActiveAppInfo,
        records: List<CocoonLaunchRecord>,
        nowWall: Long
    ): GameOverlayMetadata {
        val lastRom = records.lastOrNull()
        val lastSnap = loadLastPlayedSnapshot()

        // Prefer whichever is newer between last saved shortcut/live game and last launch_debug.log ROM
        val useSnapshot = lastSnap != null && (lastRom == null || lastSnap.timestampMs >= lastRom.timestampMs)
        if (useSnapshot) {
            val media = mediaResolver.resolveMedia(
                platformSlug = lastSnap.platformSlug,
                romStem = lastSnap.romStem,
                gameTitle = lastSnap.title,
                packageName = lastSnap.packageName,
                pinnedStem = lastSnap.pinnedStem
            )
            val totalMs = if (lastSnap.pinnedStem != null && lastSnap.packageName != null) {
                computeShortcutTotalPlaytimeMs(lastSnap.packageName, lastSnap.gameKey, lastSnap.pinnedStem, nowWall, isMultiShortcut = true)
            } else if (lastSnap.gameKey.startsWith("android_app:") && lastSnap.packageName != null) {
                maxOf(queryAggregatedPackageTimeMs(lastSnap.packageName, nowWall), ledgerTotalsMs[lastSnap.gameKey] ?: 0L)
            } else if (lastRom != null && lastRom.gameKey == lastSnap.gameKey) {
                computeTotalPlaytimeMs(lastRom, records, nowWall)
            } else {
                ledgerTotalsMs[lastSnap.gameKey] ?: 0L
            }
            return GameOverlayMetadata(
                gameKey = lastSnap.gameKey,
                title = lastSnap.title,
                subtitle = lastSnap.subtitle,
                platformBadge = lastSnap.platformBadge,
                isLiveGame = false,
                isLastPlayedPreview = true,
                media = media,
                currentSessionMs = 0L,
                totalPlaytimeMs = totalMs
            )
        }

        if (lastRom != null) {
            val media = mediaResolver.resolveMedia(
                platformSlug = lastRom.platformSlug,
                romStem = lastRom.romStem,
                gameTitle = lastRom.gameTitle,
                packageName = lastRom.playerPackage
            )
            val totalMs = computeTotalPlaytimeMs(lastRom, records, nowWall)
            return GameOverlayMetadata(
                gameKey = lastRom.gameKey,
                title = lastRom.gameTitle,
                subtitle = lastRom.playerName ?: lastRom.playerPackage.orEmpty(),
                platformBadge = CocoonPlatformNames.prettyName(lastRom.platformSlug),
                isLiveGame = false,
                isLastPlayedPreview = true,
                media = media,
                currentSessionMs = 0L,
                totalPlaytimeMs = totalMs
            )
        }

        val resCtx = AegisLocaleManager.localizedResourcesContext(appContext)
        return GameOverlayMetadata(
            gameKey = "launcher:${activeApp.packageName}",
            title = resCtx.getString(R.string.ov_quick_menu_title),
            subtitle = resCtx.getString(R.string.ov_no_active_game),
            platformBadge = resCtx.getString(R.string.ov_home_badge),
            isLiveGame = false,
            isLastPlayedPreview = false,
            media = CocoonMediaPaths(),
            currentSessionMs = 0L,
            totalPlaytimeMs = 0L
        )
    }

    fun syncLastPlayedFromRecentItem(item: RecentGameUiItem) {
        val current = loadLastPlayedSnapshot()
        if (current != null && item.lastPlayedMs < current.timestampMs && current.gameKey != item.gameKey) {
            return
        }
        val pinnedStem = item.gameKey.removePrefix("shortcut:")
            .takeIf { item.gameKey.startsWith("shortcut:") }
        val romStem = (item.launchSpec as? GameLaunchSpec.Rom)
            ?.resolvedFilePath
            ?.substringAfterLast('/')
            ?.substringBeforeLast('.')
        saveLastPlayedSnapshot(
            LastPlayedSnapshot(
                timestampMs = item.lastPlayedMs,
                gameKey = item.gameKey,
                title = item.title,
                subtitle = item.subtitle,
                platformBadge = item.platformBadge,
                platformSlug = item.media.matchedPlatform,
                romStem = romStem,
                packageName = item.fallbackPackage,
                pinnedStem = pinnedStem
            )
        )
    }

    private fun isAndroidGamePackage(packageName: String): Boolean {
        return try {
            val info = appContext.packageManager.getApplicationInfo(packageName, 0)
            @Suppress("DEPRECATION")
            info.category == ApplicationInfo.CATEGORY_GAME || (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        } catch (_: Throwable) {
            false
        }
    }

    private fun tryResolveShortcutGame(
        activeApp: ActiveAppInfo,
        mediaPinnedStems: List<String>,
        latestShortcutInvocation: Pair<String, Long>?,
        nowWall: Long,
        allowPrivilegedIpc: Boolean
    ): GameOverlayMetadata? {
        val pkg = activeApp.packageName

        val dumpEntries = if (allowPrivilegedIpc) {
            val dump = SilkPrivilegedClient.getShortcutsDump(appContext)
            getParsedShortcuts(dump).filter { it.packageName == pkg }
        } else {
            cachedShortcutCatalog.filter { it.packageName == pkg }
        }

        val synthEntries = CocoonShortcutParser.synthesizeFromPinnedStems(pkg, mediaPinnedStems, dumpEntries)
        val candidates = dumpEntries + synthEntries
        if (candidates.isEmpty()) return null

        val usageSignals = queryPackageUsageSignals(pkg, candidates, nowWall)
        val effectiveShortcutInvocation = latestShortcutInvocation ?: usageSignals.latestShortcutId

        val baseRuntimeClues = if (allowPrivilegedIpc) {
            SilkPrivilegedClient.inspectPackageRuntime(appContext, pkg)
        } else {
            emptyList()
        }
        val runtimeClues = buildList {
            usageSignals.latestResumedMatch?.let { (entry, _) ->
                add("USAGE_RESUMED:${entry.shortcutId}")
            }
            addAll(baseRuntimeClues)
        }
        val lastWindowClass = ForegroundAppTracker.getLastObservedClassName(pkg)?.let { "LIVE_WIN:$it" }

        val matched = CocoonShortcutMatcher.matchShortcut(
            entries = candidates,
            runtimeClues = runtimeClues,
            lastWindowClassName = lastWindowClass,
            recentUsageShortcutId = effectiveShortcutInvocation?.first
        ) ?: return null

        val gameKey = "shortcut:${matched.cocoonPinnedStem.lowercase(Locale.ROOT)}"
        val matchingShortcutTs = effectiveShortcutInvocation?.takeIf {
            CocoonShortcutParser.canonicalizeShortcutId(it.first)
                .equals(matched.canonicalShortcutId, ignoreCase = true)
        }?.second
        val matchingResumedTs = usageSignals.latestResumedMatch?.takeIf {
            it.first.canonicalShortcutId.equals(matched.canonicalShortcutId, ignoreCase = true)
        }?.second
        val launchTs = maxOf(matchingShortcutTs ?: 0L, matchingResumedTs ?: 0L).takeIf { it > 0L } ?: nowWall
        ensureSessionSynced(pkg, gameKey, launchTs)

        val media = mediaResolver.resolveMedia(
            platformSlug = "android_app",
            romStem = null,
            gameTitle = matched.displayTitle,
            packageName = pkg,
            pinnedStem = matched.cocoonPinnedStem
        )
        val isMulti = candidates.distinctBy { it.canonicalShortcutId.lowercase(Locale.ROOT) }.size > 1
        val sessionMs = getCurrentSessionDurationMs(gameKey)
        val totalMs = maxOf(
            computeShortcutTotalPlaytimeMs(pkg, gameKey, matched.cocoonPinnedStem, nowWall, isMulti),
            sessionMs
        )
        val badge = CocoonShortcutParser.resolvePlatformBadge(pkg, matched, media.matchedPlatform)
        onShortcutGameResolved?.invoke(
            pkg,
            matched.shortcutId,
            matched.displayTitle,
            activeApp.label,
            badge,
            matched.cocoonPinnedStem,
            launchTs
        )

        return GameOverlayMetadata(
            gameKey = gameKey,
            title = matched.displayTitle,
            subtitle = activeApp.label,
            platformBadge = badge,
            isLiveGame = true,
            isLastPlayedPreview = false,
            media = media,
            currentSessionMs = sessionMs,
            totalPlaytimeMs = totalMs
        )
    }

    fun getAllLaunchRecords(): List<CocoonLaunchRecord> = getLaunchRecords()

    fun getShortcutCatalog(allowPrivilegedIpc: Boolean): List<ShortcutCatalogEntry> {
        return if (allowPrivilegedIpc) {
            getParsedShortcuts(SilkPrivilegedClient.getShortcutsDump(appContext))
        } else {
            cachedShortcutCatalog
        }
    }

    fun getRomTotalPlaytimeMs(record: CocoonLaunchRecord, allRecords: List<CocoonLaunchRecord>): Long {
        return computeTotalPlaytimeMs(record, allRecords, System.currentTimeMillis())
    }

    fun getShortcutTotalPlaytimeMs(
        packageName: String,
        pinnedStem: String,
        isMultiShortcut: Boolean
    ): Long {
        val gameKey = "shortcut:${pinnedStem.lowercase(Locale.ROOT)}"
        return computeShortcutTotalPlaytimeMs(
            packageName = packageName,
            gameKey = gameKey,
            pinnedStem = pinnedStem,
            nowWall = System.currentTimeMillis(),
            isMultiShortcut = isMultiShortcut
        )
    }

    fun getLedgerTotalMs(gameKey: String): Long = ledgerTotalsMs[gameKey] ?: 0L

    @Synchronized
    private fun getParsedShortcuts(dump: String): List<ShortcutCatalogEntry> {
        if (dump.isEmpty()) return cachedShortcutCatalog
        if (dump == cachedShortcutDumpRef && cachedShortcutCatalog.isNotEmpty()) {
            return cachedShortcutCatalog
        }
        val parsed = CocoonShortcutParser.parseDumpsysOutput(dump)
        Log.i(TAG, "Parsed ${parsed.size} shortcut(s) from helper dump (${dump.length} chars)")
        cachedShortcutDumpRef = dump
        cachedShortcutCatalog = parsed
        return parsed
    }

    private data class PackageUsageSignals(
        val latestShortcutId: Pair<String, Long>?,
        val latestResumedMatch: Pair<ShortcutCatalogEntry, Long>?
    )

    private fun queryPackageUsageSignals(
        packageName: String,
        candidates: List<ShortcutCatalogEntry>,
        nowWall: Long
    ): PackageUsageSignals {
        val usm = usageStatsManager ?: return PackageUsageSignals(null, null)
        return try {
            val start = (nowWall - RECENT_LAUNCH_MATCH_WINDOW_MS).coerceAtLeast(0L)
            val events = usm.queryEvents(start, nowWall) ?: return PackageUsageSignals(null, null)
            val event = UsageEvents.Event()
            var latestId: String? = null
            var latestIdTs = 0L
            val resumedEntries = mutableListOf<Pair<String, Long>>()

            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.packageName != packageName) continue
                when (event.eventType) {
                    UsageEvents.Event.SHORTCUT_INVOCATION -> {
                        if (!event.shortcutId.isNullOrBlank() && event.timeStamp >= latestIdTs) {
                            latestIdTs = event.timeStamp
                            latestId = event.shortcutId
                        }
                    }
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        val cls = event.className
                        if (!cls.isNullOrBlank()) {
                            resumedEntries.add(cls to event.timeStamp)
                        }
                    }
                }
            }

            var latestResumedMatch: Pair<ShortcutCatalogEntry, Long>? = null
            for ((cls, ts) in resumedEntries) {
                val matched = CocoonShortcutMatcher.matchShortcut(
                    entries = candidates,
                    runtimeClues = listOf(cls),
                    lastWindowClassName = null,
                    recentUsageShortcutId = null
                )
                if (matched != null && ts >= (latestResumedMatch?.second ?: 0L)) {
                    latestResumedMatch = matched to ts
                }
            }

            PackageUsageSignals(
                latestShortcutId = if (latestId != null) latestId to latestIdTs else null,
                latestResumedMatch = latestResumedMatch
            )
        } catch (_: Throwable) {
            PackageUsageSignals(null, null)
        }
    }

    private fun queryLatestShortcutInvocation(packageName: String, nowWall: Long): Pair<String, Long>? {
        val usm = usageStatsManager ?: return null
        return try {
            val start = (nowWall - RECENT_LAUNCH_MATCH_WINDOW_MS).coerceAtLeast(0L)
            val events = usm.queryEvents(start, nowWall) ?: return null
            val event = UsageEvents.Event()
            var latestId: String? = null
            var latestTs = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.packageName == packageName &&
                    event.eventType == UsageEvents.Event.SHORTCUT_INVOCATION &&
                    !event.shortcutId.isNullOrBlank() &&
                    event.timeStamp >= latestTs
                ) {
                    latestTs = event.timeStamp
                    latestId = event.shortcutId
                }
            }
            if (latestId != null) latestId to latestTs else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeShortcutTotalPlaytimeMs(
        packageName: String,
        gameKey: String,
        pinnedStem: String,
        nowWall: Long,
        isMultiShortcut: Boolean
    ): Long {
        val ledgerMs = ledgerTotalsMs[gameKey] ?: 0L
        val shortcutUsageMs = sumShortcutInvocationUsageMs(packageName, pinnedStem, nowWall)
        val floor = if (!isMultiShortcut) queryAggregatedPackageTimeMs(packageName, nowWall) else 0L
        return maxOf(ledgerMs, shortcutUsageMs, floor)
    }

    private fun sumShortcutInvocationUsageMs(
        packageName: String,
        pinnedStem: String,
        nowWall: Long
    ): Long {
        val usm = usageStatsManager ?: return 0L
        return try {
            val start = (nowWall - MAX_USAGE_EVENTS_LOOKBACK_MS).coerceAtLeast(0L)
            val events = usm.queryEvents(start, nowWall) ?: return 0L
            val event = UsageEvents.Event()
            var currentCanonicalStem: String? = null
            var resumedAt: Long? = null
            var totalMs = 0L
            val targetLower = pinnedStem.lowercase(Locale.ROOT)

            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.packageName != packageName) continue
                when (event.eventType) {
                    UsageEvents.Event.SHORTCUT_INVOCATION -> {
                        val scId = event.shortcutId ?: continue
                        val canonical = CocoonShortcutParser.canonicalizeShortcutId(scId)
                        currentCanonicalStem = CocoonShortcutParser.buildPinnedStem(packageName, canonical)
                            .lowercase(Locale.ROOT)
                    }
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        if (resumedAt == null) resumedAt = event.timeStamp
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.ACTIVITY_STOPPED -> {
                        val segStart = resumedAt
                        if (segStart != null && event.timeStamp > segStart && currentCanonicalStem == targetLower) {
                            totalMs += (event.timeStamp - segStart)
                        }
                        resumedAt = null
                    }
                }
            }
            val activeStart = resumedAt
            if (activeStart != null && nowWall > activeStart && currentCanonicalStem == targetLower) {
                totalMs += (nowWall - activeStart)
            }
            totalMs
        } catch (_: Throwable) {
            0L
        }
    }

    @Synchronized
    private fun ensureSessionSynced(pkg: String, targetKey: String, launchTimestampMs: Long) {
        if (sessionPackage != pkg || sessionGameKey != targetKey) {
            val nowElapsed = SystemClock.elapsedRealtime()
            finalizeCurrentSession(nowElapsed)
            startNewSession(pkg, targetKey, launchTimestampMs, nowElapsed)
        } else if (sessionResumeElapsedMs == null) {
            sessionResumeElapsedMs = SystemClock.elapsedRealtime()
        }
    }

    private fun startNewSession(
        pkg: String,
        gameKey: String?,
        launchTimestampMs: Long,
        nowElapsed: Long
    ) {
        sessionPackage = pkg
        sessionGameKey = gameKey ?: "android_app:${pkg.lowercase(Locale.ROOT)}"
        sessionLaunchTimestampMs = launchTimestampMs
        sessionAccumulatedMs = 0L
        sessionResumeElapsedMs = nowElapsed
        sessionLastPauseWallMs = 0L
    }

    private fun pauseCurrentSession(nowWall: Long, nowElapsed: Long) {
        val resumedAt = sessionResumeElapsedMs ?: return
        sessionAccumulatedMs += (nowElapsed - resumedAt).coerceAtLeast(0L)
        sessionResumeElapsedMs = null
        sessionLastPauseWallMs = nowWall
    }

    private fun finalizeCurrentSession(nowElapsed: Long) {
        val key = sessionGameKey
        val extra = sessionResumeElapsedMs?.let { (nowElapsed - it).coerceAtLeast(0L) } ?: 0L
        val totalSession = sessionAccumulatedMs + extra
        if (key != null && !key.startsWith("shortcut_pending:") && totalSession >= 5_000L) {
            val prev = ledgerTotalsMs[key] ?: 0L
            ledgerTotalsMs[key] = prev + totalSession
            saveLedger()
        }
        sessionPackage = null
        sessionGameKey = null
        sessionLaunchTimestampMs = 0L
        sessionAccumulatedMs = 0L
        sessionResumeElapsedMs = null
        sessionLastPauseWallMs = 0L
    }

    private fun getLaunchRecords(): List<CocoonLaunchRecord> {
        val logFile = mediaResolver.getLaunchDebugLogFile()
        if (!logFile.exists() || !logFile.canRead()) {
            return cachedRecords
        }
        val len = logFile.length()
        val mod = logFile.lastModified()
        if (len == cachedLogLength && mod == cachedLogModified && cachedRecords.isNotEmpty()) {
            return cachedRecords
        }
        return try {
            val parsed = logFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
                CocoonLaunchLogParser.parseLines(lines)
            }
            cachedRecords = parsed
            cachedLogLength = len
            cachedLogModified = mod
            parsed
        } catch (t: Throwable) {
            Log.d(TAG, "Failed to parse launch_debug.log", t)
            cachedRecords
        }
    }

    private fun computeTotalPlaytimeMs(
        target: CocoonLaunchRecord,
        allRecords: List<CocoonLaunchRecord>,
        nowWall: Long
    ): Long {
        val pkg = target.playerPackage
        var usageSumMs = 0L
        if (!pkg.isNullOrBlank()) {
            val pkgLaunches = allRecords.filter { it.playerPackage == pkg }
            if (pkgLaunches.isNotEmpty()) {
                val earliest = (pkgLaunches.first().timestampMs - 5_000L)
                    .coerceAtLeast(nowWall - MAX_USAGE_EVENTS_LOOKBACK_MS)
                usageSumMs = sumUsageEventsForGame(pkg, target.gameKey, pkgLaunches, earliest, nowWall)

                val distinctGames = pkgLaunches.map { it.gameKey }.distinct()
                if (distinctGames.size == 1) {
                    usageSumMs = maxOf(usageSumMs, queryAggregatedPackageTimeMs(pkg, nowWall))
                }
            }
        }

        val gamelistMs = lookupGamelistPlaytimeMs(target)
        val ledgerMs = ledgerTotalsMs[target.gameKey] ?: 0L
        return maxOf(usageSumMs, gamelistMs, ledgerMs)
    }

    private fun sumUsageEventsForGame(
        packageName: String,
        targetGameKey: String,
        pkgLaunches: List<CocoonLaunchRecord>,
        startMs: Long,
        endMs: Long
    ): Long {
        val usm = usageStatsManager ?: return 0L
        return try {
            val events = usm.queryEvents(startMs, endMs) ?: return 0L
            val event = UsageEvents.Event()
            var resumedAt: Long? = null
            var totalMs = 0L

            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.packageName != packageName) continue
                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        if (resumedAt == null) resumedAt = event.timeStamp
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.ACTIVITY_STOPPED -> {
                        val segStart = resumedAt
                        if (segStart != null && event.timeStamp > segStart) {
                            val owner = pkgLaunches.lastOrNull { it.timestampMs <= segStart + 5_000L }
                            if (owner?.gameKey == targetGameKey) {
                                totalMs += (event.timeStamp - segStart)
                            }
                        }
                        resumedAt = null
                    }
                }
            }

            val activeStart = resumedAt
            if (activeStart != null && endMs > activeStart) {
                val owner = pkgLaunches.lastOrNull { it.timestampMs <= activeStart + 5_000L }
                if (owner?.gameKey == targetGameKey) {
                    totalMs += (endMs - activeStart)
                }
            }
            totalMs
        } catch (t: Throwable) {
            Log.d(TAG, "queryEvents failed for $packageName", t)
            0L
        }
    }

    private fun queryAggregatedPackageTimeMs(packageName: String, nowWall: Long): Long {
        val usm = usageStatsManager ?: return 0L
        return try {
            val map = usm.queryAndAggregateUsageStats(0L, nowWall)
            map[packageName]?.totalTimeInForeground?.coerceAtLeast(0L) ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }

    private fun lookupGamelistPlaytimeMs(target: CocoonLaunchRecord): Long {
        val now = SystemClock.uptimeMillis()
        if (now - lastGamelistScanMs > GAMELIST_SCAN_TTL_MS) {
            cachedGamelistPlaytimeMs = scanGamelistXmlPlaytimes()
            lastGamelistScanMs = now
        }
        val candidates = listOfNotNull(
            target.romFileName?.lowercase(Locale.ROOT),
            target.romStem?.lowercase(Locale.ROOT),
            target.gameTitle.lowercase(Locale.ROOT)
        )
        return candidates.maxOfOrNull { cachedGamelistPlaytimeMs[it] ?: 0L } ?: 0L
    }

    private fun scanGamelistXmlPlaytimes(): Map<String, Long> {
        val root = mediaResolver.getCocoonRoot()
        if (!root.exists() || !root.canRead()) return emptyMap()
        val result = mutableMapOf<String, Long>()
        try {
            root.walkTopDown()
                .maxDepth(3)
                .filter { it.isFile && it.name.equals("gamelist.xml", ignoreCase = true) }
                .forEach { file ->
                    val text = file.readText(Charsets.UTF_8)
                    val gameBlocks = Regex("""(?s)<game>(.*?)</game>""").findAll(text)
                    for (block in gameBlocks) {
                        val content = block.groupValues[1]
                        val name = Regex("""<name>(.*?)</name>""").find(content)?.groupValues?.getOrNull(1)?.trim()
                        val path = Regex("""<path>(.*?)</path>""").find(content)?.groupValues?.getOrNull(1)?.trim()
                        val playtimeSec = Regex("""<playtime>(\d+)</playtime>""").find(content)?.groupValues?.getOrNull(1)?.toLongOrNull()
                        if (playtimeSec != null && playtimeSec > 0L) {
                            val ms = playtimeSec * 1000L
                            name?.lowercase(Locale.ROOT)?.let { result[it] = maxOf(result[it] ?: 0L, ms) }
                            path?.substringAfterLast('/')?.lowercase(Locale.ROOT)?.let {
                                result[it] = maxOf(result[it] ?: 0L, ms)
                                result[it.substringBeforeLast('.')] = maxOf(result[it.substringBeforeLast('.')] ?: 0L, ms)
                            }
                        }
                    }
                }
        } catch (_: Throwable) {
        }
        return result
    }

    private fun saveLastPlayedSnapshot(snapshot: LastPlayedSnapshot) {
        lastPlayedPrefs.edit()
            .putLong("ts", snapshot.timestampMs)
            .putString("game_key", snapshot.gameKey)
            .putString("title", snapshot.title)
            .putString("subtitle", snapshot.subtitle)
            .putString("badge", snapshot.platformBadge)
            .putString("platform_slug", snapshot.platformSlug)
            .putString("rom_stem", snapshot.romStem)
            .putString("pkg", snapshot.packageName)
            .putString("pinned_stem", snapshot.pinnedStem)
            .apply()
    }

    private fun loadLastPlayedSnapshot(): LastPlayedSnapshot? {
        val key = lastPlayedPrefs.getString("game_key", null) ?: return null
        val title = lastPlayedPrefs.getString("title", null) ?: return null
        return LastPlayedSnapshot(
            timestampMs = lastPlayedPrefs.getLong("ts", 0L),
            gameKey = key,
            title = title,
            subtitle = lastPlayedPrefs.getString("subtitle", "").orEmpty(),
            platformBadge = lastPlayedPrefs.getString("badge", "Jeu").orEmpty(),
            platformSlug = lastPlayedPrefs.getString("platform_slug", null),
            romStem = lastPlayedPrefs.getString("rom_stem", null),
            packageName = lastPlayedPrefs.getString("pkg", null),
            pinnedStem = lastPlayedPrefs.getString("pinned_stem", null)
        )
    }

    private fun loadLedger(): MutableMap<String, Long> {
        if (!ledgerFile.exists()) return mutableMapOf()
        return try {
            val json = JSONObject(ledgerFile.readText(Charsets.UTF_8))
            val map = mutableMapOf<String, Long>()
            json.keys().forEach { k ->
                map[k] = json.optLong(k, 0L).coerceAtLeast(0L)
            }
            map
        } catch (_: Throwable) {
            mutableMapOf()
        }
    }

    private fun saveLedger() {
        try {
            val json = JSONObject()
            ledgerTotalsMs.forEach { (k, v) -> json.put(k, v) }
            ledgerFile.writeText(json.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "PlaytimeTracker"
        private const val LEDGER_FILE_NAME = "silk_playtime_ledger.json"
        private const val LAST_PLAYED_PREFS = "silk_last_played"
        private const val SESSION_PAUSE_TIMEOUT_MS = 5 * 60 * 1000L
        private const val RECENT_LAUNCH_MATCH_WINDOW_MS = 24 * 60 * 60 * 1000L
        private const val MAX_USAGE_EVENTS_LOOKBACK_MS = 14L * 24 * 60 * 60 * 1000L
        private const val GAMELIST_SCAN_TTL_MS = 120_000L

        private val KNOWN_SHORTCUT_PACKAGES = setOf(
            "dev.nxnative.android.peanuts",
            "dev.asterwake.android",
            "dev.bananative.android",
            "dev.eldennative.android",
            "io.github.maddex712.wiids",
            "org.vita3kplus.emulator"
        )
    }
}
