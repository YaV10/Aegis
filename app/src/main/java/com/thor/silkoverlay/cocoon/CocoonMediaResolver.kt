package com.thor.silkoverlay.cocoon

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.util.Locale

/**
 * Resolves Cocoon downloaded media (hero, logo, icon, dock_icon, screenshots) directly
 * from the configured Cocoon folder (`downloaded_media/`, requires MANAGE_EXTERNAL_STORAGE because of .nomedia).
 */
class CocoonMediaResolver(
    initialRoot: File = defaultCocoonRoot()
) {
    @Volatile
    private var cocoonRoot: File = initialRoot
    @Volatile
    private var frontendType: FrontendType = FrontendType.COCOON
    private val validExtensions = setOf("png", "webp", "jpg", "jpeg")

    private var cachedIndex: Map<String, Map<String, List<File>>> = emptyMap()
    private var cachedIisuIndex: IisuMediaIndex.Index? = null
    private var lastIndexTimeMs: Long = 0L
    private var lastRootModified: Long = -1L

    private fun mediaRoot(): File = File(cocoonRoot, "downloaded_media")

    fun getFrontendType(): FrontendType = frontendType

    @Synchronized
    fun configureFrontend(type: FrontendType, customPath: String?) {
        val next = when {
            !customPath.isNullOrBlank() -> File(customPath.trim())
            type == FrontendType.NONE -> defaultCocoonRoot()
            else -> File(
                defaultFolderForFrontend(
                    type,
                    Environment.getExternalStorageDirectory().absolutePath
                )
            )
        }
        if (frontendType != type || next.path != cocoonRoot.path) {
            frontendType = type
            cocoonRoot = next
            cachedIndex = emptyMap()
            cachedIisuIndex = null
            lastIndexTimeMs = 0L
            lastRootModified = -1L
        }
    }

    @Synchronized
    fun setCocoonRoot(path: String?) {
        configureFrontend(frontendType, path)
    }

    fun hasReadableCocoonFolder(): Boolean {
        return try {
            cocoonRoot.exists() && cocoonRoot.isDirectory && cocoonRoot.canRead()
        } catch (_: Throwable) {
            false
        }
    }

    fun hasValidCocoonContent(): Boolean {
        return try {
            when (frontendType) {
                FrontendType.NONE -> true
                FrontendType.COCOON -> hasReadableCocoonFolder() && (mediaRoot().isDirectory || getLaunchDebugLogFile().isFile)
                FrontendType.ES_DE -> hasReadableCocoonFolder() &&
                    (File(cocoonRoot, "downloaded_media").isDirectory || File(cocoonRoot, "gamelists").isDirectory)
                FrontendType.IISU -> hasReadableCocoonFolder() &&
                    (File(cocoonRoot, "assets/media").isDirectory || File(cocoonRoot, "assets").isDirectory)
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun loadEsDeRecentGames(maxItems: Int = 18): List<EsDeGameEntry> {
        if (frontendType != FrontendType.ES_DE) return emptyList()
        val gamelistsDir = File(cocoonRoot, "gamelists")
        if (!gamelistsDir.isDirectory || !gamelistsDir.canRead()) return emptyList()
        val all = mutableListOf<EsDeGameEntry>()
        val sysDirs = gamelistsDir.listFiles { f -> f.isDirectory } ?: return emptyList()
        for (sysDir in sysDirs) {
            val xmlFile = File(sysDir, "gamelist.xml")
            if (!xmlFile.isFile || !xmlFile.canRead()) continue
            try {
                val parsed = EsDeGamelistParser.parseGamelistXml(xmlFile.readText(), sysDir.name)
                all.addAll(parsed.filter { it.lastPlayedMs > 0L })
            } catch (_: Throwable) {
            }
        }
        return all.sortedByDescending { it.lastPlayedMs }.take(maxItems)
    }

    fun getLaunchDebugLogFile(): File = File(cocoonRoot, "launch_debug.log")

    fun getCocoonRoot(): File = cocoonRoot

    fun listPinnedStemsForPackage(packageName: String): List<String> {
        val index = getOrBuildIndex()
        if (index.isEmpty() || packageName.isBlank()) return emptyList()
        val pkgPrefix = "pinned_${CocoonShortcutParser.sanitizeForCocoonPinned(packageName)}_".lowercase(Locale.ROOT)
        val stems = LinkedHashSet<String>()
        for (typeMap in index.values) {
            for (files in typeMap.values) {
                for (f in files) {
                    val stem = f.nameWithoutExtension
                    if (stem.lowercase(Locale.ROOT).startsWith(pkgPrefix)) {
                        stems.add(stem)
                    }
                }
            }
        }
        return stems.toList()
    }

    fun listAllPinnedStemsLower(): Set<String> {
        val index = getOrBuildIndex()
        if (index.isEmpty()) return emptySet()
        val stems = LinkedHashSet<String>()
        for (typeMap in index.values) {
            for (files in typeMap.values) {
                for (f in files) {
                    val stem = f.nameWithoutExtension.lowercase(Locale.ROOT)
                    if (stem.startsWith("pinned_")) {
                        stems.add(stem)
                    }
                }
            }
        }
        return stems
    }

    /**
     * Returns lowercase stems for native Android games scraped by Cocoon
     * (files in android_app/hero or android_app/logo that aren't `pinned_*`).
     */
    fun listCocoonAndroidGameStemsLower(): Set<String> {
        val index = getOrBuildIndex()
        val androidMap = index["android_app"] ?: return emptySet()
        val stems = LinkedHashSet<String>()
        for (type in listOf("hero", "logo")) {
            val files = androidMap[type] ?: continue
            for (f in files) {
                val stem = f.nameWithoutExtension.lowercase(Locale.ROOT)
                if (!stem.startsWith("pinned_")) {
                    stems.add(stem)
                }
            }
        }
        return stems
    }

    fun resolveMedia(
        platformSlug: String?,
        romStem: String?,
        gameTitle: String?,
        packageName: String?,
        pinnedStem: String? = null
    ): CocoonMediaPaths {
        return when (frontendType) {
            FrontendType.NONE -> CocoonMediaPaths()
            FrontendType.IISU -> resolveIisuMedia(platformSlug, romStem, gameTitle, packageName)
            FrontendType.ES_DE -> resolveEsDeMedia(platformSlug, romStem, gameTitle, packageName)
            FrontendType.COCOON -> resolveCocoonMedia(platformSlug, romStem, gameTitle, packageName, pinnedStem)
        }
    }

    @Synchronized
    private fun getOrBuildIisuIndex(): IisuMediaIndex.Index {
        val now = SystemClock.uptimeMillis()
        val modified = cocoonRoot.lastModified()
        val existing = cachedIisuIndex
        if (existing != null && now - lastIndexTimeMs < INDEX_TTL_MS && modified == lastRootModified) {
            return existing
        }
        val built = IisuMediaIndex.build(cocoonRoot)
        cachedIisuIndex = built
        lastIndexTimeMs = now
        lastRootModified = modified
        return built
    }

    private fun resolveIisuMedia(
        platformSlug: String?,
        romStem: String?,
        gameTitle: String?,
        packageName: String?
    ): CocoonMediaPaths {
        val idx = getOrBuildIisuIndex()
        if (!packageName.isNullOrBlank()) {
            idx.appsByPackage[packageName.lowercase(Locale.ROOT)]?.let { bundle ->
                return CocoonMediaPaths(
                    heroFile = bundle.heroFile,
                    logoFile = bundle.logoFile,
                    iconFile = bundle.iconFile,
                    matchedPlatform = bundle.platform ?: "android_app"
                )
            }
        }
        val slug = CocoonPlatformNames.normalizeSlug(platformSlug)
        val candidates = buildCandidateKeys(romStem, gameTitle, packageName, null)
        for (key in candidates) {
            if (slug != null) {
                idx.romsByStem["$slug::$key"]?.let { bundle ->
                    return CocoonMediaPaths(bundle.heroFile, bundle.logoFile, bundle.iconFile, bundle.platform ?: slug)
                }
            }
            idx.romsByStem[key]?.let { bundle ->
                return CocoonMediaPaths(bundle.heroFile, bundle.logoFile, bundle.iconFile, bundle.platform)
            }
        }
        val strippedCandidates = candidates.map { stripRegionTags(it) }.filter { it.length >= 3 }
        for (sKey in strippedCandidates) {
            val match = idx.romsByStem.entries.firstOrNull { (k, _) ->
                val stemPart = k.substringAfter("::")
                stripRegionTags(stemPart) == sKey
            }?.value
            if (match != null) {
                return CocoonMediaPaths(match.heroFile, match.logoFile, match.iconFile, match.platform)
            }
        }
        return CocoonMediaPaths()
    }

    private fun resolveEsDeMedia(
        platformSlug: String?,
        romStem: String?,
        gameTitle: String?,
        packageName: String?
    ): CocoonMediaPaths {
        val index = getOrBuildIndex()
        if (index.isEmpty()) return CocoonMediaPaths()
        val orderedPlatforms = buildCandidatePlatforms(platformSlug, index.keys)
        val candidateKeys = buildCandidateKeys(romStem, gameTitle, packageName, null)
        if (candidateKeys.isEmpty()) return CocoonMediaPaths()

        val heroMatch = findFirstMatch(
            index, orderedPlatforms, candidateKeys,
            listOf("fanart", "miximages", "screenshots", "titlescreens"),
            allowBarePinnedPrefix = false
        )
        val logoMatch = findFirstMatch(
            index, orderedPlatforms, candidateKeys,
            listOf("marquees"),
            allowBarePinnedPrefix = false
        )
        val iconMatch = findFirstMatch(
            index, orderedPlatforms, candidateKeys,
            listOf("covers", "miximages", "screenshots"),
            allowBarePinnedPrefix = false
        )
        val matchedPlatform = heroMatch?.first ?: logoMatch?.first ?: iconMatch?.first
        return CocoonMediaPaths(
            heroFile = heroMatch?.second,
            logoFile = logoMatch?.second,
            iconFile = iconMatch?.second,
            matchedPlatform = matchedPlatform
        )
    }

    private fun resolveCocoonMedia(
        platformSlug: String?,
        romStem: String?,
        gameTitle: String?,
        packageName: String?,
        pinnedStem: String? = null
    ): CocoonMediaPaths {
        val index = getOrBuildIndex()
        if (index.isEmpty()) return CocoonMediaPaths()

        val orderedPlatforms = buildCandidatePlatforms(platformSlug, index.keys)
        val candidateKeys = buildCandidateKeys(romStem, gameTitle, packageName, pinnedStem)
        if (candidateKeys.isEmpty()) return CocoonMediaPaths()

        // Allow bare `pinned_<pkg>` prefix matching ONLY when strictly 1 distinct stem exists
        val allowBarePinnedPrefix = if (pinnedStem.isNullOrBlank() && !packageName.isNullOrBlank()) {
            val stems = listPinnedStemsForPackage(packageName)
            stems.map { it.lowercase(Locale.ROOT) }.distinct().size == 1
        } else {
            false
        }

        val heroMatch = findFirstMatch(
            index, orderedPlatforms, candidateKeys,
            listOf("hero", "screenshot_gameplay", "screenshot_title"),
            allowBarePinnedPrefix
        )
        val logoMatch = findFirstMatch(
            index, orderedPlatforms, candidateKeys,
            listOf("logo"),
            allowBarePinnedPrefix
        )
        val iconMatch = findFirstMatch(
            index, orderedPlatforms, candidateKeys,
            listOf("icon", "dock_icon"),
            allowBarePinnedPrefix
        )

        val matchedPlatform = heroMatch?.first ?: logoMatch?.first ?: iconMatch?.first
        return CocoonMediaPaths(
            heroFile = heroMatch?.second,
            logoFile = logoMatch?.second,
            iconFile = iconMatch?.second,
            matchedPlatform = matchedPlatform
        )
    }

    @Synchronized
    private fun getOrBuildIndex(): Map<String, Map<String, List<File>>> {
        val currentMediaRoot = mediaRoot()
        if (!currentMediaRoot.exists() || !currentMediaRoot.canRead()) {
            cachedIndex = emptyMap()
            return cachedIndex
        }
        val now = SystemClock.uptimeMillis()
        val modified = currentMediaRoot.lastModified()
        if (cachedIndex.isNotEmpty() && now - lastIndexTimeMs < INDEX_TTL_MS && modified == lastRootModified) {
            return cachedIndex
        }

        val built = mutableMapOf<String, MutableMap<String, MutableList<File>>>()
        val platformDirs = currentMediaRoot.listFiles { f -> f.isDirectory } ?: emptyArray()
        for (pDir in platformDirs) {
            val platformKey = pDir.name.lowercase(Locale.ROOT)
            val subMap = mutableMapOf<String, MutableList<File>>()
            val typeDirs = pDir.listFiles { f -> f.isDirectory } ?: continue
            for (tDir in typeDirs) {
                val typeKey = tDir.name.lowercase(Locale.ROOT)
                val files = tDir.listFiles { f ->
                    f.isFile && f.extension.lowercase(Locale.ROOT) in validExtensions
                }?.toList() ?: continue
                if (files.isNotEmpty()) {
                    subMap[typeKey] = files.toMutableList()
                }
            }
            if (subMap.isNotEmpty()) {
                built[platformKey] = subMap
            }
        }

        cachedIndex = built
        lastIndexTimeMs = now
        lastRootModified = modified
        return cachedIndex
    }

    private fun buildCandidatePlatforms(platformSlug: String?, available: Set<String>): List<String> {
        val result = LinkedHashSet<String>()
        val normalized = CocoonPlatformNames.normalizeSlug(platformSlug)
        if (normalized != null) {
            result.add(normalized)
            when (normalized) {
                "n3ds" -> result.add("3ds")
                "windows" -> result.add("steam")
                "android_app" -> result.add("android")
            }
        }
        if ("android_app" in available) result.add("android_app")
        available.sorted().forEach { result.add(it) }
        return result.filter { it in available }
    }

    private fun buildCandidateKeys(
        romStem: String?,
        gameTitle: String?,
        packageName: String?,
        pinnedStem: String?
    ): List<String> {
        val exact = LinkedHashSet<String>()
        if (!pinnedStem.isNullOrBlank()) {
            exact.add(pinnedStem.trim().lowercase(Locale.ROOT))
        }
        if (!romStem.isNullOrBlank()) {
            exact.add(romStem.trim().lowercase(Locale.ROOT))
            exact.add(romStem.trim().replace(':', '_').lowercase(Locale.ROOT))
        }
        if (!gameTitle.isNullOrBlank()) {
            exact.add(gameTitle.trim().lowercase(Locale.ROOT))
            exact.add(gameTitle.trim().replace(':', '_').lowercase(Locale.ROOT))
        }
        if (!packageName.isNullOrBlank()) {
            val sanitized = CocoonShortcutParser.sanitizeForCocoonPinned(packageName.trim()).lowercase(Locale.ROOT)
            exact.add(sanitized)
            exact.add("pinned_$sanitized")
        }
        return exact.toList()
    }

    private fun findFirstMatch(
        index: Map<String, Map<String, List<File>>>,
        orderedPlatforms: List<String>,
        candidateKeys: List<String>,
        preferredTypes: List<String>,
        allowBarePinnedPrefix: Boolean
    ): Pair<String, File>? {
        val strippedKeys = candidateKeys
            .filterNot { it.startsWith("pinned_") }
            .map { stripRegionTags(it) }
            .filter { it.length >= 3 }
            .distinct()

        for (type in preferredTypes) {
            for (platform in orderedPlatforms) {
                val files = index[platform]?.get(type) ?: continue
                // Pass 1: exact stem match (puts explicit pinnedStem first)
                for (key in candidateKeys) {
                    val exact = files.firstOrNull {
                        it.nameWithoutExtension.lowercase(Locale.ROOT) == key
                    }
                    if (exact != null) return platform to exact
                }
                // Pass 2: bare `pinned_<pkg>` prefix match ONLY when strictly 1 distinct stem exists
                if (allowBarePinnedPrefix) {
                    for (key in candidateKeys) {
                        if (key.startsWith("pinned_")) {
                            val prefixed = files.firstOrNull {
                                it.nameWithoutExtension.lowercase(Locale.ROOT).startsWith("${key}_")
                            }
                            if (prefixed != null) return platform to prefixed
                        }
                    }
                }
                // Pass 3: region-stripped exact match (e.g. without "(Europe, Australia)")
                for (sKey in strippedKeys) {
                    val fuzzy = files.firstOrNull {
                        stripRegionTags(it.nameWithoutExtension.lowercase(Locale.ROOT)) == sKey
                    }
                    if (fuzzy != null) return platform to fuzzy
                }
            }
        }
        return null
    }

    private fun stripRegionTags(raw: String): String {
        return raw
            .replace(REGION_TAG_REGEX, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    companion object {
        private const val INDEX_TTL_MS = 30_000L
        private val REGION_TAG_REGEX = Regex("""(\([^)]*\)|\[[^\]]*])""")
        private val SAFE_VOLUME_REGEX = Regex("""^[A-Za-z0-9._-]+$""")

        fun defaultCocoonRoot(): File = File(Environment.getExternalStorageDirectory(), "Cocoon")

        fun resolveTreeUriToPath(
            treeDocId: String?,
            primaryExternalDir: String = "/storage/emulated/0"
        ): String? {
            val clean = treeDocId?.trim().orEmpty()
            val colonIdx = clean.indexOf(':')
            if (colonIdx <= 0) return null
            val volume = clean.substring(0, colonIdx)
            val rel = clean.substring(colonIdx + 1).trim('/')
            return if (volume.equals("primary", ignoreCase = true)) {
                val base = primaryExternalDir.trimEnd('/')
                if (rel.isEmpty()) base else "$base/$rel"
            } else if (SAFE_VOLUME_REGEX.matches(volume)) {
                if (rel.isEmpty()) "/storage/$volume" else "/storage/$volume/$rel"
            } else {
                null
            }
        }

        fun isStorageAccessGranted(): Boolean {
            return try {
                Environment.isExternalStorageManager()
            } catch (_: Throwable) {
                false
            }
        }
    }
}

/**
 * Memory-bounded LRU bitmap loader for Cocoon hero, logo, and icon assets.
 */
object CocoonBitmapLoader {
    private const val MAX_CACHE_BYTES = 18 * 1024 * 1024 // 18 MB
    private val cache = object : LruCache<String, ImageBitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return value.width * value.height * 4
        }
    }

    fun loadImageBitmap(file: File?, maxWidth: Int, maxHeight: Int): ImageBitmap? {
        if (file == null || !file.exists() || !file.canRead()) return null
        val cacheKey = "${file.absolutePath}|${file.lastModified()}|${maxWidth}x${maxHeight}"
        cache.get(cacheKey)?.let { return it }

        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxWidth * 2 ||
                bounds.outHeight / sampleSize > maxHeight * 2
            ) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            val imageBitmap = decoded.asImageBitmap()
            cache.put(cacheKey, imageBitmap)
            imageBitmap
        } catch (_: Throwable) {
            null
        }
    }

    fun loadArgbBitmap(file: File?, maxSize: Int): Bitmap? {
        if (file == null || !file.exists() || !file.canRead()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxSize * 2 ||
                bounds.outHeight / sampleSize > maxSize * 2
            ) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }
}
