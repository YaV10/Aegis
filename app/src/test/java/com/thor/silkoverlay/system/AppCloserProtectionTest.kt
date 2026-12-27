package com.thor.silkoverlay.system

import com.thor.silkoverlay.ui.overlay.ExitTargetScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCloserProtectionTest {

    @Test
    fun protectsSystemVendorAndActiveLauncherPackages() {
        val cocoonPkg = "com.cocoon.shell"
        assertTrue(AppCloser.isProtectedPackage(cocoonPkg, cocoonPkg))
        assertTrue(AppCloser.isProtectedPackage("com.android.systemui", cocoonPkg))
        assertTrue(AppCloser.isProtectedPackage("com.odin.dualscreen.assistant", cocoonPkg))
        assertTrue(AppCloser.isProtectedPackage("com.odin.mapping", cocoonPkg))
        assertTrue(AppCloser.isProtectedPackage("com.thor.silkoverlay", cocoonPkg))
        assertTrue(AppCloser.isProtectedPackage(null, cocoonPkg))
        assertTrue(AppCloser.isProtectedPackage("", cocoonPkg))
    }

    @Test
    fun allowsClosingEmulatorsAndGames() {
        val cocoonPkg = "com.cocoon.shell"
        assertFalse(AppCloser.isProtectedPackage("com.retroarch.aarch64", cocoonPkg))
        assertFalse(AppCloser.isProtectedPackage("org.ppsspp.ppsspp", cocoonPkg))
        assertFalse(AppCloser.isProtectedPackage("org.dolphinemu.dolphinemu", cocoonPkg))
    }

    @Test
    fun exitTargetScope_defaultsAndCyclesCleanly() {
        assertEquals(ExitTargetScope.TOP_SCREEN, ExitTargetScope.defaultFor(topHasApp = true, bottomHasApp = true))
        assertEquals(ExitTargetScope.BOTTOM_SCREEN, ExitTargetScope.defaultFor(topHasApp = false, bottomHasApp = true))
        assertEquals(ExitTargetScope.TOP_SCREEN, ExitTargetScope.defaultFor(topHasApp = false, bottomHasApp = false))

        assertEquals(ExitTargetScope.BOTTOM_SCREEN, ExitTargetScope.TOP_SCREEN.next())
        assertEquals(ExitTargetScope.BOTH_SCREENS, ExitTargetScope.BOTTOM_SCREEN.next())
        assertEquals(ExitTargetScope.TOP_SCREEN, ExitTargetScope.BOTH_SCREENS.next())
    }
}
