package com.thor.silkoverlay.cocoon

import java.io.File
import java.util.Locale

data class ShortcutCatalogEntry(
    val packageName: String,
    val shortcutId: String,
    val canonicalShortcutId: String,
    val displayTitle: String,
    val cocoonPinnedStem: String,
    val titleIds: Set<String>,
    val slugTokens: Set<String>,
    val intentAction: String?,
    val intentComponentClass: String?,
    val shortcutValues: Map<String, String> = emptyMap(),
    val timestampMs: Long = 0L,
    val dynamicRank: Int? = null,
    val isDynamic: Boolean = false,
    val isPinned: Boolean = false,
    val hasRecentAlias: Boolean = false
)

/**
 * Pure Kotlin parser & matcher that maps running Android shortcut-based emulators
 * (Peanuts Native / Switch, Asterwake / Switch 2, WiiDS / Wii, Vita3K+ / PS Vita, etc.)
 * to their exact Cocoon `pinned_<pkg>_<id>` media stem and display title.
 */
object CocoonShortcutParser {
    private val SANITIZE_REGEX = Regex("[^A-Za-z0-9-]")
    private val SHORTCUT_START_REGEX = Regex("""ShortcutInfo\s*\{id=([^,\}]+?)(?:,\s*flags=|,|\})""")
    private val FLAGS_TAG_REGEX = Regex("""flags=0x[0-9A-Fa-f]+\s*\[([^\]]*)\]""")
    private val RANK_TS_REGEX = Regex("""rank=(\d+),\s*timestamp=(\d+)""")
    private val PACKAGE_REGEX = Regex("""^\s*packageName=([A-Za-z0-9_.]+)""")
    private val SHORT_LABEL_REGEX = Regex("""^\s*shortLabel=(.*),\s*resId=""")
    private val LONG_LABEL_REGEX = Regex("""^\s*longLabel=(.*),\s*resId=""")
    private val PLAY_IN_EMU_REGEX = Regex("""^Play\s+(.+?)\s+in\s+[A-Za-z0-9_+.-]+\s*$""", RegexOption.IGNORE_CASE)
    private val INTENT_ACT_REGEX = Regex("""act=([^\s\}\]]+)""")
    private val INTENT_CMP_REGEX = Regex("""cmp=([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)""")
    private val BUNDLE_REGEX = Regex("""PersistableBundle\[\{([^\}]*)\}\]""")
    private val HEX_TITLE_ID_REGEX = Regex("""\b(0[14]00[0-9A-Fa-f]{12})\b""")
    private val VITA_TITLE_ID_REGEX = Regex("""\b(PCS[A-Z][0-9]{5})\b""")
    private val RECENT_PREFIX_REGEX = Regex("""^recent-([0-9A-Fa-f]{16})$""", RegexOption.IGNORE_CASE)

    fun sanitizeForCocoonPinned(raw: String): String {
        return raw.replace(SANITIZE_REGEX, "_")
    }

    fun canonicalizeShortcutId(shortcutId: String): String {
        val recentMatch = RECENT_PREFIX_REGEX.matchEntire(shortcutId.trim())
        if (recentMatch != null) {
            return "game-${recentMatch.groupValues[1].uppercase(Locale.ROOT)}"
        }
        return shortcutId.trim()
    }

    fun buildPinnedStem(packageName: String, canonicalShortcutId: String): String {
        return "pinned_${sanitizeForCocoonPinned(packageName)}_${sanitizeForCocoonPinned(canonicalShortcutId)}"
    }

    fun parseDumpsysOutput(dump: String): List<ShortcutCatalogEntry> {
        if (dump.isBlank()) return emptyList()
        val entries = mutableListOf<ShortcutCatalogEntry>()

        var currentId: String? = null
        var currentPkg: String? = null
        var currentShortLabel: String? = null
        var currentLongLabel: String? = null
        var currentIntentAction: String? = null
        var currentIntentCmp: String? = null
        var currentTimestampMs = 0L
        var currentRank: Int? = null
        var currentIsDynamic = false
        var currentIsPinned = false
        val currentBundleValues = LinkedHashMap<String, String>()

        fun flushCurrent() {
            val id = currentId ?: return
            val pkg = currentPkg ?: return
            val canonicalId = canonicalizeShortcutId(id)
            val displayTitle = chooseDisplayTitle(currentShortLabel, currentLongLabel, currentBundleValues, id)
            val pinnedStem = buildPinnedStem(pkg, canonicalId)

            val titleIds = LinkedHashSet<String>()
            val slugTokens = LinkedHashSet<String>()

            extractIdsAndSlugs(id, titleIds, slugTokens)
            extractIdsAndSlugs(canonicalId, titleIds, slugTokens)
            currentBundleValues.forEach { (k, v) ->
                if (k.equals("title_id", ignoreCase = true) || k.equals("game", ignoreCase = true) || k.equals("rom", ignoreCase = true)) {
                    extractIdsAndSlugs(v, titleIds, slugTokens)
                }
            }
            currentIntentAction?.let { act ->
                if (!act.startsWith("android.intent.action.", ignoreCase = true) && !act.endsWith(".action.PLAY", ignoreCase = true)) {
                    extractIdsAndSlugs(act.removePrefix("LAUNCH_"), titleIds, slugTokens)
                }
            }

            entries.add(
                ShortcutCatalogEntry(
                    packageName = pkg,
                    shortcutId = id,
                    canonicalShortcutId = canonicalId,
                    displayTitle = displayTitle,
                    cocoonPinnedStem = pinnedStem,
                    titleIds = titleIds,
                    slugTokens = slugTokens,
                    intentAction = currentIntentAction,
                    intentComponentClass = currentIntentCmp,
                    shortcutValues = currentBundleValues.toMap(),
                    timestampMs = currentTimestampMs,
                    dynamicRank = currentRank,
                    isDynamic = currentIsDynamic,
                    isPinned = currentIsPinned,
                    hasRecentAlias = id.startsWith("recent-", ignoreCase = true)
                )
            )

            currentId = null
            currentPkg = null
            currentShortLabel = null
            currentLongLabel = null
            currentIntentAction = null
            currentIntentCmp = null
            currentTimestampMs = 0L
            currentRank = null
            currentIsDynamic = false
            currentIsPinned = false
            currentBundleValues.clear()
        }

        for (rawLine in dump.lineSequence()) {
            val startMatch = SHORTCUT_START_REGEX.find(rawLine)
            if (startMatch != null) {
                flushCurrent()
                currentId = startMatch.groupValues[1].trim()
                FLAGS_TAG_REGEX.find(rawLine)?.let { fm ->
                    val flagsTag = fm.groupValues[1]
                    currentIsDynamic = flagsTag.contains("Dyn")
                    currentIsPinned = flagsTag.contains("Pin")
                }
                continue
            }
            if (currentId == null) continue

            // End of ShortcutInfo section when encountering another Package: or Launcher: header
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("Package:") || trimmed.startsWith("Launcher:") || trimmed.startsWith("Shortcut ")) {
                flushCurrent()
                continue
            }

            PACKAGE_REGEX.find(rawLine)?.let { currentPkg = it.groupValues[1].trim() }
            SHORT_LABEL_REGEX.find(rawLine)?.let {
                val v = it.groupValues[1].trim()
                if (v != "null" && v.isNotEmpty()) currentShortLabel = v
            }
            LONG_LABEL_REGEX.find(rawLine)?.let {
                val v = it.groupValues[1].trim()
                if (v != "null" && v.isNotEmpty()) currentLongLabel = v
            }
            RANK_TS_REGEX.find(trimmed)?.let { rm ->
                currentRank = rm.groupValues[1].toIntOrNull()
                currentTimestampMs = rm.groupValues[2].toLongOrNull() ?: 0L
            }
            if (trimmed.startsWith("intents=[")) {
                INTENT_ACT_REGEX.find(trimmed)?.let { currentIntentAction = it.groupValues[1].trim() }
                INTENT_CMP_REGEX.find(trimmed)?.let { currentIntentCmp = it.groupValues[2].trim() }
                BUNDLE_REGEX.find(trimmed)?.let { m ->
                    val inner = m.groupValues[1]
                    for (pair in inner.split(',')) {
                        val eq = pair.indexOf('=')
                        if (eq > 0) {
                            val k = pair.substring(0, eq).trim()
                            val v = pair.substring(eq + 1).trim()
                            if (k.isNotEmpty() && v.isNotEmpty()) {
                                currentBundleValues[k] = v
                            }
                        }
                    }
                }
            }
        }
        flushCurrent()

        // Deduplicate by (packageName, canonicalShortcutId) while preserving the richest title
        // AND merging recent/dynamic flags, rank, and latest timestamp from recent-* aliases.
        return entries
            .groupBy { it.packageName to it.canonicalShortcutId }
            .values
            .map { group ->
                val base = group.firstOrNull { !it.shortcutId.startsWith("recent-", ignoreCase = true) }
                    ?: group.first()
                val bestTitle = group
                    .map { it.displayTitle }
                    .firstOrNull { it.isNotBlank() && !it.startsWith("recent-", ignoreCase = true) && !it.startsWith("game-", ignoreCase = true) }
                    ?: base.displayTitle
                val maxTs = group.maxOf { it.timestampMs }
                val anyDyn = group.any { it.isDynamic }
                val anyPin = group.any { it.isPinned }
                val hasRecent = group.any { it.hasRecentAlias || it.shortcutId.startsWith("recent-", ignoreCase = true) }
                val bestDynRank = group
                    .filter { it.isDynamic || it.hasRecentAlias || it.shortcutId.startsWith("recent-", ignoreCase = true) }
                    .mapNotNull { it.dynamicRank }
                    .minOrNull()
                base.copy(
                    displayTitle = bestTitle,
                    timestampMs = maxTs,
                    dynamicRank = bestDynRank ?: base.dynamicRank,
                    isDynamic = anyDyn,
                    isPinned = anyPin,
                    hasRecentAlias = hasRecent
                )
            }
    }

    fun isLikelyGameShortcut(
        entry: ShortcutCatalogEntry,
        knownCocoonPinnedStemsLower: Set<String>
    ): Boolean {
        if (entry.cocoonPinnedStem.lowercase(Locale.ROOT) in knownCocoonPinnedStemsLower) return true
        if (entry.titleIds.isNotEmpty()) return true
        val idLower = entry.shortcutId.lowercase(Locale.ROOT)
        if (idLower.startsWith("game-") || idLower.startsWith("recent-") || idLower.startsWith("wiids.play.")) {
            return true
        }
        val act = entry.intentAction.orEmpty()
        if (act.startsWith("LAUNCH_", ignoreCase = true) || act.endsWith(".action.PLAY", ignoreCase = true)) {
            return true
        }
        return false
    }

    /**
     * Synthesizes fallback entries for any `pinned_<sanitized_pkg>_<suffix>` media files
     * present in Cocoon's downloaded_media folder that are not currently listed in `dumpsys shortcut`
     * (for example, an unpinned or older WiiDS shortcut like `wiids_play_mkw`).
     */
    fun synthesizeFromPinnedStems(
        packageName: String,
        pinnedStems: Collection<String>,
        existingEntries: List<ShortcutCatalogEntry>
    ): List<ShortcutCatalogEntry> {
        val pkgPrefix = "pinned_${sanitizeForCocoonPinned(packageName)}_".lowercase(Locale.ROOT)
        val existingStems = existingEntries.map { it.cocoonPinnedStem.lowercase(Locale.ROOT) }.toSet()
        val extra = mutableListOf<ShortcutCatalogEntry>()

        for (stem in pinnedStems.distinct()) {
            val lower = stem.lowercase(Locale.ROOT)
            if (!lower.startsWith(pkgPrefix)) continue
            if (lower in existingStems) continue
            val suffix = stem.substring(pkgPrefix.length)
            if (suffix.isBlank()) continue

            val canonical = canonicalizeShortcutId(suffix)
            val titleIds = LinkedHashSet<String>()
            val slugTokens = LinkedHashSet<String>()
            extractIdsAndSlugs(suffix, titleIds, slugTokens)

            val prettyTitle = suffix
                .removePrefix("wiids_play_")
                .removePrefix("wiids.play.")
                .removePrefix("game-")
                .removePrefix("game_")
                .replace('_', ' ')
                .replace('-', ' ')
                .replace(Regex("""\s+"""), " ")
                .trim()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }

            extra.add(
                ShortcutCatalogEntry(
                    packageName = packageName,
                    shortcutId = suffix,
                    canonicalShortcutId = canonical,
                    displayTitle = prettyTitle.ifEmpty { suffix },
                    cocoonPinnedStem = stem,
                    titleIds = titleIds,
                    slugTokens = slugTokens,
                    intentAction = null,
                    intentComponentClass = null
                )
            )
        }
        return extra
    }

    private fun chooseDisplayTitle(
        shortLabel: String?,
        longLabel: String?,
        bundleValues: Map<String, String>,
        fallbackId: String
    ): String {
        val bundleTitle = bundleValues["game_title"]?.takeIf { it.isNotBlank() }
        val cleanShort = shortLabel?.trim()?.takeIf { it.isNotEmpty() }
        val cleanLong = longLabel?.trim()?.takeIf { it.isNotEmpty() }

        // WiiDS pattern: longLabel = "Play Retro Rewind in WiiDS", shortLabel = "Retro Rewind"
        if (cleanLong != null && PLAY_IN_EMU_REGEX.matches(cleanLong)) {
            if (cleanShort != null) return cleanShort
            return PLAY_IN_EMU_REGEX.matchEntire(cleanLong)?.groupValues?.getOrNull(1)?.trim() ?: cleanLong
        }

        // Prefer non-truncated longLabel (Peanuts truncates shortLabel with "…")
        if (cleanLong != null) return cleanLong
        if (cleanShort != null) return cleanShort
        if (bundleTitle != null) return bundleTitle
        return fallbackId
    }

    private fun extractIdsAndSlugs(raw: String, titleIds: MutableSet<String>, slugTokens: MutableSet<String>) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return

        HEX_TITLE_ID_REGEX.findAll(trimmed).forEach {
            titleIds.add(it.groupValues[1].uppercase(Locale.ROOT))
        }
        VITA_TITLE_ID_REGEX.findAll(trimmed).forEach {
            titleIds.add(it.groupValues[1].uppercase(Locale.ROOT))
        }

        val stripped = trimmed
            .removePrefix("game-")
            .removePrefix("game_")
            .removePrefix("recent-")
            .removePrefix("recent_")
            .removePrefix("wiids.play.")
            .removePrefix("wiids_play_")
            .trim()

        if (stripped.length >= 3 && !stripped.equals("play", ignoreCase = true)) {
            val lower = stripped.lowercase(Locale.ROOT)
            slugTokens.add(lower)
            // Also add underscore/hyphen normalized variant for matching filenames and activities
            if ('-' in lower) slugTokens.add(lower.replace('-', '_'))
            if ('_' in lower) slugTokens.add(lower.replace('_', '-'))
            if (' ' in lower) {
                slugTokens.add(lower.replace(' ', '_'))
                slugTokens.add(lower.replace(' ', '-'))
            }
        }
    }

    fun resolvePlatformBadge(
        packageName: String,
        entry: ShortcutCatalogEntry?,
        matchedMediaPlatform: String?
    ): String {
        val pkgLower = packageName.lowercase(Locale.ROOT)
        val hasSwitch2Id = entry?.titleIds?.any { it.startsWith("0400") } == true
        val hasSwitch1Id = entry?.titleIds?.any { it.startsWith("0100") } == true

        return when {
            pkgLower == "dev.asterwake.android" ||
                pkgLower == "dev.bananative.android" ||
                pkgLower == "dev.eldennative.android" ||
                hasSwitch2Id -> "Nintendo Switch 2"
            pkgLower == "dev.nxnative.android.peanuts" ||
                hasSwitch1Id -> "Nintendo Switch"
            pkgLower == "io.github.maddex712.wiids" -> "Nintendo Wii"
            pkgLower == "org.vita3kplus.emulator" -> "PS Vita"
            !matchedMediaPlatform.isNullOrBlank() &&
                !matchedMediaPlatform.equals("android_app", ignoreCase = true) &&
                !matchedMediaPlatform.equals("android", ignoreCase = true) ->
                CocoonPlatformNames.prettyName(matchedMediaPlatform)
            else -> "Raccourci"
        }
    }
}

object CocoonShortcutMatcher {
    private const val SCORE_EXACT_ID = 100
    private const val SCORE_SLUG_TOKEN = 60
    private const val SCORE_TITLE_MATCH = 50
    private const val REGISTERED_SHORTCUT_TIE_BONUS = 3
    private val GENERIC_CLASS_IGNORE = setOf(
        "mainactivity",
        "gameactivity",
        "gamesactivity",
        "libraryactivity",
        "emulator",
        "frontendlaunch",
        "frontendlaunchactivity",
        "modepickeractivity",
        "companionhostactivity",
        "screensetupactivity"
    )
    private val TIER_PREFIXES = listOf(
        "LIVE_D0:" to 5,
        "USAGE_RESUMED:" to 4,
        "LIVE_VIS:" to 3,
        "LIVE_WIN:" to 3,
        "LIVE_TASK:" to 2,
        "PROC_FD:" to 2,
        "RECENT_TASK:" to 1
    )

    private data class WeightedClue(
        val weight: Int,
        val lower: String,
        val upper: String,
        val normTitle: String
    )

    private fun parseWeightedClue(raw: String, defaultWeight: Int): WeightedClue? {
        if (raw.isBlank()) return null
        for ((prefix, weight) in TIER_PREFIXES) {
            if (raw.startsWith(prefix)) {
                val stripped = raw.substring(prefix.length).trim()
                if (stripped.isEmpty()) return null
                return WeightedClue(
                    weight = weight,
                    lower = stripped.lowercase(Locale.ROOT),
                    upper = stripped.uppercase(Locale.ROOT),
                    normTitle = normalizeTitleForMatch(stripped)
                )
            }
        }
        val trimmed = raw.trim()
        return WeightedClue(
            weight = defaultWeight,
            lower = trimmed.lowercase(Locale.ROOT),
            upper = trimmed.uppercase(Locale.ROOT),
            normTitle = normalizeTitleForMatch(trimmed)
        )
    }

    /**
     * Scores all candidate shortcuts for a package against live runtime clues.
     *
     * Rules:
     * - Tiered clue weights ensure live Display-0 (`LIVE_D0:`) and latest `UsageEvents.ACTIVITY_RESUMED`
     *   (`USAGE_RESUMED:`) decisively outrank stale `RECENT_TASK:` clues.
     * - Strongest signal: exact Title ID (16-hex Switch/Switch2 ID, Vita ID) or full shortcutId (+100 * tier).
     * - Medium signal: delimited slug token (e.g. `retro-rewind`, `galaxy`, `nsmbw`) (+60 * tier).
     * - Title match: normalized display title (length >= 4) inside clues (+50 * tier).
     * - Registered shortcut tie-breaker (+3) prefers active pinned/dynamic shortcuts over synthesized
     *   orphan media stems (e.g. `wiids.play.retro-rewind` over `wiids_play_mkw`).
     * - Fallback 1: `recentUsageShortcutId` from `UsageEvents.Event.SHORTCUT_INVOCATION`.
     * - Fallback 2: mono-game shortcut package (strictly 1 distinct canonical shortcutId).
     * - Otherwise returns `null` so we never falsely display the wrong game.
     */
    fun matchShortcut(
        entries: List<ShortcutCatalogEntry>,
        runtimeClues: List<String>,
        lastWindowClassName: String?,
        recentUsageShortcutId: String?
    ): ShortcutCatalogEntry? {
        if (entries.isEmpty()) return null

        val isWiids = entries.any { it.packageName == "io.github.maddex712.wiids" }
        val weightedClues = mutableListOf<WeightedClue>()

        fun addExpanded(raw: String, defaultWeight: Int) {
            val parsed = parseWeightedClue(raw, defaultWeight) ?: return
            weightedClues.add(parsed)
            if (isWiids) {
                val lower = parsed.lower
                if (lower.endsWith("com.driftdroid.android.mainactivity") ||
                    lower.contains("thorretrorewind")
                ) {
                    weightedClues.add(
                        WeightedClue(
                            weight = parsed.weight,
                            lower = "retro-rewind mkw",
                            upper = "RETRO-REWIND MKW",
                            normTitle = "retro rewind mkw"
                        )
                    )
                } else if (lower.endsWith("com.driftdroid.android.projectpluslaunchactivity")) {
                    weightedClues.add(
                        WeightedClue(
                            weight = parsed.weight,
                            lower = "project-plus",
                            upper = "PROJECT-PLUS",
                            normTitle = "project plus"
                        )
                    )
                }
            }
        }

        if (!lastWindowClassName.isNullOrBlank()) {
            addExpanded(lastWindowClassName, defaultWeight = 3)
        }
        for (clue in runtimeClues) {
            addExpanded(clue, defaultWeight = 2)
        }

        var bestEntry: ShortcutCatalogEntry? = null
        var bestScore = 0
        var tiedAtBest = false

        for (entry in entries) {
            var bestIdWeight = 0
            var bestSlugWeight = 0
            var bestTitleWeight = 0

            val idLower = entry.shortcutId.lowercase(Locale.ROOT)
            val canonLower = entry.canonicalShortcutId.lowercase(Locale.ROOT)
            val normTitle = normalizeTitleForMatch(entry.displayTitle)

            for (clue in weightedClues) {
                // 1. Exact title ID / Vita ID / shortcutId match
                if (clue.weight > bestIdWeight) {
                    val matchedTitleId = entry.titleIds.any { id -> clue.upper.contains(id) }
                    val matchedShortcutId = (idLower.length >= 5 && containsDelimited(clue.lower, idLower)) ||
                        (canonLower.length >= 5 && containsDelimited(clue.lower, canonLower))
                    if (matchedTitleId || matchedShortcutId) {
                        bestIdWeight = clue.weight
                    }
                }

                // 2. Delimited slug token match (e.g. `galaxy`, `retro-rewind`, `nsmbw`)
                if (clue.weight > bestSlugWeight && entry.slugTokens.isNotEmpty()) {
                    val slugMatched = entry.slugTokens.any { token ->
                        if (token.length < 3 || token in GENERIC_CLASS_IGNORE) return@any false
                        containsDelimited(clue.lower, token)
                    }
                    if (slugMatched) {
                        bestSlugWeight = clue.weight
                    }
                }

                // 3. Display title match (length >= 4)
                if (clue.weight > bestTitleWeight && normTitle.length >= 4) {
                    if (clue.normTitle.contains(normTitle)) {
                        bestTitleWeight = clue.weight
                    }
                }
            }

            var score = bestIdWeight * SCORE_EXACT_ID +
                bestSlugWeight * SCORE_SLUG_TOKEN +
                bestTitleWeight * SCORE_TITLE_MATCH

            // Prefer active registered shortcuts over synthesized media-only stems when a real clue matched
            if (score > 0 && (entry.isPinned || entry.isDynamic || entry.timestampMs > 0L)) {
                score += REGISTERED_SHORTCUT_TIE_BONUS
            }

            if (score > bestScore) {
                bestScore = score
                bestEntry = entry
                tiedAtBest = false
            } else if (score > 0 && score == bestScore) {
                tiedAtBest = true
            }
        }

        if (bestEntry != null && bestScore > 0 && !tiedAtBest) {
            return bestEntry
        }

        // Fallback 1: Recent UsageEvents.Event.SHORTCUT_INVOCATION
        if (!recentUsageShortcutId.isNullOrBlank()) {
            val targetCanonical = CocoonShortcutParser.canonicalizeShortcutId(recentUsageShortcutId)
            val byUsage = entries.firstOrNull {
                it.shortcutId.equals(recentUsageShortcutId, ignoreCase = true) ||
                    it.canonicalShortcutId.equals(targetCanonical, ignoreCase = true)
            }
            if (byUsage != null) return byUsage
        }

        // Fallback 2: Mono-shortcut package only (strictly 1 distinct game)
        val distinctCanonicals = entries.distinctBy { it.canonicalShortcutId.lowercase(Locale.ROOT) }
        if (distinctCanonicals.size == 1) {
            return distinctCanonicals.first()
        }

        // Multi-shortcut package with no unambiguous match: refuse to guess the wrong game
        return null
    }

    /**
     * Resolves the most recent game-specific shortcut matched across a chronological list of
     * `UsageEvents.Event.ACTIVITY_RESUMED` class names, ignoring generic menu/companion windows.
     */
    fun resolveLatestActivityMatch(
        entries: List<ShortcutCatalogEntry>,
        chronologicalActivityClasses: List<String>
    ): ShortcutCatalogEntry? {
        if (entries.isEmpty() || chronologicalActivityClasses.isEmpty()) return null
        val isWiids = entries.any { it.packageName == "io.github.maddex712.wiids" }
        var latestMatch: ShortcutCatalogEntry? = null
        for (rawCls in chronologicalActivityClasses) {
            if (rawCls.isBlank()) continue
            val shortName = rawCls.substringAfterLast('.').lowercase(Locale.ROOT)
            val isWiidsMainAlias = isWiids && rawCls.endsWith("com.driftdroid.android.MainActivity")
            if (shortName in GENERIC_CLASS_IGNORE && !isWiidsMainAlias) continue
            val matched = matchShortcut(
                entries = entries,
                runtimeClues = listOf(rawCls),
                lastWindowClassName = null,
                recentUsageShortcutId = null
            )
            if (matched != null) {
                latestMatch = matched
            }
        }
        return latestMatch
    }

    private fun containsDelimited(haystack: String, needle: String): Boolean {
        if (needle.isEmpty() || haystack.length < needle.length) return false
        var startIndex = 0
        while (startIndex <= haystack.length - needle.length) {
            val idx = haystack.indexOf(needle, startIndex)
            if (idx < 0) return false
            val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
            val afterIdx = idx + needle.length
            val afterOk = afterIdx == haystack.length || !haystack[afterIdx].isLetterOrDigit()
            if (beforeOk && afterOk) return true
            startIndex = idx + 1
        }
        return false
    }

    private fun normalizeTitleForMatch(raw: String): String {
        return raw
            .lowercase(Locale.ROOT)
            .replace(Regex("""[™®©:+\-_/.,!?'"()]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
