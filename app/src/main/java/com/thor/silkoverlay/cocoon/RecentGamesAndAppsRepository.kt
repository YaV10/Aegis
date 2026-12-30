package com.thor.silkoverlay.cocoon

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.util.Log
import android.view.Display
import com.thor.silkoverlay.R
import com.thor.silkoverlay.privileged.SilkPrivilegedClient
import com.thor.silkoverlay.system.AegisLocaleManager
import com.thor.silkoverlay.system.AppCloser
import com.thor.silkoverlay.system.ForegroundAppTracker
import com.thor.silkoverlay.system.OverlayPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

sealed interface GameLaunchSpec {
    data class Shortcut(val packageName: String, val shortcutId: String) : GameLaunchSpec
    data class Rom(
        val playerPackage: String,
        val intentAction: String?,
        val intentDataUri: String?,
        val intentComponent: String?,
        val intentExtrasKeys: List<String>,
        val romUri: String?,
        val resolvedFilePath: String?
    ) : GameLaunchSpec
    data class AndroidPackage(val packageName: String) : GameLaunchSpec
}

data class RecentGameUiItem(
    val gameKey: String,
    val title: String,
    val subtitle: String,
    val platformBadge: String,
    val lastPlayedMs: Long,
    val totalPlaytimeMs: Long,
    val media: CocoonMediaPaths,
    val fallbackPackage: String?,
    val launchSpec: GameLaunchSpec
)

data class AppShortcutUiItem(
    val packageName: String,
    val label: String,
    val isPinned: Boolean
)

data class RunningTaskUiItem(
    val taskId: Int,
    val displayId: Int,
    val isVisible: Boolean,
    val packageName: String,
    val title: String,
    val subtitle: String,
    val isProtected: Boolean
)

data class RamStatusInfo(
    val usedGbText: String = "—",
    val totalGbText: String = "—",
    val usedFraction: Float = 0f,
    val freePercent: Int = 0
)

/**
 * Provides recent games (Cocoon ROMs + Switch/Switch 2/Wii/PS Vita shortcut games + native Android
 * games like Fortnite, Minecraft/Cinderbox, Balatro, Roblox, etc.), pinned & launchable app
 * shortcuts, dual-display task listing, RAM stats, and display-aware launching.
 */
class RecentGamesAndAppsRepository(
    context: Context,
    private val preferences: OverlayPreferences,
    private val playtimeTracker: GameSessionAndPlaytimeTracker
) {
    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager
    private val usageStatsManager = appContext.getSystemService(UsageStatsManager::class.java)
    private val ledgerFile = File(appContext.filesDir, RECENT_LEDGER_FILE)

    private data class PersistedRecentEntry(
        val gameKey: String,
        val kind: String, // "shortcut" or "android_app"
        val packageName: String,
        val shortcutId: String?,
        val pinnedStem: String?,
        val title: String,
        val subtitle: String,
        val platformBadge: String,
        val lastPlayedMs: Long
    )

    private val persistedEntries = LinkedHashMap<String, PersistedRecentEntry>()

    init {
        loadPersistedEntries()
        playtimeTracker.onShortcutGameResolved = { pkg, shortcutId, title, subtitle, badge, pinnedStem, ts ->
            recordShortcutGame(pkg, shortcutId, title, subtitle, badge, pinnedStem, ts)
        }
    }

    @Synchronized
    fun recordShortcutGame(
        packageName: String,
        shortcutId: String,
        title: String,
        subtitle: String,
        platformBadge: String,
        pinnedStem: String,
        timestampMs: Long
    ) {
        val gameKey = "shortcut:${pinnedStem.lowercase(Locale.ROOT)}"
        val existing = persistedEntries[gameKey]
        if (existing != null &&
            existing.lastPlayedMs >= timestampMs &&
            existing.title == title
        ) {
            return
        }
        persistedEntries[gameKey] = PersistedRecentEntry(
            gameKey = gameKey,
            kind = "shortcut",
            packageName = packageName,
            shortcutId = shortcutId,
            pinnedStem = pinnedStem,
            title = title,
            subtitle = subtitle,
            platformBadge = platformBadge,
            lastPlayedMs = maxOf(existing?.lastPlayedMs ?: 0L, timestampMs)
        )
        savePersistedEntries()
    }

    @Synchronized
    private fun recordAndroidGameLaunched(packageName: String, title: String, timestampMs: Long) {
        val gameKey = "android_app:${packageName.lowercase(Locale.ROOT)}"
        persistedEntries[gameKey] = PersistedRecentEntry(
            gameKey = gameKey,
            kind = "android_app",
            packageName = packageName,
            shortcutId = null,
            pinnedStem = null,
            title = title,
            subtitle = AegisLocaleManager.localizedResourcesContext(appContext).getString(R.string.ov_android_game),
            platformBadge = "Android",
            lastPlayedMs = timestampMs
        )
        savePersistedEntries()
    }

    fun loadRecentGames(maxItems: Int = 18, allowPrivilegedIpc: Boolean = true): List<RecentGameUiItem> {
        val nowWall = System.currentTimeMillis()
        val itemsByKey = LinkedHashMap<String, RecentGameUiItem>()
        val mediaResolver = playtimeTracker.mediaResolver

        val allPinnedStemsLower = mediaResolver.listAllPinnedStemsLower()
        val cocoonAndroidGameStems = mediaResolver.listCocoonAndroidGameStemsLower()
        val aggregatedStats = queryAggregatedUsage(nowWall)

        // 1. Cocoon ROM launches (from /sdcard/Cocoon/launch_debug.log)
        val allRomRecords = playtimeTracker.getAllLaunchRecords()
        val latestRomByKey = allRomRecords
            .groupBy { it.gameKey }
            .mapValues { (_, list) -> list.maxBy { it.timestampMs } }

        latestRomByKey.values.forEach { record ->
            val pkg = record.playerPackage ?: return@forEach
            val media = mediaResolver.resolveMedia(
                platformSlug = record.platformSlug,
                romStem = record.romStem,
                gameTitle = record.gameTitle,
                packageName = pkg
            )
            val totalMs = playtimeTracker.getRomTotalPlaytimeMs(record, allRomRecords)
            itemsByKey[record.gameKey] = RecentGameUiItem(
                gameKey = record.gameKey,
                title = record.gameTitle,
                subtitle = record.playerName ?: resolveAppLabel(pkg),
                platformBadge = CocoonPlatformNames.prettyName(record.platformSlug),
                lastPlayedMs = record.timestampMs,
                totalPlaytimeMs = totalMs,
                media = media,
                fallbackPackage = pkg,
                launchSpec = GameLaunchSpec.Rom(
                    playerPackage = pkg,
                    intentAction = record.intentAction,
                    intentDataUri = record.intentDataUri,
                    intentComponent = record.intentComponent,
                    intentExtrasKeys = record.intentExtrasKeys,
                    romUri = record.romUri,
                    resolvedFilePath = record.resolvedFilePath
                )
            )
        }

        // 1b. ES-DE gamelist recents (when ES-DE frontend is active)
        if (mediaResolver.getFrontendType() == FrontendType.ES_DE) {
            val esDeRecents = mediaResolver.loadEsDeRecentGames(maxItems)
            for (entry in esDeRecents) {
                val gameKey = "esde:${entry.systemSlug}:${entry.romStem.lowercase(Locale.ROOT)}"
                if (gameKey in itemsByKey) continue
                val media = mediaResolver.resolveMedia(
                    platformSlug = entry.systemSlug,
                    romStem = entry.romStem,
                    gameTitle = entry.title,
                    packageName = null
                )
                val totalMs = maxOf(entry.playtimeMs, playtimeTracker.getLedgerTotalMs(gameKey))
                itemsByKey[gameKey] = RecentGameUiItem(
                    gameKey = gameKey,
                    title = entry.title,
                    subtitle = "ES-DE",
                    platformBadge = CocoonPlatformNames.prettyName(entry.systemSlug),
                    lastPlayedMs = entry.lastPlayedMs,
                    totalPlaytimeMs = totalMs,
                    media = media,
                    fallbackPackage = "org.es_de.frontend",
                    launchSpec = GameLaunchSpec.AndroidPackage("org.es_de.frontend")
                )
            }
        }

        // 2. Shortcut games (Switch / Switch 2 / Wii / PS Vita — catalog + dynamic recent-* + UsageEvents + persisted)
        val catalog = playtimeTracker.getShortcutCatalog(allowPrivilegedIpc)
            .filter { CocoonShortcutParser.isLikelyGameShortcut(it, allPinnedStemsLower) }
        val catalogByPkg = catalog.groupBy { it.packageName }
        val multiShortcutPkgs = catalogByPkg
            .filterValues { list -> list.distinctBy { it.canonicalShortcutId.lowercase(Locale.ROOT) }.size > 1 }
            .keys

        // Collect latest timestamps from UsageEvents (SHORTCUT_INVOCATION + ACTIVITY_RESUMED className match)
        val eventTimestampsByGameKey = queryShortcutEventTimestamps(catalogByPkg, nowWall)
        val persistedCopy = synchronized(this) { persistedEntries.values.toList() }
        val persistedByKey = persistedCopy.associateBy { it.gameKey }

        // First include all catalog game shortcuts that have recency evidence
        for (entry in catalog) {
            val gameKey = "shortcut:${entry.cocoonPinnedStem.lowercase(Locale.ROOT)}"
            val pkg = entry.packageName
            val isMulti = pkg in multiShortcutPkgs
            val pkgUsage = aggregatedStats[pkg]

            val persistedTs = persistedByKey[gameKey]?.lastPlayedMs ?: 0L
            val eventTs = eventTimestampsByGameKey[gameKey] ?: 0L
            val bestLiveTs = maxOf(persistedTs, eventTs)

            val effectiveTs = when {
                bestLiveTs > 0L -> bestLiveTs
                entry.hasRecentAlias || entry.isDynamic -> {
                    val rankOffset = (entry.dynamicRank ?: 0).coerceIn(0, 50) * 1_000L
                    (entry.timestampMs - rankOffset).coerceAtLeast(1L)
                }
                !isMulti && (pkgUsage?.totalTimeInForeground ?: 0L) > 0L -> {
                    maxOf(pkgUsage?.lastTimeUsed ?: 0L, entry.timestampMs)
                }
                entry.cocoonPinnedStem.lowercase(Locale.ROOT) in allPinnedStemsLower &&
                    (pkgUsage?.totalTimeInForeground ?: 0L) > 0L -> entry.timestampMs
                else -> 0L
            }

            if (effectiveTs <= 0L) continue

            val media = mediaResolver.resolveMedia(
                platformSlug = null,
                romStem = null,
                gameTitle = entry.displayTitle,
                packageName = pkg,
                pinnedStem = entry.cocoonPinnedStem
            )
            val badge = CocoonShortcutParser.resolvePlatformBadge(pkg, entry, media.matchedPlatform)
            val totalMs = playtimeTracker.getShortcutTotalPlaytimeMs(
                packageName = pkg,
                pinnedStem = entry.cocoonPinnedStem,
                isMultiShortcut = isMulti
            )

            itemsByKey[gameKey] = RecentGameUiItem(
                gameKey = gameKey,
                title = entry.displayTitle,
                subtitle = resolveAppLabel(pkg),
                platformBadge = badge,
                lastPlayedMs = effectiveTs,
                totalPlaytimeMs = totalMs,
                media = media,
                fallbackPackage = pkg,
                launchSpec = GameLaunchSpec.Shortcut(pkg, entry.shortcutId)
            )
        }

        // Also include any persisted shortcut not currently present in catalog dump
        for (p in persistedCopy.filter { it.kind == "shortcut" && it.shortcutId != null && it.pinnedStem != null }) {
            if (p.gameKey in itemsByKey) continue
            val media = mediaResolver.resolveMedia(
                platformSlug = null,
                romStem = null,
                gameTitle = p.title,
                packageName = p.packageName,
                pinnedStem = p.pinnedStem
            )
            val totalMs = playtimeTracker.getShortcutTotalPlaytimeMs(
                packageName = p.packageName,
                pinnedStem = p.pinnedStem!!,
                isMultiShortcut = p.packageName in multiShortcutPkgs
            )
            itemsByKey[p.gameKey] = RecentGameUiItem(
                gameKey = p.gameKey,
                title = p.title,
                subtitle = p.subtitle,
                platformBadge = p.platformBadge,
                lastPlayedMs = p.lastPlayedMs,
                totalPlaytimeMs = totalMs,
                media = media,
                fallbackPackage = p.packageName,
                launchSpec = GameLaunchSpec.Shortcut(p.packageName, p.shortcutId!!)
            )
        }

        // 3. Native Android games (Fortnite, Minecraft/Cinderbox, Balatro, Roblox, No Man's Sky, PES 2017, etc.)
        val launchablePkgs = queryLaunchablePackageNames()
        for (pkg in launchablePkgs) {
            if (pkg in EMULATOR_HOST_PACKAGES || pkg in NON_GAME_UTILITY_PACKAGES) continue
            val sanitizedPkg = CocoonShortcutParser.sanitizeForCocoonPinned(pkg).lowercase(Locale.ROOT)
            val appInfo = try {
                pm.getApplicationInfo(pkg, 0)
            } catch (_: Throwable) {
                continue
            }
            @Suppress("DEPRECATION")
            val isAndroidGame = sanitizedPkg in cocoonAndroidGameStems ||
                appInfo.category == ApplicationInfo.CATEGORY_GAME ||
                (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0

            val gameKey = "android_app:${pkg.lowercase(Locale.ROOT)}"
            val persistedTs = persistedByKey[gameKey]?.lastPlayedMs ?: 0L
            if (!isAndroidGame && persistedTs <= 0L) continue

            val usage = aggregatedStats[pkg]
            val lastUsed = maxOf(persistedTs, usage?.lastTimeUsed ?: 0L)
            val totalMs = maxOf(
                usage?.totalTimeInForeground ?: 0L,
                playtimeTracker.getLedgerTotalMs(gameKey)
            )
            if (lastUsed <= 0L || (totalMs < 10_000L && persistedTs <= 0L)) continue

            val label = try {
                pm.getApplicationLabel(appInfo).toString().takeIf { it.isNotBlank() } ?: pkg
            } catch (_: Throwable) {
                pkg
            }
            val media = mediaResolver.resolveMedia(
                platformSlug = "android_app",
                romStem = null,
                gameTitle = label,
                packageName = pkg
            )
            itemsByKey[gameKey] = RecentGameUiItem(
                gameKey = gameKey,
                title = label,
                subtitle = AegisLocaleManager.localizedResourcesContext(appContext).getString(R.string.ov_android_game),
                platformBadge = "Android",
                lastPlayedMs = lastUsed,
                totalPlaytimeMs = totalMs,
                media = media,
                fallbackPackage = pkg,
                launchSpec = GameLaunchSpec.AndroidPackage(pkg)
            )
        }

        return itemsByKey.values
            .sortedByDescending { it.lastPlayedMs }
            .take(maxItems)
    }

    fun ensurePinnedAppsSeeded(): List<String> {
        val cfg = preferences.config.value
        if (cfg.hasSeededPinnedApps) return cfg.pinnedAppPackages

        val launchableSet = queryLaunchablePackageNames()
        val seeded = DEFAULT_PINNED_PRIORITY
            .filter { it in launchableSet }
            .take(MAX_DEFAULT_PINNED)
        preferences.setPinnedApps(seeded)
        return seeded
    }

    fun loadPinnedApps(): List<AppShortcutUiItem> {
        val pinned = ensurePinnedAppsSeeded()
        val launchableSet = queryLaunchablePackageNames()
        return pinned
            .filter { it in launchableSet }
            .map { pkg ->
                AppShortcutUiItem(
                    packageName = pkg,
                    label = resolveAppLabel(pkg),
                    isPinned = true
                )
            }
    }

    fun loadLaunchableApps(): List<AppShortcutUiItem> {
        val pinnedSet = ensurePinnedAppsSeeded().toSet()
        val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(appContext)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(intent, 0)
        } catch (_: Throwable) {
            emptyList()
        }
        val seen = LinkedHashSet<String>()
        return resolved.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == appContext.packageName || pkg == launcherPkg) return@mapNotNull null
            if (!seen.add(pkg)) return@mapNotNull null
            val label = try {
                ri.loadLabel(pm).toString().takeIf { it.isNotBlank() } ?: pkg
            } catch (_: Throwable) {
                pkg
            }
            AppShortcutUiItem(
                packageName = pkg,
                label = label,
                isPinned = pkg in pinnedSet
            )
        }.sortedWith(compareByDescending<AppShortcutUiItem> { it.isPinned }.thenBy { it.label.lowercase(Locale.ROOT) })
    }

    fun togglePinnedApp(packageName: String) {
        val current = ensurePinnedAppsSeeded().toMutableList()
        if (packageName in current) {
            current.removeAll { it == packageName }
        } else {
            current.add(packageName)
        }
        preferences.setPinnedApps(current)
    }

    fun loadRunningTasks(activeLivePkg: String? = null, activeLiveGameTitle: String? = null): List<RunningTaskUiItem> {
        val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(appContext).orEmpty()
        val raw = SilkPrivilegedClient.listRunningTasks(appContext, launcherPkg)
        return raw.map { t ->
            val label = resolveAppLabel(t.packageName)
            val subtitle = when {
                !activeLivePkg.isNullOrBlank() &&
                    t.packageName == activeLivePkg &&
                    !activeLiveGameTitle.isNullOrBlank() &&
                    activeLiveGameTitle != label -> activeLiveGameTitle
                !t.topActivityClass.isNullOrBlank() -> t.topActivityClass.substringAfterLast('.')
                else -> t.packageName
            }
            val isProtected = AppCloser.isProtectedPackage(t.packageName, launcherPkg.ifBlank { null })
            RunningTaskUiItem(
                taskId = t.taskId,
                displayId = t.displayId,
                isVisible = t.isVisible,
                packageName = t.packageName,
                title = label,
                subtitle = subtitle,
                isProtected = isProtected
            )
        }.sortedWith(
            compareByDescending<RunningTaskUiItem> { it.isVisible }
                .thenBy { it.displayId }
                .thenBy { it.title.lowercase(Locale.ROOT) }
        )
    }

    fun readRamStatus(): RamStatusInfo {
        return try {
            val am = appContext.getSystemService(ActivityManager::class.java) ?: return RamStatusInfo()
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            if (mi.totalMem <= 0L) return RamStatusInfo()
            val usedBytes = (mi.totalMem - mi.availMem).coerceAtLeast(0L)
            val totalGb = mi.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)
            val usedGb = usedBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            val usedFraction = (usedBytes.toFloat() / mi.totalMem.toFloat()).coerceIn(0f, 1f)
            val freePct = (100 - (usedFraction * 100f).toInt()).coerceIn(0, 100)
            val isFr = AegisLocaleManager.isFrench(appContext)
            val fmtLocale = if (isFr) Locale.FRANCE else Locale.US
            val unit = if (isFr) "Go" else "GB"
            RamStatusInfo(
                usedGbText = String.format(fmtLocale, "%.1f", usedGb),
                totalGbText = String.format(fmtLocale, "%.1f %s", totalGb, unit),
                usedFraction = usedFraction,
                freePercent = freePct
            )
        } catch (_: Throwable) {
            RamStatusInfo()
        }
    }

    fun launchAppOnDisplay(packageName: String, displayId: Int): Boolean {
        val intent = try {
            pm.getLaunchIntentForPackage(packageName)
        } catch (_: Throwable) {
            null
        } ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (SilkPrivilegedClient.startIntentOnDisplay(appContext, intent, displayId)) {
            return true
        }
        return try {
            val opts = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
            appContext.startActivity(intent, opts)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "launchAppOnDisplay($packageName, $displayId) failed", t)
            false
        }
    }

    fun launchRecentGame(item: RecentGameUiItem, displayId: Int = Display.DEFAULT_DISPLAY): Boolean {
        val nowWall = System.currentTimeMillis()
        when (val spec = item.launchSpec) {
            is GameLaunchSpec.Shortcut -> {
                val pinnedStem = item.gameKey.removePrefix("shortcut:")
                recordShortcutGame(
                    packageName = spec.packageName,
                    shortcutId = spec.shortcutId,
                    title = item.title,
                    subtitle = item.subtitle,
                    platformBadge = item.platformBadge,
                    pinnedStem = pinnedStem,
                    timestampMs = nowWall
                )
            }
            is GameLaunchSpec.AndroidPackage -> {
                recordAndroidGameLaunched(spec.packageName, item.title, nowWall)
            }
            is GameLaunchSpec.Rom -> Unit
        }

        return when (val spec = item.launchSpec) {
            is GameLaunchSpec.Shortcut -> {
                if (SilkPrivilegedClient.launchShortcut(appContext, spec.packageName, spec.shortcutId, displayId)) {
                    true
                } else {
                    launchAppOnDisplay(spec.packageName, displayId)
                }
            }
            is GameLaunchSpec.Rom -> {
                val intent = Intent(spec.intentAction ?: Intent.ACTION_VIEW).apply {
                    spec.intentComponent?.let { cmpStr ->
                        ComponentName.unflattenFromString(cmpStr)?.let { component = it }
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)

                    when {
                        "AutoStartFile" in spec.intentExtrasKeys -> {
                            val value = spec.romUri ?: spec.resolvedFilePath
                            if (!value.isNullOrBlank()) putExtra("AutoStartFile", value)
                        }
                        "game_uri" in spec.intentExtrasKeys -> {
                            val value = spec.romUri ?: spec.resolvedFilePath
                            if (!value.isNullOrBlank()) putExtra("game_uri", value)
                        }
                        "app_id" in spec.intentExtrasKeys -> {
                            val steamIdRaw = spec.resolvedFilePath?.let { path ->
                                try {
                                    File(path).takeIf { it.exists() && it.canRead() }?.readText()?.trim()
                                } catch (_: Throwable) {
                                    null
                                }
                            }
                            if (!steamIdRaw.isNullOrBlank()) {
                                val numericId = steamIdRaw.toIntOrNull()
                                if (numericId != null) putExtra("app_id", numericId)
                                else putExtra("app_id", steamIdRaw)
                                putExtra("game_source", "STEAM")
                            }
                        }
                        !spec.intentDataUri.isNullOrBlank() || !spec.romUri.isNullOrBlank() -> {
                            data = Uri.parse(spec.intentDataUri ?: spec.romUri)
                        }
                    }
                }
                if (SilkPrivilegedClient.startIntentOnDisplay(appContext, intent, displayId)) {
                    true
                } else {
                    try {
                        val opts = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
                        appContext.startActivity(intent, opts)
                        true
                    } catch (_: Throwable) {
                        launchAppOnDisplay(spec.playerPackage, displayId)
                    }
                }
            }
            is GameLaunchSpec.AndroidPackage -> launchAppOnDisplay(spec.packageName, displayId)
        }
    }

    fun resolveAppLabel(packageName: String): String {
        return try {
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() } ?: packageName
        } catch (_: Throwable) {
            packageName
        }
    }

    private fun queryLaunchablePackageNames(): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            pm.queryIntentActivities(intent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .filter { it != appContext.packageName }
                .toSet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun queryAggregatedUsage(nowWall: Long): Map<String, UsageStats> {
        val usm = usageStatsManager ?: return emptyMap()
        return try {
            val start = (nowWall - USAGE_AGGREGATE_LOOKBACK_MS).coerceAtLeast(0L)
            usm.queryAndAggregateUsageStats(start, nowWall) ?: emptyMap()
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun queryShortcutEventTimestamps(
        catalogByPkg: Map<String, List<ShortcutCatalogEntry>>,
        nowWall: Long
    ): Map<String, Long> {
        val usm = usageStatsManager ?: return emptyMap()
        if (catalogByPkg.isEmpty()) return emptyMap()
        val latest = mutableMapOf<String, Long>()
        return try {
            val start = (nowWall - RECENT_LOOKBACK_MS).coerceAtLeast(0L)
            val events = usm.queryEvents(start, nowWall) ?: return emptyMap()
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val pkg = event.packageName ?: continue
                val pkgEntries = catalogByPkg[pkg] ?: continue
                when (event.eventType) {
                    UsageEvents.Event.SHORTCUT_INVOCATION -> {
                        val scId = event.shortcutId ?: continue
                        val canonical = CocoonShortcutParser.canonicalizeShortcutId(scId)
                        val match = pkgEntries.firstOrNull {
                            it.shortcutId.equals(scId, ignoreCase = true) ||
                                it.canonicalShortcutId.equals(canonical, ignoreCase = true)
                        } ?: continue
                        val key = "shortcut:${match.cocoonPinnedStem.lowercase(Locale.ROOT)}"
                        if (event.timeStamp >= (latest[key] ?: 0L)) {
                            latest[key] = event.timeStamp
                        }
                    }
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        val cls = event.className ?: continue
                        // Skip generic launcher/picker activities so only game-specific activities match
                        if (pkgEntries.size <= 1) continue
                        val match = CocoonShortcutMatcher.matchShortcut(
                            entries = pkgEntries,
                            runtimeClues = emptyList(),
                            lastWindowClassName = cls,
                            recentUsageShortcutId = null
                        ) ?: continue
                        val key = "shortcut:${match.cocoonPinnedStem.lowercase(Locale.ROOT)}"
                        if (event.timeStamp >= (latest[key] ?: 0L)) {
                            latest[key] = event.timeStamp
                        }
                    }
                }
            }
            latest
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun loadPersistedEntries() {
        if (!ledgerFile.exists()) return
        try {
            val arr = JSONArray(ledgerFile.readText(Charsets.UTF_8))
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("game_key").takeIf { it.isNotBlank() } ?: continue
                val pkg = obj.optString("pkg").takeIf { it.isNotBlank() } ?: continue
                val kind = obj.optString("kind").ifBlank { "shortcut" }
                val scId = obj.optString("shortcut_id").takeIf { it.isNotBlank() }
                val stem = obj.optString("pinned_stem").takeIf { it.isNotBlank() }
                persistedEntries[key] = PersistedRecentEntry(
                    gameKey = key,
                    kind = kind,
                    packageName = pkg,
                    shortcutId = scId,
                    pinnedStem = stem,
                    title = obj.optString("title").ifBlank { scId ?: pkg },
                    subtitle = obj.optString("subtitle").ifBlank { pkg },
                    platformBadge = obj.optString("badge").ifBlank { if (kind == "shortcut") "Raccourci" else "Android" },
                    lastPlayedMs = obj.optLong("ts", 0L)
                )
            }
        } catch (_: Throwable) {
        }
    }

    private fun savePersistedEntries() {
        try {
            val arr = JSONArray()
            persistedEntries.values
                .sortedByDescending { it.lastPlayedMs }
                .take(40)
                .forEach { p ->
                    arr.put(
                        JSONObject()
                            .put("game_key", p.gameKey)
                            .put("kind", p.kind)
                            .put("pkg", p.packageName)
                            .put("shortcut_id", p.shortcutId ?: JSONObject.NULL)
                            .put("pinned_stem", p.pinnedStem ?: JSONObject.NULL)
                            .put("title", p.title)
                            .put("subtitle", p.subtitle)
                            .put("badge", p.platformBadge)
                            .put("ts", p.lastPlayedMs)
                    )
                }
            ledgerFile.writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "RecentRepo"
        private const val RECENT_LEDGER_FILE = "silk_recent_games.json"
        private const val RECENT_LOOKBACK_MS = 14L * 24 * 60 * 60 * 1000L
        private const val USAGE_AGGREGATE_LOOKBACK_MS = 90L * 24 * 60 * 60 * 1000L
        private const val MAX_DEFAULT_PINNED = 8

        private val DEFAULT_PINNED_PRIORITY = listOf(
            "com.android.chrome",
            "org.mozilla.firefox",
            "com.brave.browser",
            "com.discord",
            "com.google.android.youtube",
            "org.smarttube.stable",
            "com.spotify.music",
            "com.limelight",
            "com.valvesoftware.steamlink",
            "psplay.grill.com",
            "org.fossify.filemanager",
            "ru.zdevs.zarchiver",
            "com.android.vending",
            "com.netflix.mediaclient",
            "com.disney.disneyplus",
            "com.android.gallery3d",
            "com.android.settings"
        )

        private val EMULATOR_HOST_PACKAGES = setOf(
            "com.armsx2",
            "org.dolphinemu.dolphinemu",
            "app.gamenative",
            "xendroid.compose",
            "xendroid.compose.fork",
            "dev.nxnative.android.peanuts",
            "dev.asterwake.android",
            "dev.asterwake.support",
            "dev.bananative.android",
            "dev.eldennative.android",
            "io.github.maddex712.wiids",
            "org.vita3kplus.emulator",
            "org.vita3k.emulator",
            "org.azahar_emu.azahar",
            "com.retroarch.aarch64",
            "com.winlator",
            "gamehub.lite"
        )

        private val NON_GAME_UTILITY_PACKAGES = setOf(
            "com.brave.browser",
            "com.discord",
            "org.smarttube.stable",
            "psplay.grill.com",
            "com.netflix.mediaclient",
            "com.disney.disneyplus",
            "com.zhiliaoapp.musically",
            "com.pinterest",
            "com.dualmusic.thor",
            "org.fossify.filemanager",
            "ru.zdevs.zarchiver",
            "com.stormpanda.betterdualscreenassistant",
            "com.moonbench.bifrost",
            "com.thorguard.app",
            "rip.moth.cocoonshell",
            "com.aegis.overlay",
            "com.thor.silkoverlay"
        )

        fun resolveSecondaryDisplayId(context: Context): Int? {
            return try {
                val dm = context.getSystemService(DisplayManager::class.java) ?: return null
                dm.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }?.displayId
            } catch (_: Throwable) {
                null
            }
        }
    }
}
