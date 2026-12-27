package com.thor.silkoverlay.cocoon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CocoonLaunchLogParserTest {

    @Test
    fun parsesRealAynThorLaunchLogEntries() {
        val sampleLog = """
            [2026-12-11 13:17:30.491] [----] ══════ Launch: Cuphead ══════
            [2026-12-11 13:17:30.494] [INFO] Game: Cuphead | File: Cuphead.steam
            [2026-12-11 13:17:30.496] [INFO] ROM URI: content://com.android.externalstorage.documents/tree/3935-3339%3AROMs/document/3935-3339%3AROMs%2Fsteam%2FCuphead.steam
            [2026-12-11 13:17:30.497] [INFO] Player: GameNative (app.gamenative/.MainActivity)
            [2026-12-11 13:17:30.502] [INFO] Resolved file: /storage/3935-3339/ROMs/steam/Cuphead.steam (exists=true, hasRealPath=true)
            [2026-12-23 00:11:17.449] [----] ══════ Launch: FIFA Street 2 ══════
            [2026-12-23 00:11:17.451] [INFO] Game: FIFA Street 2 | File: FIFA Street 2 (Europe) (En,Fr,De).ciso
            [2026-12-23 00:11:17.452] [INFO] ROM URI: content://com.android.externalstorage.documents/tree/3935-3339%3AROMs/document/3935-3339%3AROMs%2Fgc%2FFIFA%20Street%202%20(Europe)%20(En%2CFr%2CDe).ciso
            [2026-12-23 00:11:17.453] [INFO] Player: Dolphin (org.dolphinemu.dolphinemu/.ui.main.MainActivity)
            [2026-12-23 00:11:17.458] [INFO] Resolved file: /storage/3935-3339/ROMs/gc/FIFA Street 2 (Europe) (En,Fr,De).ciso (exists=true, hasRealPath=true)
            [2026-12-24 13:21:46.945] [----] ══════ Launch: Need for Speed - Most Wanted - Black Edition ══════
            [2026-12-24 13:21:46.946] [INFO] Game: Need for Speed - Most Wanted - Black Edition | File: Need for Speed - Most Wanted - Black Edition (Europe, Australia) (En,Fr,De).iso
            [2026-12-24 13:21:46.948] [INFO] ROM URI: content://com.android.externalstorage.documents/tree/3935-3339%3AROMs/document/3935-3339%3AROMs%2Fps2%2FNeed%20for%20Speed%20-%20Most%20Wanted%20-%20Black%20Edition%20(Europe%2C%20Australia)%20(En%2CFr%2CDe).iso
            [2026-12-24 13:21:46.949] [INFO] Player: ARMSX2 (Refresh) (com.armsx2/.MainActivity)
            [2026-12-24 13:21:46.954] [INFO] Resolved file: /storage/3935-3339/ROMs/ps2/Need for Speed - Most Wanted - Black Edition (Europe, Australia) (En,Fr,De).iso (exists=true, hasRealPath=true)
        """.trimIndent()

        val records = CocoonLaunchLogParser.parseLines(sampleLog.lineSequence())
        assertEquals(3, records.size)

        val cuphead = records[0]
        assertEquals("Cuphead", cuphead.gameTitle)
        assertEquals("Cuphead", cuphead.romStem)
        assertEquals("windows", cuphead.platformSlug)
        assertEquals("app.gamenative", cuphead.playerPackage)
        assertEquals("GameNative", cuphead.playerName)
        assertTrue(cuphead.timestampMs > 0L)

        val fifa = records[1]
        assertEquals("FIFA Street 2", fifa.gameTitle)
        assertEquals("FIFA Street 2 (Europe) (En,Fr,De)", fifa.romStem)
        assertEquals("gc", fifa.platformSlug)
        assertEquals("org.dolphinemu.dolphinemu", fifa.playerPackage)
        assertEquals("Dolphin", fifa.playerName)

        val nfs = records[2]
        assertEquals("Need for Speed - Most Wanted - Black Edition", nfs.gameTitle)
        assertEquals("Need for Speed - Most Wanted - Black Edition (Europe, Australia) (En,Fr,De)", nfs.romStem)
        assertEquals("ps2", nfs.platformSlug)
        assertEquals("com.armsx2", nfs.playerPackage)
        assertEquals("ARMSX2 (Refresh)", nfs.playerName)
        assertTrue(nfs.timestampMs > fifa.timestampMs)
    }

    @Test
    fun prettyPlatformNamesMatchCocoonSlugs() {
        assertEquals("PlayStation 2", CocoonPlatformNames.prettyName("ps2"))
        assertEquals("GameCube", CocoonPlatformNames.prettyName("gc"))
        assertEquals("Nintendo 3DS", CocoonPlatformNames.prettyName("3ds"))
        assertEquals("PC / Steam", CocoonPlatformNames.prettyName("steam"))
    }

    @Test
    fun parsesIntentExtrasAndPathsForDirectRelaunch() {
        val sampleLog = """
            [2026-12-11 08:12:47.830] [----] ══════ Launch: Buckshot Roulette ══════
            [2026-12-11 08:12:47.834] [INFO] Game: Buckshot Roulette | File: Buckshot Roulette.steam
            [2026-12-11 08:12:47.839] [INFO] ROM URI: content://com.android.externalstorage.documents/tree/3935-3339%3AROMs/document/3935-3339%3AROMs%2Fsteam%2FBuckshot%20Roulette.steam
            [2026-12-11 08:12:47.841] [INFO] Player: GameNative (app.gamenative/.MainActivity)
            [2026-12-11 08:12:47.850] [INFO] Resolved file: /storage/3935-3339/ROMs/steam/Buckshot Roulette.steam (exists=true, hasRealPath=true)
            [2026-12-11 08:12:47.872] [INFO] {file.uri} → content://com.android.externalstorage.documents/tree/3935-3339%3AROMs/document/3935-3339%3AROMs%2Fsteam%2FBuckshot%20Roulette.steam
            [2026-12-11 08:12:47.874] [INFO] {file.path} → /storage/3935-3339/ROMs/steam/Buckshot Roulette.steam
            [2026-12-11 08:12:47.898] [INFO] Intent: action=app.gamenative.LAUNCH_GAME, data=null, component=ComponentInfo{app.gamenative/app.gamenative.MainActivity}
            [2026-12-11 08:12:47.901] [INFO] Intent extras: app_id, game_source
            [2026-12-03 09:37:45.949] [----] ══════ Launch: Deadpool ══════
            [2026-12-03 09:37:45.952] [INFO] Game: Deadpool | File: Deadpool  (axekin.com).iso
            [2026-12-03 09:37:45.955] [INFO] Player: Xendroid+ (xendroid.compose.fork/xendroid.compose.EmulatorHostActivity)
            [2026-12-03 09:37:45.961] [INFO] Resolved file: /storage/3935-3339/ROMs/xbox360/Deadpool  (axekin.com).iso (exists=true, hasRealPath=true)
            [2026-12-03 09:37:45.975] [INFO] Intent: action=android.intent.action.VIEW, data=null, component=ComponentInfo{xendroid.compose.fork/xendroid.compose.EmulatorHostActivity}
            [2026-12-03 09:37:45.976] [INFO] Intent extras: game_uri
            [2026-12-24 13:21:46.945] [----] ══════ Launch: Need for Speed - Most Wanted - Black Edition ══════
            [2026-12-24 13:21:46.946] [INFO] Game: Need for Speed - Most Wanted - Black Edition | File: Need for Speed - Most Wanted - Black Edition (Europe, Australia) (En,Fr,De).iso
            [2026-12-24 13:21:46.949] [INFO] Player: ARMSX2 (Refresh) (com.armsx2/.MainActivity)
            [2026-12-24 13:21:46.954] [INFO] Resolved file: /storage/3935-3339/ROMs/ps2/Need for Speed - Most Wanted - Black Edition (Europe, Australia) (En,Fr,De).iso (exists=true, hasRealPath=true)
            [2026-12-24 13:21:46.976] [INFO] Intent: action=android.intent.action.VIEW, data=content://com.android.externalstorage.documents/tree/3935-3339%3AROMs/document/nfs.iso, component=ComponentInfo{com.armsx2/com.armsx2.MainActivity}
            [2026-12-24 13:21:46.977] [INFO] Intent extras: none
            [2026-12-24 21:10:21.046] [----] ══════ Launch: Super Mario Strikers ══════
            [2026-12-24 21:10:21.048] [INFO] Game: Super Mario Strikers | File: Super Mario Strikers (USA).ciso
            [2026-12-24 21:10:21.051] [INFO] Player: Dolphin (org.dolphinemu.dolphinemu/.ui.main.MainActivity)
            [2026-12-24 21:10:21.056] [INFO] Resolved file: /storage/3935-3339/ROMs/gc/Super Mario Strikers (USA).ciso (exists=true, hasRealPath=true)
            [2026-12-24 21:10:21.076] [INFO] Intent: action=android.intent.action.VIEW, data=null, component=ComponentInfo{org.dolphinemu.dolphinemu/org.dolphinemu.dolphinemu.ui.main.MainActivity}
            [2026-12-24 21:10:21.078] [INFO] Intent extras: AutoStartFile
        """.trimIndent()

        val records = CocoonLaunchLogParser.parseLines(sampleLog.lineSequence())
        assertEquals(4, records.size)

        val deadpool = records[0]
        assertEquals("xendroid.compose.fork/xendroid.compose.EmulatorHostActivity", deadpool.intentComponent)
        assertEquals(listOf("game_uri"), deadpool.intentExtrasKeys)
        assertEquals("/storage/3935-3339/ROMs/xbox360/Deadpool  (axekin.com).iso", deadpool.resolvedFilePath)

        val buckshot = records[1]
        assertEquals("app.gamenative.LAUNCH_GAME", buckshot.intentAction)
        assertEquals(null, buckshot.intentDataUri)
        assertEquals(listOf("app_id", "game_source"), buckshot.intentExtrasKeys)
        assertEquals("/storage/3935-3339/ROMs/steam/Buckshot Roulette.steam", buckshot.resolvedFilePath)

        val nfs = records[2]
        assertEquals("content://com.android.externalstorage.documents/tree/3935-3339%3AROMs/document/nfs.iso", nfs.intentDataUri)
        assertEquals("com.armsx2/com.armsx2.MainActivity", nfs.intentComponent)
        assertEquals(emptyList<String>(), nfs.intentExtrasKeys)

        val strikers = records[3]
        assertEquals("org.dolphinemu.dolphinemu/org.dolphinemu.dolphinemu.ui.main.MainActivity", strikers.intentComponent)
        assertEquals(listOf("AutoStartFile"), strikers.intentExtrasKeys)
    }
}
