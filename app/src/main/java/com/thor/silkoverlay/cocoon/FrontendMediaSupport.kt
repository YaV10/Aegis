package com.thor.silkoverlay.cocoon

import androidx.annotation.StringRes
import com.thor.silkoverlay.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

enum class FrontendType(
    val id: String,
    @StringRes val labelRes: Int
) {
    COCOON("cocoon", R.string.frontend_cocoon),
    ES_DE("es_de", R.string.frontend_esde),
    IISU("iisu", R.string.frontend_iisu),
    NONE("none", R.string.frontend_none);

    companion object {
        fun fromId(id: String?): FrontendType =
            entries.firstOrNull { it.id == id } ?: COCOON
    }
}

fun defaultFolderForFrontend(
    type: FrontendType,
    primaryExternalDir: String = "/storage/emulated/0"
): String {
    val base = primaryExternalDir.trimEnd('/')
    return when (type) {
        FrontendType.COCOON -> "$base/Cocoon"
        FrontendType.ES_DE -> "$base/ES-DE"
        FrontendType.IISU -> "$base/Android/media/com.iisulauncher/iiSULauncher"
        FrontendType.NONE -> ""
    }
}

data class EsDeGameEntry(
    val systemSlug: String,
    val romPath: String,
    val romStem: String,
    val title: String,
    val lastPlayedMs: Long,
    val playtimeMs: Long
)

object EsDeGamelistParser {
    private val GAME_BLOCK_REGEX = Regex("""<game\b[^>]*>(.*?)</game>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val PATH_REGEX = Regex("""<path>(.*?)</path>""", RegexOption.IGNORE_CASE)
    private val NAME_REGEX = Regex("""<name>(.*?)</name>""", RegexOption.IGNORE_CASE)
    private val LASTPLAYED_REGEX = Regex("""<lastplayed>(.*?)</lastplayed>""", RegexOption.IGNORE_CASE)
    private val PLAYTIME_REGEX = Regex("""<playtime>(.*?)</playtime>""", RegexOption.IGNORE_CASE)

    fun parseGamelistXml(xml: String, systemSlug: String): List<EsDeGameEntry> {
        if (xml.isBlank()) return emptyList()
        val sdf = SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.US)
        val out = mutableListOf<EsDeGameEntry>()
        for (match in GAME_BLOCK_REGEX.findAll(xml)) {
            val block = match.groupValues[1]
            val rawPath = PATH_REGEX.find(block)?.groupValues?.get(1)?.trim()?.let(::decodeXml) ?: continue
            val stem = rawPath.substringAfterLast('/').substringBeforeLast('.').trim()
            if (stem.isEmpty()) continue
            val title = NAME_REGEX.find(block)?.groupValues?.get(1)?.trim()?.let(::decodeXml)
                ?.takeIf { it.isNotEmpty() } ?: stem
            val lastPlayedRaw = LASTPLAYED_REGEX.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val lastPlayedMs = if (lastPlayedRaw.length >= 15) {
                try {
                    sdf.parse(lastPlayedRaw.substring(0, 15))?.time ?: 0L
                } catch (_: Throwable) {
                    0L
                }
            } else 0L
            val playtimeMinutes = PLAYTIME_REGEX.find(block)?.groupValues?.get(1)?.trim()?.toLongOrNull() ?: 0L
            out.add(
                EsDeGameEntry(
                    systemSlug = systemSlug.lowercase(Locale.ROOT),
                    romPath = rawPath,
                    romStem = stem,
                    title = title,
                    lastPlayedMs = lastPlayedMs,
                    playtimeMs = (playtimeMinutes.coerceAtLeast(0L)) * 60_000L
                )
            )
        }
        return out
    }

    private fun decodeXml(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
}

data class IisuMediaBundle(
    val heroFile: File? = null,
    val logoFile: File? = null,
    val iconFile: File? = null,
    val platform: String? = null
)

object IisuMediaIndex {
    private val VALID_EXTS = setOf("png", "webp", "jpg", "jpeg")

    data class Index(
        val romsByStem: Map<String, IisuMediaBundle>,
        val appsByPackage: Map<String, IisuMediaBundle>
    )

    fun build(iisuRoot: File): Index {
        val roms = mutableMapOf<String, IisuMediaBundle>()
        val apps = mutableMapOf<String, IisuMediaBundle>()

        val romsDir = File(iisuRoot, "assets/media/roms")
        if (romsDir.isDirectory && romsDir.canRead()) {
            val consoleDirs = romsDir.listFiles { f -> f.isDirectory } ?: emptyArray()
            for (consoleDir in consoleDirs) {
                val consoleSlug = consoleDir.name.lowercase(Locale.ROOT)
                scanLeafAssetDirs(consoleDir, maxDepth = 4) { leafDir, bundle ->
                    val key = leafDir.name.lowercase(Locale.ROOT)
                    val full = bundle.copy(platform = consoleSlug)
                    roms.putIfAbsent("$consoleSlug::$key", full)
                    roms.putIfAbsent(key, full)
                }
            }
        }

        val appsDir = File(iisuRoot, "assets/media/android/apps")
        if (appsDir.isDirectory && appsDir.canRead()) {
            scanLeafAssetDirs(appsDir, maxDepth = 3) { leafDir, bundle ->
                val pkgKey = leafDir.name.lowercase(Locale.ROOT)
                apps.putIfAbsent(pkgKey, bundle.copy(platform = "android_app"))
            }
        }

        return Index(romsByStem = roms, appsByPackage = apps)
    }

    private fun scanLeafAssetDirs(
        dir: File,
        maxDepth: Int,
        onFound: (File, IisuMediaBundle) -> Unit
    ) {
        if (maxDepth < 0 || !dir.isDirectory || !dir.canRead()) return
        val children = dir.listFiles() ?: return
        var heroFile: File? = null
        var slideFile: File? = null
        var logoFile: File? = null
        var iconFile: File? = null
        val subDirs = mutableListOf<File>()

        for (child in children) {
            if (child.isDirectory) {
                subDirs.add(child)
            } else if (child.isFile && child.extension.lowercase(Locale.ROOT) in VALID_EXTS) {
                val stem = child.nameWithoutExtension.lowercase(Locale.ROOT)
                when {
                    stem == "title" && logoFile == null -> logoFile = child
                    stem == "icon" && iconFile == null -> iconFile = child
                    stem.startsWith("hero") && heroFile == null -> heroFile = child
                    stem.startsWith("slide") && slideFile == null -> slideFile = child
                }
            }
        }

        if (heroFile != null || slideFile != null || logoFile != null || iconFile != null) {
            onFound(
                dir,
                IisuMediaBundle(
                    heroFile = heroFile ?: slideFile,
                    logoFile = logoFile,
                    iconFile = iconFile
                )
            )
            return
        }

        for (sub in subDirs) {
            scanLeafAssetDirs(sub, maxDepth - 1, onFound)
        }
    }
}
