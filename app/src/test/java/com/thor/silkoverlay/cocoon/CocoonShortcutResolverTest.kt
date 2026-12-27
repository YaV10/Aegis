package com.thor.silkoverlay.cocoon

import com.thor.silkoverlay.privileged.SilkPrivilegedHelperMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class CocoonShortcutResolverTest {

    private val sampleDump = """
      Package: io.github.maddex712.wiids  UID: 10122
        Shortcuts:
          ShortcutInfo {id=wiids.play.nsmbw, flags=0x8a [PinIc-fStr]
            packageName=io.github.maddex712.wiids
            shortLabel=New Super Mario Bros. Wii, resId=0[null]
            longLabel=Play New Super Mario Bros. Wii in WiiDS, resId=0[null]
            intents=[Intent { act=io.github.maddex712.wiids.action.PLAY cmp=io.github.maddex712.wiids/com.driftdroid.android.FrontendLaunchActivity }/PersistableBundle[{game=nsmbw}]]}
          ShortcutInfo {id=wiids.play.retro-rewind, flags=0x8a [PinIc-fStr]
            packageName=io.github.maddex712.wiids
            shortLabel=Retro Rewind, resId=0[null]
            longLabel=Play Retro Rewind in WiiDS, resId=0[null]
            intents=[Intent { act=io.github.maddex712.wiids.action.PLAY cmp=io.github.maddex712.wiids/com.driftdroid.android.FrontendLaunchActivity }/PersistableBundle[{game=retro-rewind}]]}
          ShortcutInfo {id=wiids.play.galaxy, flags=0x8a [PinIc-fStr]
            packageName=io.github.maddex712.wiids
            shortLabel=Super Mario Galaxy, resId=0[null]
            longLabel=Play Super Mario Galaxy in WiiDS, resId=0[null]
            intents=[Intent { act=io.github.maddex712.wiids.action.PLAY cmp=io.github.maddex712.wiids/com.driftdroid.android.FrontendLaunchActivity }/PersistableBundle[{game=galaxy}]]}

      Package: dev.nxnative.android.peanuts  UID: 10213
        Shortcuts:
          ShortcutInfo {id=game-0100152000022000, flags=0x28b [DynPinIc-fIc-aStr]
            packageName=dev.nxnative.android.peanuts
            shortLabel=Mario Kart 8 Deluxe, resId=0[null]
            longLabel=Mario Kart 8 Deluxe, resId=0[null]
            intents=[Intent { act=android.intent.action.MAIN cmp=dev.nxnative.android.peanuts/dev.nxnative.android.FrontendLaunch }/PersistableBundle[{title_id=0100152000022000}]]}
          ShortcutInfo {id=game-010028600EBDA000, flags=0x28b [DynPinIc-fIc-aStr]
            packageName=dev.nxnative.android.peanuts
            shortLabel=Super Mario 3D World + B…, resId=0[null]
            longLabel=Super Mario 3D World + Bowser's Fury, resId=0[null]
            intents=[Intent { act=android.intent.action.MAIN cmp=dev.nxnative.android.peanuts/dev.nxnative.android.FrontendLaunch }/PersistableBundle[{title_id=010028600EBDA000}]]}

      Package: dev.asterwake.android  UID: 10225
        Shortcuts:
          ShortcutInfo {id=game-040074A01BF12000, flags=0x28b [DynPinIc-fIc-aStr]
            packageName=dev.asterwake.android
            shortLabel=Donkey Kong Bananza, resId=0[null]
            longLabel=Donkey Kong Bananza, resId=0[null]
            intents=[Intent { act=android.intent.action.MAIN cmp=dev.asterwake.android/dev.asterwake.android.FrontendLaunch }/PersistableBundle[{title_id=040074A01BF12000}]]}
          ShortcutInfo {id=recent-0400C3F00006E000, flags=0x201 [DynIc-aStr]
            packageName=dev.asterwake.android
            shortLabel=Mario Kart World, resId=0[null]
            longLabel=Mario Kart World, resId=0[null]
            intents=[Intent { act=android.intent.action.MAIN cmp=dev.asterwake.android/dev.asterwake.android.FrontendLaunch }/PersistableBundle[{title_id=0400C3F00006E000}]]}
          ShortcutInfo {id=game-0400C3F00006E000, flags=0x28b [DynPinIc-fIc-aStr]
            packageName=dev.asterwake.android
            shortLabel=Mario Kart World, resId=0[null]
            longLabel=Mario Kart World, resId=0[null]
            intents=[Intent { act=android.intent.action.MAIN cmp=dev.asterwake.android/dev.asterwake.android.FrontendLaunch }/PersistableBundle[{title_id=0400C3F00006E000}]]}

      Package: org.vita3kplus.emulator  UID: 10221
        Shortcuts:
          ShortcutInfo {id=PCSF00024, flags=0x8a [PinIc-fStr]
            packageName=org.vita3kplus.emulator
            shortLabel=GRAVITY RUSH™, resId=0[null]
            longLabel=GRAVITY RUSH™, resId=0[null]
            intents=[Intent { act=LAUNCH_PCSF00024 cmp=org.vita3kplus.emulator/org.vita3k.emulator.Emulator }/PersistableBundle[{title_id=PCSF00024, game_title=GRAVITY RUSH™}]]}

      Package: com.xiaoji.egggame  UID: 10230
        Shortcuts:
          ShortcutInfo {id=Watch_Dogs® 2, flags=0x8a [PinIc-fStr]
            packageName=com.xiaoji.egggame
            shortLabel=Watch_Dogs® 2, resId=0[null]
            longLabel=Watch_Dogs® 2, resId=0[null]
            intents=[Intent { act=android.intent.action.MAIN cmp=com.xiaoji.egggame/.GameActivity }]}
    """.trimIndent()

    @Test
    fun parseDumpsys_buildsExactPinnedStemsAndCleanTitles() {
        val entries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)

        val galaxy = entries.first { it.shortcutId == "wiids.play.galaxy" }
        assertEquals("Super Mario Galaxy", galaxy.displayTitle)
        assertEquals("pinned_io_github_maddex712_wiids_wiids_play_galaxy", galaxy.cocoonPinnedStem)

        val sm3dw = entries.first { it.shortcutId == "game-010028600EBDA000" }
        assertEquals("Super Mario 3D World + Bowser's Fury", sm3dw.displayTitle)
        assertEquals("pinned_dev_nxnative_android_peanuts_game-010028600EBDA000", sm3dw.cocoonPinnedStem)
        assertTrue("010028600EBDA000" in sm3dw.titleIds)

        val mkWorldEntries = entries.filter { it.canonicalShortcutId == "game-0400C3F00006E000" }
        assertEquals(1, mkWorldEntries.size) // recent-0400... deduplicated with game-0400...
        assertEquals("game-0400C3F00006E000", mkWorldEntries.first().shortcutId)
        assertEquals("pinned_dev_asterwake_android_game-0400C3F00006E000", mkWorldEntries.first().cocoonPinnedStem)

        val watchDogs = entries.first { it.packageName == "com.xiaoji.egggame" }
        assertEquals("pinned_com_xiaoji_egggame_Watch_Dogs__2", watchDogs.cocoonPinnedStem)
    }

    @Test
    fun matchShortcut_wiidsRuntimeClues_selectsExactGame() {
        val entries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "io.github.maddex712.wiids" }

        val matchedGalaxy = CocoonShortcutMatcher.matchShortcut(
            entries = entries,
            runtimeClues = listOf("io.github.maddex712.wiids:galaxy_game"),
            lastWindowClassName = "dev.thor.galaxy.GalaxyActivity",
            recentUsageShortcutId = null
        )
        assertNotNull(matchedGalaxy)
        assertEquals("Super Mario Galaxy", matchedGalaxy!!.displayTitle)

        val matchedRetro = CocoonShortcutMatcher.matchShortcut(
            entries = entries,
            runtimeClues = listOf("/sdcard/ROMs/Wii/retro-rewind/save.bin"),
            lastWindowClassName = "com.driftdroid.android.GameActivity",
            recentUsageShortcutId = null
        )
        assertNotNull(matchedRetro)
        assertEquals("Retro Rewind", matchedRetro!!.displayTitle)
    }

    @Test
    fun matchShortcut_peanutsParcelTitleId_selectsSm3dw() {
        val entries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "dev.nxnative.android.peanuts" }

        val matched = CocoonShortcutMatcher.matchShortcut(
            entries = entries,
            runtimeClues = listOf("title_id", "010028600EBDA000"),
            lastWindowClassName = "dev.nxnative.android.GameActivity",
            recentUsageShortcutId = null
        )
        assertNotNull(matched)
        assertEquals("Super Mario 3D World + Bowser's Fury", matched!!.displayTitle)
        assertEquals(
            "Nintendo Switch",
            CocoonShortcutParser.resolvePlatformBadge("dev.nxnative.android.peanuts", matched, "android_app")
        )
    }

    @Test
    fun matchShortcut_asterwakeUsageShortcutInvocation_matchesSwitch2() {
        val entries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "dev.asterwake.android" }

        val matched = CocoonShortcutMatcher.matchShortcut(
            entries = entries,
            runtimeClues = listOf("dev.asterwake.android.GameActivity"),
            lastWindowClassName = null,
            recentUsageShortcutId = "recent-0400C3F00006E000"
        )
        assertNotNull(matched)
        assertEquals("Mario Kart World", matched!!.displayTitle)
        assertEquals(
            "Nintendo Switch 2",
            CocoonShortcutParser.resolvePlatformBadge("dev.asterwake.android", matched, "android_app")
        )
    }

    @Test
    fun matchShortcut_multiShortcutWithoutClues_returnsNullInsteadOfFirstGame() {
        val entries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "io.github.maddex712.wiids" }

        val matched = CocoonShortcutMatcher.matchShortcut(
            entries = entries,
            runtimeClues = listOf("io.github.maddex712.wiids", "com.driftdroid.android.GameActivity"),
            lastWindowClassName = null,
            recentUsageShortcutId = null
        )
        assertNull(matched)
    }

    @Test
    fun matchShortcut_singleShortcutPackage_allowsMonoFallback() {
        val entries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "org.vita3kplus.emulator" }

        val matched = CocoonShortcutMatcher.matchShortcut(
            entries = entries,
            runtimeClues = emptyList(),
            lastWindowClassName = null,
            recentUsageShortcutId = null
        )
        assertNotNull(matched)
        assertEquals("PCSF00024", matched!!.shortcutId)
    }

    @Test
    fun synthesizeFromPinnedStems_addsMissingMediaShortcut() {
        val existing = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "io.github.maddex712.wiids" }
        val extra = CocoonShortcutParser.synthesizeFromPinnedStems(
            packageName = "io.github.maddex712.wiids",
            pinnedStems = listOf(
                "pinned_io_github_maddex712_wiids_wiids_play_galaxy",
                "pinned_io_github_maddex712_wiids_wiids_play_mkw"
            ),
            existingEntries = existing
        )
        assertEquals(1, extra.size)
        assertEquals("pinned_io_github_maddex712_wiids_wiids_play_mkw", extra.first().cocoonPinnedStem)
        assertTrue("mkw" in extra.first().slugTokens)
    }

    @Test
    fun extractStringsFromParcelBytes_decodesUtf16LeAndAscii() {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x01, 0x00, 0x00, 0x00))
        out.write("010028600EBDA000".toByteArray(StandardCharsets.UTF_16LE))
        out.write(byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x02))
        out.write("retro-rewind".toByteArray(StandardCharsets.US_ASCII))
        out.write(byteArrayOf(0x00))

        val strings = SilkPrivilegedHelperMain.extractStringsFromParcelBytes(out.toByteArray())
        assertTrue("Expected title ID in $strings", strings.any { it.contains("010028600EBDA000") })
        assertTrue("Expected retro-rewind in $strings", strings.any { it.contains("retro-rewind") })
    }

    @Test
    fun parseDumpsys_mergesDynamicRecentAliasTimestampsAndFiltersNonGameShortcuts() {
        val dump = """
          Package: dev.asterwake.android  UID: 10113
            Shortcuts:
              ShortcutInfo {id=game-040074A01BF12000, flags=0x28a [PinIc-fIc-aStr]
                packageName=dev.asterwake.android
                shortLabel=Donkey Kong Bananza, resId=0[null]
                longLabel=Donkey Kong Bananza, resId=0[null]
                rank=0, timestamp=1797456225098
                intents=[Intent { act=android.intent.action.MAIN cmp=dev.asterwake.android/dev.nxnative.android.FrontendLaunch }/PersistableBundle[{title_id=040074A01BF12000}]]}
              ShortcutInfo {id=recent-040074A01BF12000, flags=0x289 [DynIc-fIc-aStr]
                packageName=dev.asterwake.android
                shortLabel=Donkey Kong Bananza, resId=0[null]
                longLabel=null, resId=0[null]
                rank=0, timestamp=1798145587291
                intents=[Intent { act=android.intent.action.MAIN cmp=dev.asterwake.android/dev.nxnative.android.FrontendLaunch }/PersistableBundle[{title_id=040074A01BF12000}]]}

          Package: dev.nxnative.android.peanuts  UID: 10213
            Shortcuts:
              ShortcutInfo {id=game-010028600EBDA000, flags=0x28b [DynPinIc-fIc-aStr]
                packageName=dev.nxnative.android.peanuts
                shortLabel=Super Mario 3D World + B…, resId=0[null]
                longLabel=Super Mario 3D World + Bowser's Fury, resId=0[null]
                rank=1, timestamp=1798144784678
                intents=[Intent { act=android.intent.action.MAIN cmp=dev.nxnative.android.peanuts/dev.nxnative.android.FrontendLaunch }/PersistableBundle[{title_id=010028600EBDA000}]]}

          Package: com.android.settings  UID: 1000
            Shortcuts:
              ShortcutInfo {id=manifest-shortcut-battery, flags=0x1a4 [ImManIc-rStr]
                packageName=com.android.settings
                shortLabel=Batterie, resId=0[null]
                longLabel=null, resId=0[null]
                rank=0, timestamp=1790000000000
                intents=[Intent { act=android.intent.action.POWER_USAGE_SUMMARY cmp=com.android.settings/.SubSettings }]}
        """.trimIndent()

        val parsed = CocoonShortcutParser.parseDumpsysOutput(dump)
        val dk = parsed.first { it.canonicalShortcutId == "game-040074A01BF12000" }
        assertEquals("Donkey Kong Bananza", dk.displayTitle)
        assertEquals(1798145587291L, dk.timestampMs)
        assertTrue(dk.isDynamic)
        assertTrue(dk.isPinned)
        assertTrue(dk.hasRecentAlias)
        assertTrue(CocoonShortcutParser.isLikelyGameShortcut(dk, emptySet()))

        val sm3dw = parsed.first { it.canonicalShortcutId == "game-010028600EBDA000" }
        assertEquals(1, sm3dw.dynamicRank)
        assertTrue(sm3dw.isDynamic)
        assertTrue(CocoonShortcutParser.isLikelyGameShortcut(sm3dw, emptySet()))

        val battery = parsed.first { it.shortcutId == "manifest-shortcut-battery" }
        assertTrue(!CocoonShortcutParser.isLikelyGameShortcut(battery, emptySet()))
    }

    @Test
    fun matchShortcut_wiidsLiveDisplay0BeatsStaleRecentTask_preventsFalseTie() {
        val entries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "io.github.maddex712.wiids" }

        val matched = CocoonShortcutMatcher.matchShortcut(
            entries = entries,
            runtimeClues = listOf(
                "LIVE_D0:dev.thor.galaxy.GalaxyActivity",
                "RECENT_TASK:com.wither.nsmbw.GameActivity",
                "RECENT_TASK:nsmbw"
            ),
            lastWindowClassName = null,
            recentUsageShortcutId = null
        )
        assertNotNull(matched)
        assertEquals("Super Mario Galaxy", matched!!.displayTitle)
    }

    @Test
    fun matchShortcut_wiidsNsmbwGameActivity_selectsNewSuperMarioBrosWii() {
        val entries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "io.github.maddex712.wiids" }

        val matched = CocoonShortcutMatcher.matchShortcut(
            entries = entries,
            runtimeClues = listOf(
                "LIVE_D0:com.wither.nsmbw.GameActivity",
                "LIVE_VIS:com.driftdroid.android.dualscreen.CompanionHostActivity"
            ),
            lastWindowClassName = "com.driftdroid.android.dualscreen.CompanionHostActivity",
            recentUsageShortcutId = null
        )
        assertNotNull(matched)
        assertEquals("wiids.play.nsmbw", matched!!.shortcutId)
        assertEquals("New Super Mario Bros. Wii", matched.displayTitle)
    }

    @Test
    fun matchShortcut_wiidsDriftDroidMainActivity_prefersPinnedRetroRewindOverSynthesizedMkw() {
        val dumpEntries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "io.github.maddex712.wiids" }
        val synth = CocoonShortcutParser.synthesizeFromPinnedStems(
            packageName = "io.github.maddex712.wiids",
            pinnedStems = listOf("pinned_io_github_maddex712_wiids_wiids_play_mkw"),
            existingEntries = dumpEntries
        )
        val candidates = dumpEntries + synth

        val matchedMain = CocoonShortcutMatcher.matchShortcut(
            entries = candidates,
            runtimeClues = listOf("LIVE_D0:com.driftdroid.android.MainActivity"),
            lastWindowClassName = null,
            recentUsageShortcutId = null
        )
        assertNotNull(matchedMain)
        assertEquals("wiids.play.retro-rewind", matchedMain!!.shortcutId)
        assertEquals("Retro Rewind", matchedMain.displayTitle)

        val matchedUpdates = CocoonShortcutMatcher.matchShortcut(
            entries = candidates,
            runtimeClues = listOf("USAGE_RESUMED:com.driftdroid.android.ThorRetroRewindUpdatesActivity"),
            lastWindowClassName = null,
            recentUsageShortcutId = null
        )
        assertNotNull(matchedUpdates)
        assertEquals("wiids.play.retro-rewind", matchedUpdates!!.shortcutId)
    }

    @Test
    fun resolveLatestActivityMatch_chronologicalWiiDsSession_keepsLatestGameAcrossCompanionWindow() {
        val entries = CocoonShortcutParser.parseDumpsysOutput(sampleDump)
            .filter { it.packageName == "io.github.maddex712.wiids" }

        val resolved = CocoonShortcutMatcher.resolveLatestActivityMatch(
            entries = entries,
            chronologicalActivityClasses = listOf(
                "com.wither.nsmbw.GameActivity",
                "com.driftdroid.android.LibraryActivity",
                "dev.thor.galaxy.ThorLaunchActivity",
                "dev.thor.galaxy.GalaxyActivity",
                "com.driftdroid.android.dualscreen.CompanionHostActivity"
            )
        )
        assertNotNull(resolved)
        assertEquals("Super Mario Galaxy", resolved!!.displayTitle)
    }
}
