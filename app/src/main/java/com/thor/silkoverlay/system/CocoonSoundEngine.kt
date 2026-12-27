package com.thor.silkoverlay.system

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Environment
import android.os.SystemClock
import android.util.Log
import com.thor.silkoverlay.R
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class UiSoundEvent {
    NAVIGATE,
    SELECT,
    BACK,
    TAB_CHANGE,
    OPEN_OVERLAY,
    OPEN_MODAL,
    CLOSE_MODAL,
    SLIDER_UP,
    SLIDER_DOWN,
    TOGGLE_ON,
    TOGGLE_OFF,
    SWAP_SCREENS,
    LAUNCH,
    CONFIRM_DANGER,
    POP
}

data class CocoonSoundPack(
    val id: String,
    val name: String,
    val soundsDirPath: String?
)

/**
 * Autonomous low-latency UI sound engine.
 *
 * Uses Aegis's built-in synthesized multi-harmonic PCM WAV console SFX by default
 * (zero dependency on any external app APK), with optional support for user-installed
 * sound packs under `/sdcard/Aegis/sounds/` or `/sdcard/Cocoon/assets/sounds/`.
 */
class CocoonSoundEngine(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val loaderExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "AegisSfxLoader").apply { isDaemon = true }
    }

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                // USAGE_GAME routes directly to STREAM_MUSIC so SFX stay audible
                // even in Vibrate/Silent/DND mode, without requesting audio focus.
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val loadedSoundIds = ConcurrentHashMap<UiSoundEvent, Int>()
    private val readySampleIds = ConcurrentHashMap.newKeySet<Int>()
    private val allAllocatedIds = mutableListOf<Int>()
    private val lastPlayedAtMs = ConcurrentHashMap<UiSoundEvent, Long>()
    private val sfxCacheDir = File(appContext.cacheDir, "aegis_sfx_v1")

    @Volatile
    private var enabled: Boolean = true

    @Volatile
    private var loadedPackId: String? = null

    @Volatile
    private var released: Boolean = false

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                readySampleIds.add(sampleId)
            } else {
                Log.w(TAG, "SoundPool decode failed sampleId=$sampleId status=$status")
            }
        }
    }

    fun configure(enabled: Boolean, packId: String) {
        this.enabled = enabled
        val safePackId = normalizePackId(packId)
        if (safePackId == loadedPackId) return
        loadedPackId = safePackId
        loaderExecutor.execute {
            if (!released) {
                loadPackSync(safePackId)
            }
        }
    }

    fun play(event: UiSoundEvent, forcePreview: Boolean = false) {
        if (released) return
        if (!enabled && !forcePreview) return
        if (!forcePreview) {
            val streamVol = try {
                audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1
            } catch (_: Throwable) {
                1
            }
            if (streamVol <= 0) return
        }

        val now = SystemClock.uptimeMillis()
        val throttleMs = when (event) {
            UiSoundEvent.SLIDER_UP, UiSoundEvent.SLIDER_DOWN -> SLIDER_THROTTLE_MS
            UiSoundEvent.NAVIGATE -> NAVIGATE_THROTTLE_MS
            else -> 0L
        }
        if (throttleMs > 0L) {
            val prev = lastPlayedAtMs[event] ?: 0L
            if (now - prev < throttleMs) return
        }
        lastPlayedAtMs[event] = now

        val soundId = loadedSoundIds[event]
            ?: when (event) {
                UiSoundEvent.OPEN_MODAL, UiSoundEvent.TAB_CHANGE -> loadedSoundIds[UiSoundEvent.SELECT]
                UiSoundEvent.CLOSE_MODAL -> loadedSoundIds[UiSoundEvent.BACK]
                UiSoundEvent.TOGGLE_ON -> loadedSoundIds[UiSoundEvent.SELECT]
                UiSoundEvent.TOGGLE_OFF -> loadedSoundIds[UiSoundEvent.BACK]
                UiSoundEvent.OPEN_OVERLAY -> loadedSoundIds[UiSoundEvent.POP]
                UiSoundEvent.CONFIRM_DANGER -> loadedSoundIds[UiSoundEvent.POP]
                else -> null
            }
            ?: return

        try {
            if (soundId !in readySampleIds) {
                Log.d(TAG, "SFX sampleId=$soundId for $event not yet decoded")
                return
            }
            val vol = when (event) {
                UiSoundEvent.NAVIGATE -> 0.72f
                UiSoundEvent.SLIDER_UP, UiSoundEvent.SLIDER_DOWN -> 0.68f
                else -> 0.90f
            }
            soundPool.play(soundId, vol, vol, 1, 0, 1.0f)
        } catch (t: Throwable) {
            Log.d(TAG, "soundPool.play failed for $event", t)
        }
    }

    fun release() {
        released = true
        loaderExecutor.shutdownNow()
        try {
            soundPool.release()
        } catch (_: Throwable) {
        }
    }

    private fun loadPackSync(packId: String) {
        synchronized(allAllocatedIds) {
            allAllocatedIds.forEach { id ->
                try {
                    soundPool.unload(id)
                } catch (_: Throwable) {
                }
            }
            allAllocatedIds.clear()
        }
        loadedSoundIds.clear()
        readySampleIds.clear()
        if (!sfxCacheDir.exists()) sfxCacheDir.mkdirs()

        val externalDir = if (packId != DEFAULT_PACK_ID) {
            discoverSoundPacks().firstOrNull { it.id == packId }?.soundsDirPath?.let { File(it) }
        } else {
            null
        }

        var loadedFromPack = 0
        var loadedBuiltIn = 0
        val cachedBySource = mutableMapOf<String, Int>()

        for (event in UiSoundEvent.entries) {
            var resolvedId: Int? = null

            // 1. Optional user-installed external sound pack file
            if (externalDir != null && externalDir.isDirectory) {
                val baseNames = externalFileCandidates(event)
                for (base in baseNames) {
                    val file = findAudioFile(externalDir, base) ?: continue
                    val cacheKey = "file:${file.absolutePath}"
                    resolvedId = cachedBySource[cacheKey] ?: loadFileSound(file)?.also {
                        cachedBySource[cacheKey] = it
                        loadedFromPack++
                    }
                    if (resolvedId != null) break
                }
            }

            // 2. Autonomous built-in synthesized console SFX
            if (resolvedId == null) {
                val cacheKey = "synth:${event.name}"
                resolvedId = cachedBySource[cacheKey] ?: ensureBuiltInWav(event)?.let { f ->
                    loadFileSound(f)?.also {
                        cachedBySource[cacheKey] = it
                        loadedBuiltIn++
                    }
                }
            }

            if (resolvedId != null) {
                loadedSoundIds[event] = resolvedId
            }
        }

        Log.i(
            TAG,
            "Loaded sound pack '$packId': events=${loadedSoundIds.size}/${UiSoundEvent.entries.size} (pack=$loadedFromPack, builtIn=$loadedBuiltIn)"
        )
    }

    private fun loadFileSound(file: File): Int? {
        return try {
            val id = soundPool.load(file.absolutePath, 1)
            if (id > 0) {
                synchronized(allAllocatedIds) { allAllocatedIds.add(id) }
                id
            } else {
                null
            }
        } catch (t: Throwable) {
            Log.d(TAG, "Failed loading audio ${file.name}", t)
            null
        }
    }

    private data class NoteSpec(
        val startMs: Int,
        val durationMs: Int,
        val freqStart: Double,
        val freqEnd: Double,
        val amp: Double,
        val harmonic2: Double = 0.22,
        val decayRate: Double = 5.2,
        val attackMs: Double = 3.0
    )

    private fun synthNotesFor(event: UiSoundEvent): List<NoteSpec> = when (event) {
        UiSoundEvent.NAVIGATE -> listOf(
            NoteSpec(0, 28, 760.0, 560.0, 0.24, harmonic2 = 0.14, decayRate = 6.5, attackMs = 2.0)
        )
        UiSoundEvent.SELECT -> listOf(
            NoteSpec(0, 52, 587.33, 880.0, 0.28, harmonic2 = 0.24, decayRate = 4.6, attackMs = 2.5)
        )
        UiSoundEvent.BACK -> listOf(
            NoteSpec(0, 58, 523.25, 349.23, 0.28, harmonic2 = 0.18, decayRate = 4.8, attackMs = 3.0)
        )
        UiSoundEvent.TAB_CHANGE -> listOf(
            NoteSpec(0, 38, 523.25, 587.33, 0.20, harmonic2 = 0.20, decayRate = 5.5, attackMs = 2.5),
            NoteSpec(28, 54, 783.99, 880.0, 0.22, harmonic2 = 0.18, decayRate = 5.0, attackMs = 2.5)
        )
        UiSoundEvent.OPEN_OVERLAY -> listOf(
            NoteSpec(0, 120, 392.0, 440.0, 0.20, harmonic2 = 0.22, decayRate = 3.6, attackMs = 8.0),
            NoteSpec(22, 130, 587.33, 659.25, 0.18, harmonic2 = 0.20, decayRate = 3.8, attackMs = 9.0),
            NoteSpec(44, 150, 783.99, 880.0, 0.16, harmonic2 = 0.16, decayRate = 4.0, attackMs = 10.0)
        )
        UiSoundEvent.OPEN_MODAL -> listOf(
            NoteSpec(0, 72, 440.0, 659.25, 0.22, harmonic2 = 0.22, decayRate = 4.2, attackMs = 4.0),
            NoteSpec(26, 86, 659.25, 880.0, 0.18, harmonic2 = 0.18, decayRate = 4.4, attackMs = 4.0)
        )
        UiSoundEvent.CLOSE_MODAL -> listOf(
            NoteSpec(0, 64, 659.25, 440.0, 0.20, harmonic2 = 0.18, decayRate = 4.8, attackMs = 3.0),
            NoteSpec(22, 70, 440.0, 329.63, 0.18, harmonic2 = 0.14, decayRate = 5.0, attackMs = 3.0)
        )
        UiSoundEvent.SLIDER_UP -> listOf(
            NoteSpec(0, 24, 660.0, 790.0, 0.22, harmonic2 = 0.15, decayRate = 6.8, attackMs = 1.8)
        )
        UiSoundEvent.SLIDER_DOWN -> listOf(
            NoteSpec(0, 24, 580.0, 470.0, 0.22, harmonic2 = 0.15, decayRate = 6.8, attackMs = 1.8)
        )
        UiSoundEvent.TOGGLE_ON -> listOf(
            NoteSpec(0, 42, 523.25, 659.25, 0.22, harmonic2 = 0.22, decayRate = 5.0, attackMs = 2.0),
            NoteSpec(32, 62, 783.99, 1046.5, 0.22, harmonic2 = 0.18, decayRate = 4.5, attackMs = 2.5)
        )
        UiSoundEvent.TOGGLE_OFF -> listOf(
            NoteSpec(0, 42, 659.25, 523.25, 0.21, harmonic2 = 0.18, decayRate = 5.2, attackMs = 2.0),
            NoteSpec(30, 60, 493.88, 349.23, 0.20, harmonic2 = 0.14, decayRate = 4.8, attackMs = 2.5)
        )
        UiSoundEvent.SWAP_SCREENS -> listOf(
            NoteSpec(0, 56, 360.0, 720.0, 0.20, harmonic2 = 0.24, decayRate = 4.5, attackMs = 4.0),
            NoteSpec(42, 64, 720.0, 480.0, 0.20, harmonic2 = 0.22, decayRate = 4.6, attackMs = 4.0)
        )
        UiSoundEvent.LAUNCH -> listOf(
            NoteSpec(0, 90, 523.25, 523.25, 0.22, harmonic2 = 0.26, decayRate = 4.0, attackMs = 3.0),
            NoteSpec(55, 160, 783.99, 1046.5, 0.24, harmonic2 = 0.24, decayRate = 3.3, attackMs = 4.0)
        )
        UiSoundEvent.CONFIRM_DANGER -> listOf(
            NoteSpec(0, 58, 293.66, 233.08, 0.26, harmonic2 = 0.28, decayRate = 4.6, attackMs = 3.0),
            NoteSpec(78, 72, 246.94, 196.0, 0.24, harmonic2 = 0.26, decayRate = 4.2, attackMs = 3.0)
        )
        UiSoundEvent.POP -> listOf(
            NoteSpec(0, 50, 480.0, 780.0, 0.25, harmonic2 = 0.20, decayRate = 5.0, attackMs = 2.5)
        )
    }

    private fun ensureBuiltInWav(event: UiSoundEvent): File? {
        val outFile = File(sfxCacheDir, "aegis_${event.name.lowercase(Locale.ROOT)}.wav")
        if (outFile.isFile && outFile.length() > 44L) return outFile
        return try {
            val sampleRate = 44100
            val notes = synthNotesFor(event)
            val totalMs = notes.maxOf { it.startMs + it.durationMs } + 12
            val totalSamples = (sampleRate * totalMs) / 1000
            val mix = DoubleArray(totalSamples)

            for (note in notes) {
                val startIdx = (sampleRate * note.startMs) / 1000
                val len = (sampleRate * note.durationMs) / 1000
                val attackSamples = ((sampleRate * note.attackMs) / 1000.0).coerceAtLeast(1.0)
                var phase = 0.0
                for (i in 0 until len) {
                    val outIdx = startIdx + i
                    if (outIdx >= totalSamples) break
                    val t = i.toDouble() / (len - 1).coerceAtLeast(1)
                    val freq = note.freqStart + (note.freqEnd - note.freqStart) * t
                    phase += (2.0 * PI * freq) / sampleRate
                    val attack = (i / attackSamples).coerceIn(0.0, 1.0)
                    val decay = exp(-note.decayRate * t)
                    val wave = sin(phase) + note.harmonic2 * sin(phase * 2.0) + 0.06 * sin(phase * 3.0)
                    val norm = 1.0 / (1.0 + note.harmonic2 + 0.06)
                    mix[outIdx] += wave * norm * attack * decay * note.amp
                }
            }

            val pcm = ShortArray(totalSamples) { i ->
                (mix[i].coerceIn(-0.96, 0.96) * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            writePcm16MonoWav(outFile, sampleRate, pcm)
            outFile
        } catch (t: Throwable) {
            Log.d(TAG, "Failed generating built-in wav for $event", t)
            null
        }
    }

    private fun writePcm16MonoWav(file: File, sampleRate: Int, samples: ShortArray) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { body.putShort(it) }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(body.array())
        }
    }

    private fun findAudioFile(dir: File, baseName: String): File? {
        for (ext in AUDIO_EXTENSIONS) {
            val f = File(dir, "$baseName.$ext")
            if (f.isFile && f.canRead() && f.length() > 0L) return f
        }
        return null
    }

    private fun externalFileCandidates(event: UiSoundEvent): List<String> = when (event) {
        UiSoundEvent.NAVIGATE -> listOf("navigate")
        UiSoundEvent.SELECT -> listOf("select")
        UiSoundEvent.BACK -> listOf("back")
        UiSoundEvent.TAB_CHANGE -> listOf("page_change", "folder_open", "navigate")
        UiSoundEvent.OPEN_OVERLAY -> listOf("folder_open", "open_edit", "pop")
        UiSoundEvent.OPEN_MODAL -> listOf("open_edit", "folder_open", "select")
        UiSoundEvent.CLOSE_MODAL -> listOf("folder_close", "back")
        UiSoundEvent.SLIDER_UP -> listOf("slider_increase", "navigate")
        UiSoundEvent.SLIDER_DOWN -> listOf("slider_decrease", "navigate")
        UiSoundEvent.TOGGLE_ON -> listOf("select", "pop")
        UiSoundEvent.TOGGLE_OFF -> listOf("back", "pop")
        UiSoundEvent.SWAP_SCREENS -> listOf("screen_swap", "reorder_place", "select")
        UiSoundEvent.LAUNCH -> listOf("launch", "select")
        UiSoundEvent.CONFIRM_DANGER -> listOf("error", "notification", "pop")
        UiSoundEvent.POP -> listOf("pop", "select")
    }

    companion object {
        private const val TAG = "AegisSoundEngine"
        const val DEFAULT_PACK_ID = "aegis_default"
        private const val LEGACY_DEFAULT_PACK_ID = "cocoon_default"
        private const val SLIDER_THROTTLE_MS = 45L
        private const val NAVIGATE_THROTTLE_MS = 28L
        private val AUDIO_EXTENSIONS = listOf("wav", "ogg", "mp3")

        fun normalizePackId(packId: String?): String {
            val clean = packId?.trim().orEmpty()
            return if (clean.isEmpty() || clean == LEGACY_DEFAULT_PACK_ID) DEFAULT_PACK_ID else clean
        }

        fun discoverSoundPacks(context: Context? = null, cocoonFolderPath: String? = null): List<CocoonSoundPack> {
            val defaultName = if (context != null) {
                AegisLocaleManager.localizedResourcesContext(context).getString(R.string.common_default_pack)
            } else {
                "Built-in (Default)"
            }
            val packs = mutableListOf(
                CocoonSoundPack(
                    id = DEFAULT_PACK_ID,
                    name = defaultName,
                    soundsDirPath = null
                )
            )
            val extRoot = Environment.getExternalStorageDirectory()
            val cocoonSoundsDir = if (!cocoonFolderPath.isNullOrBlank()) {
                File(cocoonFolderPath.trim(), "assets/sounds")
            } else {
                File(extRoot, "Cocoon/assets/sounds")
            }
            val candidateRoots = listOf(
                File(extRoot, "Aegis/sounds"),
                cocoonSoundsDir
            )

            val discoveredById = LinkedHashMap<String, CocoonSoundPack>()
            for (root in candidateRoots) {
                val dirs = root.listFiles { f -> f.isDirectory } ?: continue
                for (dir in dirs) {
                    val soundsDir = File(dir, "sounds").takeIf { it.isDirectory } ?: dir
                    val hasAudio = soundsDir.listFiles { f ->
                        f.isFile && f.extension.lowercase(Locale.ROOT) in AUDIO_EXTENSIONS
                    }?.isNotEmpty() == true
                    if (!hasAudio) continue
                    val id = dir.name
                    if (id == DEFAULT_PACK_ID || id in discoveredById) continue
                    val name = readPackDisplayName(dir) ?: prettifyPackId(id)
                    discoveredById[id] = CocoonSoundPack(
                        id = id,
                        name = name,
                        soundsDirPath = soundsDir.absolutePath
                    )
                }
            }
            val sorted = discoveredById.values.sortedBy { it.name.lowercase(Locale.ROOT) }
            packs.addAll(sorted)
            return packs
        }

        private fun readPackDisplayName(dir: File): String? {
            val metaFile = File(dir, "metadata.json")
            if (!metaFile.isFile || !metaFile.canRead()) return null
            return try {
                val obj = JSONObject(metaFile.readText(Charsets.UTF_8))
                obj.optString("name").trim().takeIf { it.isNotEmpty() }
            } catch (_: Throwable) {
                null
            }
        }

        private fun prettifyPackId(id: String): String {
            return id
                .replace(Regex("-[0-9a-f]{6,8}$"), "")
                .replace('-', ' ')
                .replace('_', ' ')
                .trim()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        }
    }
}
