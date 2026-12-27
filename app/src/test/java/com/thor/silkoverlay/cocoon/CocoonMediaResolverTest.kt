package com.thor.silkoverlay.cocoon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CocoonMediaResolverTest {

    @Test
    fun resolveTreeUriToPath_handlesPrimaryAndSdCardVolumes() {
        assertEquals(
            "/storage/emulated/0/Cocoon",
            CocoonMediaResolver.resolveTreeUriToPath("primary:Cocoon")
        )
        assertEquals(
            "/storage/emulated/0/Games/MyCocoon",
            CocoonMediaResolver.resolveTreeUriToPath("primary:Games/MyCocoon/")
        )
        assertEquals(
            "/storage/emulated/0",
            CocoonMediaResolver.resolveTreeUriToPath("primary:")
        )
        assertEquals(
            "/storage/1A2B-3C4D/Cocoon",
            CocoonMediaResolver.resolveTreeUriToPath("1A2B-3C4D:Cocoon")
        )
        assertEquals(
            "/storage/1A2B-3C4D/ROMs/Cocoon",
            CocoonMediaResolver.resolveTreeUriToPath("1A2B-3C4D:ROMs/Cocoon")
        )
    }

    @Test
    fun resolveTreeUriToPath_rejectsInvalidIds() {
        assertNull(CocoonMediaResolver.resolveTreeUriToPath(null))
        assertNull(CocoonMediaResolver.resolveTreeUriToPath(""))
        assertNull(CocoonMediaResolver.resolveTreeUriToPath("no-colon"))
        assertNull(CocoonMediaResolver.resolveTreeUriToPath("../bad:Cocoon"))
    }
}
