package com.thor.silkoverlay

import android.app.AppOpsManager
import android.content.Context
import android.os.Build
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Process
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.thor.silkoverlay.cocoon.CocoonMediaResolver
import com.thor.silkoverlay.music.DiscoveredMusicPlayer
import com.thor.silkoverlay.music.MusicPlayerDiscovery
import com.thor.silkoverlay.service.SilkAccessibilityService
import com.thor.silkoverlay.service.SilkMonitorService
import com.thor.silkoverlay.system.AynMappingHomeClient
import com.thor.silkoverlay.system.AegisLocaleManager
import com.thor.silkoverlay.system.AppLanguage
import com.thor.silkoverlay.system.CocoonSoundEngine
import com.thor.silkoverlay.system.CocoonSoundPack
import com.thor.silkoverlay.system.DeviceCapabilitiesDetector
import com.thor.silkoverlay.system.StickNavigationRepeater
import com.thor.silkoverlay.system.UiSoundEvent
import com.thor.silkoverlay.ui.settings.AegisWalkthroughScreen
import com.thor.silkoverlay.ui.settings.InstalledAppEntry
import com.thor.silkoverlay.ui.settings.SettingsScreen
import com.thor.silkoverlay.ui.settings.SystemReadinessState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    private val app: SilkOverlayApp
        get() = application as SilkOverlayApp

    private var readiness by mutableStateOf(SystemReadinessState())
    private var soundPacks by mutableStateOf<List<CocoonSoundPack>>(emptyList())
    private var installedApps by mutableStateOf<List<InstalledAppEntry>>(emptyList())
    private var musicPlayers by mutableStateOf<List<DiscoveredMusicPlayer>>(emptyList())

    @Volatile
    private var activeControllerKeyHandler: ((KeyEvent) -> Boolean)? = null
    private val stickRepeater = StickNavigationRepeater()
    private var lastDpadRepeatTimeMs = 0L

    private val pickCocoonFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Throwable) {
        }
        val docId = try {
            DocumentsContract.getTreeDocumentId(uri)
        } catch (_: Throwable) {
            null
        }
        val resolved = CocoonMediaResolver.resolveTreeUriToPath(
            treeDocId = docId,
            primaryExternalDir = Environment.getExternalStorageDirectory().absolutePath
        )
        if (resolved != null) {
            app.preferences.update { it.copy(cocoonFolderPath = resolved) }
            app.playtimeTracker.mediaResolver.setCocoonRoot(resolved)
            soundPacks = CocoonSoundEngine.discoverSoundPacks(this, resolved)
            refreshReadiness(getString(R.string.settings_cocoon_folder_updated, resolved))
        } else {
            refreshReadiness(getString(R.string.settings_cocoon_folder_invalid_uri))
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val lang = AegisLocaleManager.readSavedLanguage(newBase)
        super.attachBaseContext(AegisLocaleManager.wrapContext(newBase, lang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SilkMonitorService.start(this)
        refreshReadiness()
        soundPacks = CocoonSoundEngine.discoverSoundPacks(this, app.preferences.config.value.cocoonFolderPath)
        musicPlayers = MusicPlayerDiscovery.discover(this)
        loadInstalledAppsAsync()

        setContent {
            val config by app.preferences.config.collectAsState()
            val dynamicAccent by app.dynamicAccentManager.currentAccent.collectAsState()
            var showWalkthrough by remember {
                mutableStateOf(!app.preferences.config.value.hasCompletedOnboarding)
            }

            if (showWalkthrough) {
                AegisWalkthroughScreen(
                    config = config,
                    dynamicAccent = dynamicAccent,
                    readiness = readiness,
                    onUpdateConfig = { transform -> app.preferences.update(transform) },
                    onOpenAccessibilitySettings = { openAccessibilitySettings() },
                    onOpenOverlayPermission = { openOverlayPermission() },
                    onOpenUsageAccessSettings = { openUsageAccessSettings() },
                    onOpenWriteSettings = { openWriteSettings() },
                    onOpenStorageSettings = { openStoragePermission() },
                    onPickCocoonFolder = { openCocoonFolderPicker() },
                    onRequestBatteryOptimization = { requestBatteryOptimizationExemption() },
                    onOpenMediaAccessSettings = { openNotificationListenerSettings() },
                    onPreviewOverlay = { triggerPreview() },
                    onRegisterKeyHandler = { handler -> activeControllerKeyHandler = handler },
                    onPlaySound = { ev -> app.soundEngine.play(ev) },
                    onFinish = {
                        app.preferences.update { it.copy(hasCompletedOnboarding = true) }
                        showWalkthrough = false
                    }
                )
            } else {
                SettingsScreen(
                    config = config,
                    dynamicAccent = dynamicAccent,
                    readiness = readiness,
                    soundPacks = soundPacks,
                    installedApps = installedApps,
                    musicPlayers = musicPlayers,
                    onPreviewSoundPack = { packId ->
                        app.soundEngine.configure(enabled = true, packId = packId)
                        lifecycleScope.launch {
                            delay(180L)
                            app.soundEngine.play(UiSoundEvent.SELECT, forcePreview = true)
                        }
                    },
                    onUpdateConfig = { transform -> app.preferences.update(transform) },
                    onChangeLanguage = { nextLang ->
                        app.preferences.update { it.copy(appLanguage = nextLang) }
                        AegisLocaleManager.applyAppLanguage(this@MainActivity, nextLang)
                        soundPacks = CocoonSoundEngine.discoverSoundPacks(this@MainActivity, app.preferences.config.value.cocoonFolderPath)
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            recreate()
                        }
                    },
                    onOpenAccessibilitySettings = { openAccessibilitySettings() },
                    onOpenOverlayPermission = { openOverlayPermission() },
                    onOpenUsageAccessSettings = { openUsageAccessSettings() },
                    onOpenWriteSettings = { openWriteSettings() },
                    onOpenStorageSettings = { openStoragePermission() },
                    onPickCocoonFolder = { openCocoonFolderPicker() },
                    onRequestBatteryOptimization = { requestBatteryOptimizationExemption() },
                    onOpenMediaAccessSettings = { openNotificationListenerSettings() },
                    onPreviewOverlay = { triggerPreview() },
                    onReplayWalkthrough = { showWalkthrough = true },
                    onRegisterKeyHandler = { handler -> activeControllerKeyHandler = handler },
                    onPlaySound = { ev -> app.soundEngine.play(ev) }
                )
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val handler = activeControllerKeyHandler
        if (handler != null && isControllerNavKey(event.keyCode)) {
            if (event.action == KeyEvent.ACTION_DOWN && isDpadKey(event.keyCode)) {
                val now = SystemClock.uptimeMillis()
                if (event.repeatCount > 0) {
                    if (now - lastDpadRepeatTimeMs < DPAD_REPEAT_MIN_INTERVAL_MS) {
                        return true
                    }
                }
                lastDpadRepeatTimeMs = now
            }
            if (handler(event)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val handler = activeControllerKeyHandler
        if (handler != null &&
            (event.isFromSource(InputDevice.SOURCE_JOYSTICK) ||
                event.isFromSource(InputDevice.SOURCE_GAMEPAD))
        ) {
            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                val stickX = event.getAxisValue(MotionEvent.AXIS_X)
                val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
                val rawX = if (abs(hatX) > abs(stickX)) hatX else stickX

                val stickY = event.getAxisValue(MotionEvent.AXIS_Y)
                val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
                val rawY = if (abs(hatY) > abs(stickY)) hatY else stickY

                val (dx, dy) = stickRepeater.onAxes(rawX, rawY, SystemClock.uptimeMillis())
                if (dx != 0) {
                    val code = if (dx < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                    handler(KeyEvent(KeyEvent.ACTION_DOWN, code))
                }
                if (dy != 0) {
                    val code = if (dy < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
                    handler(KeyEvent(KeyEvent.ACTION_DOWN, code))
                }
            } else if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                stickRepeater.reset()
            }
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun isDpadKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_DPAD_UP ||
            keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
            keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
            keyCode == KeyEvent.KEYCODE_DPAD_RIGHT

    private fun isControllerNavKey(keyCode: Int): Boolean = keyCode in CONTROLLER_KEYS

    override fun onResume() {
        super.onResume()
        refreshReadiness()
        soundPacks = CocoonSoundEngine.discoverSoundPacks(this, app.preferences.config.value.cocoonFolderPath)
        musicPlayers = MusicPlayerDiscovery.discover(this)
        if (installedApps.isEmpty()) loadInstalledAppsAsync()
    }

    private fun loadInstalledAppsAsync() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    val pm = packageManager
                    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    @Suppress("DEPRECATION")
                    val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                    val byPkg = LinkedHashMap<String, InstalledAppEntry>()
                    for (ri in resolved) {
                        val pkg = ri.activityInfo?.packageName ?: continue
                        if (pkg == packageName || pkg == "com.thor.silkoverlay") continue
                        if (pkg in byPkg) continue
                        val label = try {
                            ri.loadLabel(pm).toString().ifBlank { pkg }
                        } catch (_: Throwable) {
                            pkg
                        }
                        byPkg[pkg] = InstalledAppEntry(packageName = pkg, label = label)
                    }
                    byPkg.values.sortedBy { it.label.lowercase() }
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            installedApps = loaded
        }
    }

    private fun refreshReadiness(feedback: String? = readiness.statusFeedback) {
        val caps = DeviceCapabilitiesDetector.detect(this)
        val hasAllFiles = CocoonMediaResolver.isStorageAccessGranted()
        val cocoonRootPath = app.playtimeTracker.mediaResolver.getCocoonRoot().absolutePath
        readiness = SystemReadinessState(
            pServerAvailable = caps.hasPServer,
            mappingServiceInstalled = caps.hasMappingService,
            mappingConnected = app.homeCoordinator.isMappingConnected,
            accessibilityEnabled = isAccessibilityServiceEnabled(),
            canDrawOverlays = Settings.canDrawOverlays(this),
            hasUsageStatsAccess = hasUsageStatsPermission(),
            canWriteSettings = Settings.System.canWrite(this),
            hasAllFilesPermission = hasAllFiles,
            cocoonFolderPath = cocoonRootPath,
            hasCocoonStorageAccess = hasAllFiles &&
                app.playtimeTracker.mediaResolver.hasValidCocoonContent(),
            hasSecondaryDisplay = caps.hasSecondaryDisplay,
            isIgnoringBatteryOptimizations = caps.isIgnoringBatteryOptimizations,
            hasMediaSessionAccess = caps.hasMediaSessionAccess,
            supports120Hz = caps.supports120Hz,
            supportsJoystickLed = caps.supportsJoystickLed,
            statusFeedback = feedback
        )
    }

    private fun openNotificationListenerSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Throwable) {
        }
    }

    private fun requestBatteryOptimizationExemption() {
        try {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Throwable) {
            }
        }
    }

    private fun hasUsageStatsPermission(): Boolean {
        return try {
            val appOps = getSystemService(AppOpsManager::class.java) ?: return false
            val mode = appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                packageName
            )
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Throwable) {
            false
        }
    }

    private fun openUsageAccessSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_USAGE_ACCESS_SETTINGS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (_: Throwable) {
            }
        }
    }

    private fun openCocoonFolderPicker() {
        try {
            pickCocoonFolderLauncher.launch(null)
        } catch (_: Throwable) {
            Toast.makeText(
                this,
                getString(R.string.settings_cocoon_folder_invalid_uri),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun triggerPreview() {
        if (!app.homeCoordinator.isAccessibilityActive && !Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                getString(R.string.toast_enable_overlay_first),
                Toast.LENGTH_LONG
            ).show()
            openOverlayPermission()
            return
        }
        app.homeCoordinator.showOverlayPreview()
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Throwable) {
        }
    }

    private fun openOverlayPermission() {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    private fun openWriteSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    private fun openStoragePermission() {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (_: Throwable) {
            }
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        if (app.homeCoordinator.isAccessibilityActive) return true
        val expected = ComponentName(this, SilkAccessibilityService::class.java).flattenToString()
        val shortExpected = ComponentName(this, SilkAccessibilityService::class.java).flattenToShortString()
        val enabled = try {
            Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty()
        } catch (_: Throwable) {
            ""
        }
        return enabled.split(':').any {
            it.equals(expected, ignoreCase = true) || it.equals(shortExpected, ignoreCase = true)
        }
    }

    companion object {
        private const val DPAD_REPEAT_MIN_INTERVAL_MS = 170L
        private val CONTROLLER_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1,
            KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_BUTTON_START,
            KeyEvent.KEYCODE_BACK
        )
    }
}
