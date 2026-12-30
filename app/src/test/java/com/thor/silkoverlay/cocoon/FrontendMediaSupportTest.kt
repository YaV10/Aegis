package com.thor.silkoverlay.cocoon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FrontendMediaSupportTest {

    @Test
    fun defaultFolderForFrontend_matchesExpectedLayouts() {
        assertEquals("/storage/emulated/0/Cocoon", defaultFolderForFrontend(FrontendType.COCOON))
        assertEquals("/storage/emulated/0/ES-DE", defaultFolderForFrontend(FrontendType.ES_DE))
        assertEquals(
            "/storage/emulated/0/Android/media/com.iisulauncher/iiSULauncher",
            defaultFolderForFrontend(FrontendType.IISU)
        )
        assertEquals("", defaultFolderForFrontend(FrontendType.NONE))
    }

    @Test
    fun esDeGamelistParser_parsesMetadataAndEntities() {
        val xml = """
            <?xml version="1.0"?>
            <gameList>
              <game>
                <path>./Super Mario &amp; Luigi.gba</path>
                <name>Mario &amp; Luigi: Superstar Saga</name>
                <lastplayed>20261229T183045</lastplayed>
                <playtime>95</playtime>
              </game>
            </gameList>
        """.trimIndent()

        val entries = EsDeGamelistParser.parseGamelistXml(xml, "gba")
        assertEquals(1, entries.size)
        val e = entries.first()
        assertEquals("gba", e.systemSlug)
        assertEquals("Super Mario & Luigi", e.romStem)
        assertEquals("Mario & Luigi: Superstar Saga", e.title)
        assertTrue(e.lastPlayedMs > 0L)
        assertEquals(95L * 60_000L, e.playtimeMs)
    }

    @Test
    fun esDeResolver_resolvesFanartMarqueeAndCover() {
        val tmp = Files.createTempDirectory("esde_test").toFile()
        try {
            File(tmp, "downloaded_media/ps2/fanart").apply { mkdirs() }.let {
                File(it, "Need for Speed.jpg").writeBytes(byteArrayOf(1))
            }
            File(tmp, "downloaded_media/ps2/marquees").apply { mkdirs() }.let {
                File(it, "Need for Speed.png").writeBytes(byteArrayOf(2))
            }
            File(tmp, "downloaded_media/ps2/covers").apply { mkdirs() }.let {
                File(it, "Need for Speed.png").writeBytes(byteArrayOf(3))
            }
            File(tmp, "gamelists/ps2").apply { mkdirs() }.let {
                File(it, "gamelist.xml").writeText(
                    """<gameList><game><path>./Need for Speed.chd</path><name>NFS</name><lastplayed>20261230T100000</lastplayed><playtime>12</playtime></game></gameList>"""
                )
            }

            val resolver = CocoonMediaResolver(tmp)
            resolver.configureFrontend(FrontendType.ES_DE, tmp.absolutePath)
            assertTrue(resolver.hasValidCocoonContent())

            val media = resolver.resolveMedia("ps2", "Need for Speed", "NFS", null)
            assertNotNull(media.heroFile)
            assertNotNull(media.logoFile)
            assertNotNull(media.iconFile)

            val recents = resolver.loadEsDeRecentGames(10)
            assertEquals(1, recents.size)
            assertEquals("NFS", recents.first().title)
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun iisuResolver_resolvesRomAndAndroidAppAssets() {
        val tmp = Files.createTempDirectory("iisu_test").toFile()
        try {
            File(tmp, "assets/media/roms/wii/default/Mario Kart Wii").apply { mkdirs() }.let {
                File(it, "hero_1.png").writeBytes(byteArrayOf(1))
                File(it, "title.png").writeBytes(byteArrayOf(2))
                File(it, "icon.png").writeBytes(byteArrayOf(3))
            }
            File(tmp, "assets/media/android/apps/games/com.epicgames.fortnite").apply { mkdirs() }.let {
                File(it, "slide_1.png").writeBytes(byteArrayOf(4))
                File(it, "icon.png").writeBytes(byteArrayOf(5))
            }

            val resolver = CocoonMediaResolver(tmp)
            resolver.configureFrontend(FrontendType.IISU, tmp.absolutePath)
            assertTrue(resolver.hasValidCocoonContent())

            val wiiMedia = resolver.resolveMedia("wii", "Mario Kart Wii", "Mario Kart Wii", null)
            assertEquals("hero_1.png", wiiMedia.heroFile?.name)
            assertEquals("title.png", wiiMedia.logoFile?.name)
            assertEquals("icon.png", wiiMedia.iconFile?.name)

            val appMedia = resolver.resolveMedia("android_app", null, "Fortnite", "com.epicgames.fortnite")
            assertEquals("slide_1.png", appMedia.heroFile?.name)
            assertEquals("icon.png", appMedia.iconFile?.name)
        } finally {
            tmp.deleteRecursively()
        }
    }
}
