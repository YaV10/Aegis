package com.thor.silkoverlay.music

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.thor.silkoverlay.R
import com.thor.silkoverlay.system.AegisLocaleManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Connects to Square (`dev.lelonio.square/.playback.PlaybackService`) through AndroidX Media3
 * `MediaLibraryService` / `MediaBrowser` for background playback control, offline/online library
 * browsing, queue fallback, and async album artwork decoding.
 */
class SquareMusicController(private val appContext: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = ContextCompat.getMainExecutor(appContext)
    private val artworkExecutor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "SilkMusicArtwork").apply { isDaemon = true }
    }

    private val _state = MutableStateFlow(
        MusicPlaybackState(isSquareInstalled = isSquareInstalled())
    )
    val state: StateFlow<MusicPlaybackState> = _state

    private val _currentArtwork = MutableStateFlow<ImageBitmap?>(null)
    val currentArtwork: StateFlow<ImageBitmap?> = _currentArtwork

    private val _browseArtworks = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val browseArtworks: StateFlow<Map<String, ImageBitmap>> = _browseArtworks

    private val systemBridge = SystemMediaSessionBridge(appContext)
    @Volatile
    private var preferredPackage: String = MusicPlayerDiscovery.AUTO_PACKAGE
    private var activePlayer: DiscoveredMusicPlayer? = null
    private var lastSystemQueueIds: List<Long> = emptyList()

    private var browserFuture: ListenableFuture<MediaBrowser>? = null
    private var browser: MediaBrowser? = null
    private var pendingToggleAfterConnect = false
    private var pendingRefreshAfterConnect = false
    @Volatile
    private var isOverlayVisible = false
    private var reconnectAttempts = 0
    private var currentFolderMediaItems: List<MediaItem> = emptyList()
    private var lastArtworkKeyLoaded: String? = null
    private val artworkCache = LinkedHashMap<String, ImageBitmap>(32, 0.75f, true)
    private val artworkInFlight = mutableSetOf<String>()

    private fun resCtx(): Context = AegisLocaleManager.localizedResourcesContext(appContext)

    fun configurePreferredPackage(pkg: String) {
        val clean = pkg.trim().ifEmpty { MusicPlayerDiscovery.AUTO_PACKAGE }
        if (clean == preferredPackage) return
        preferredPackage = clean
        mainHandler.post {
            val discovered = MusicPlayerDiscovery.discover(appContext)
            val target = MusicPlayerDiscovery.resolvePreferred(discovered, preferredPackage)
            val changed = target?.packageName != activePlayer?.packageName
            activePlayer = target
            if (target != null) {
                _state.value = _state.value.copy(
                    sourceLabel = target.label,
                    sourcePackage = target.packageName,
                    isSquareInstalled = true
                )
            }
            if (changed && (browser != null || browserFuture != null || isOverlayVisible)) {
                reconnectAttempts = 0
                currentFolderMediaItems = emptyList()
                disconnectInternal()
                if (target != null) connectIfNeeded()
                else syncSystemSessionFallback()
            }
        }
    }

    fun activeSourcePackage(): String? =
        _state.value.sourcePackage ?: activePlayer?.packageName

    private val connectTimeoutRunnable = Runnable {
        if (browser == null && browserFuture != null) {
            Log.w(TAG, "MediaBrowser connection timed out after ${CONNECT_TIMEOUT_MS}ms; resetting")
            disconnectInternal(preserveRetryState = true)
            if (!syncSystemSessionFallback()) {
                _state.value = _state.value.copy(
                    connectionState = MusicConnectionState.ERROR,
                    isLoadingBrowse = false,
                    browseError = resCtx().getString(R.string.music_error_connect)
                )
            }
            scheduleAutoReconnectIfVisible(RETRY_DELAY_RETRY_MS)
        }
    }

    private val autoReconnectRunnable = Runnable {
        if (isOverlayVisible && activeBrowser() == null && browserFuture == null && isSquareInstalled()) {
            Log.i(TAG, "Auto-reconnecting to Square MediaBrowser (attempt ${reconnectAttempts + 1}/$MAX_RECONNECT_ATTEMPTS)")
            connectIfNeeded()
        }
    }

    private val browserListener = object : MediaBrowser.Listener {
        override fun onDisconnected(controller: MediaController) {
            mainHandler.post {
                Log.w(TAG, "Square MediaBrowser disconnected (app restarted or killed)")
                val wasCurrent = browser === controller || browser != null
                if (!wasCurrent) return@post
                disconnectInternal(preserveRetryState = true)
                _state.value = _state.value.copy(
                    connectionState = MusicConnectionState.DISCONNECTED,
                    isLoadingBrowse = false,
                    isPlaying = false,
                    isBuffering = false
                )
                scheduleAutoReconnectIfVisible(RETRY_DELAY_DISCONNECT_MS)
            }
        }
    }

    private val idleDisconnectRunnable = Runnable {
        if (!_state.value.isPlaying) {
            Log.i(TAG, "Idle timeout reached while paused; disconnecting MediaBrowser")
            disconnectInternal()
        }
    }

    private fun activeBrowser(): MediaBrowser? {
        val b = browser ?: return null
        if (!b.isConnected) {
            Log.w(TAG, "Stale disconnected MediaBrowser detected; resetting")
            disconnectInternal(preserveRetryState = true)
            return null
        }
        return b
    }

    private fun scheduleAutoReconnectIfVisible(delayMs: Long) {
        if (!isOverlayVisible || !isSquareInstalled()) return
        if (reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) return
        reconnectAttempts += 1
        mainHandler.removeCallbacks(autoReconnectRunnable)
        mainHandler.postDelayed(autoReconnectRunnable, delayMs)
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            syncPlaybackSnapshot()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncPlaybackSnapshot()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                mainHandler.removeCallbacks(idleDisconnectRunnable)
            }
            syncPlaybackSnapshot()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncPlaybackSnapshot()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            syncPlaybackSnapshot()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            syncPlaybackSnapshot()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            syncPlaybackSnapshot()
            val curCrumbId = _state.value.breadcrumbs.lastOrNull()?.mediaId
            when {
                curCrumbId == QUEUE_VIRTUAL_ID || _state.value.usingQueueFallback -> {
                    loadQueueItems()
                }
                _state.value.breadcrumbs.size == 1 && !_state.value.isLoadingBrowse -> {
                    if (_state.value.browseItems.isEmpty() && timeline.windowCount > 0) {
                        loadQueueItems()
                    } else {
                        syncRootQueueItemCount()
                    }
                }
            }
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            syncPlaybackSnapshot()
        }
    }

    fun isSquareInstalled(): Boolean {
        val players = MusicPlayerDiscovery.discover(appContext)
        return players.isNotEmpty() || systemBridge.readSnapshot() != null
    }

    private fun resolveTargetPlayer(): DiscoveredMusicPlayer? {
        val players = MusicPlayerDiscovery.discover(appContext)
        return MusicPlayerDiscovery.resolvePreferred(players, preferredPackage)
    }

    private fun resolveBrowseCapablePlayer(): DiscoveredMusicPlayer? {
        val players = MusicPlayerDiscovery.discover(appContext)
        val browseable = players.filter { MusicPlayerDiscovery.supportsThirdPartyBrowse(it) }
        return MusicPlayerDiscovery.resolvePreferred(browseable, preferredPackage)
    }

    private fun syncSystemSessionFallback(): Boolean {
        val sysSnap = systemBridge.readSnapshot(preferredPackage) ?: return false
        val browserPlaying = activeBrowser()?.isPlaying == true
        val browserHasTrack = activeBrowser()?.currentMediaItem != null &&
            !(activeBrowser()?.mediaMetadata?.title ?: activeBrowser()?.currentMediaItem?.mediaMetadata?.title).isNullOrBlank()
        val shouldUseSystem = (sysSnap.isPlaying && !browserPlaying) ||
            (activeBrowser() == null) ||
            (!browserHasTrack && sysSnap.title.isNotBlank())
        if (!shouldUseSystem) return false

        lastSystemQueueIds = sysSnap.queueIds
        val prevArtKey = lastArtworkKeyLoaded
        val artKey = sysSnap.artworkKey
        val shouldKeepQueue = activeBrowser() == null && sysSnap.queueItems.isNotEmpty()

        _state.value = _state.value.copy(
            connectionState = if (activeBrowser() != null) MusicConnectionState.CONNECTED else MusicConnectionState.CONNECTED,
            sourceLabel = sysSnap.appLabel,
            sourcePackage = sysSnap.packageName,
            isUsingSystemSession = true,
            isSquareInstalled = true,
            hasActiveTrack = sysSnap.title.isNotBlank(),
            isPlaying = sysSnap.isPlaying,
            isBuffering = sysSnap.isBuffering,
            title = sysSnap.title,
            artist = sysSnap.artist,
            album = sysSnap.album,
            artworkKey = artKey,
            positionMs = sysSnap.positionMs,
            durationMs = sysSnap.durationMs,
            canSkipPrevious = sysSnap.canSkipPrevious,
            canSkipNext = sysSnap.canSkipNext,
            canSeek = sysSnap.canSeek,
            queueSize = sysSnap.queueItems.size,
            queueIndex = sysSnap.activeQueueIndex,
            browseItems = if (shouldKeepQueue) sysSnap.queueItems else _state.value.browseItems,
            usingQueueFallback = if (shouldKeepQueue) true else _state.value.usingQueueFallback,
            browseError = null
        )

        if (artKey != null && artKey != prevArtKey) {
            lastArtworkKeyLoaded = artKey
            if (sysSnap.artworkBitmap != null) {
                val img = sysSnap.artworkBitmap.asImageBitmap()
                putArtworkCache(artKey, img)
                _currentArtwork.value = img
            } else {
                loadTrackArtwork(artKey, null, sysSnap.artworkUri)
            }
        }
        return true
    }

    fun onOverlayOpened() {
        mainHandler.post {
            isOverlayVisible = true
            mainHandler.removeCallbacks(idleDisconnectRunnable)
            // Layer 1 (Primary): Universal reactive Android MediaSession listener
            systemBridge.startListening {
                mainHandler.post {
                    if (isOverlayVisible) syncSystemSessionFallback()
                }
            }
            val sysUsed = syncSystemSessionFallback()

            // Layer 2 (Bonus): MediaBrowser library browsing ONLY for open players
            val target = resolveTargetPlayer()
            val browseTarget = target?.takeIf { MusicPlayerDiscovery.supportsThirdPartyBrowse(it) }
                ?: resolveBrowseCapablePlayer()?.takeIf {
                    preferredPackage == MusicPlayerDiscovery.AUTO_PACKAGE &&
                        (!sysUsed || _state.value.sourcePackage == it.packageName)
                }

            if (browseTarget == null) {
                if (!sysUsed) {
                    if (!systemBridge.hasAccess()) {
                        _state.value = _state.value.copy(
                            isSquareInstalled = target != null,
                            isUsingSystemSession = true,
                            sourceLabel = resCtx().getString(R.string.ov_tab_music),
                            connectionState = MusicConnectionState.CONNECTED,
                            canSkipPrevious = true,
                            canSkipNext = true,
                            browseError = resCtx().getString(R.string.music_media_keys_hint)
                        )
                    } else if (target == null) {
                        _state.value = _state.value.copy(
                            isSquareInstalled = false,
                            isUsingSystemSession = false,
                            connectionState = MusicConnectionState.NOT_INSTALLED
                        )
                    } else {
                        _state.value = _state.value.copy(
                            isSquareInstalled = true,
                            isUsingSystemSession = true,
                            sourceLabel = target.label,
                            sourcePackage = target.packageName,
                            connectionState = MusicConnectionState.CONNECTED,
                            browseError = resCtx().getString(R.string.music_system_session_hint, target.label)
                        )
                    }
                }
                return@post
            }

            val switchedTarget = activePlayer?.packageName != browseTarget.packageName
            activePlayer = browseTarget
            if (!sysUsed) {
                _state.value = _state.value.copy(
                    sourceLabel = browseTarget.label,
                    sourcePackage = browseTarget.packageName,
                    isSquareInstalled = true
                )
            } else {
                _state.value = _state.value.copy(isSquareInstalled = true)
            }
            val b = activeBrowser()
            if (b != null && !switchedTarget) {
                syncPlaybackSnapshot()
                if ((_state.value.browseItems.isEmpty() || _state.value.browseError != null) &&
                    !_state.value.isLoadingBrowse
                ) {
                    loadLibraryRoot()
                }
            } else {
                if (switchedTarget) disconnectInternal()
                reconnectAttempts = 0
                connectIfNeeded()
            }
        }
    }

    fun onOverlayClosed() {
        mainHandler.post {
            isOverlayVisible = false
            systemBridge.stopListening()
            mainHandler.removeCallbacks(autoReconnectRunnable)
            mainHandler.removeCallbacks(idleDisconnectRunnable)
            if (!_state.value.isPlaying && browser != null) {
                mainHandler.postDelayed(idleDisconnectRunnable, IDLE_DISCONNECT_DELAY_MS)
            }
        }
    }

    fun pollPosition() {
        if (syncSystemSessionFallback()) return
        val b = activeBrowser() ?: return
        if (!_state.value.hasActiveTrack) return
        val pos = b.currentPosition.coerceAtLeast(0L)
        val dur = b.duration.let { if (it == C.TIME_UNSET || it < 0L) 0L else it }
        if (pos != _state.value.positionMs || dur != _state.value.durationMs) {
            _state.value = _state.value.copy(
                positionMs = pos,
                durationMs = dur,
                isPlaying = b.isPlaying,
                isBuffering = b.playbackState == Player.STATE_BUFFERING
            )
        }
    }

    fun refreshLibrary() {
        mainHandler.post {
            val sysUsed = syncSystemSessionFallback()
            val target = resolveBrowseCapablePlayer()
            if (target == null) {
                if (!sysUsed) {
                    val anyPlayer = resolveTargetPlayer()
                    _state.value = _state.value.copy(
                        isSquareInstalled = anyPlayer != null,
                        isUsingSystemSession = anyPlayer != null || !systemBridge.hasAccess(),
                        connectionState = if (anyPlayer == null && systemBridge.hasAccess()) {
                            MusicConnectionState.NOT_INSTALLED
                        } else {
                            MusicConnectionState.CONNECTED
                        }
                    )
                }
                return@post
            }
            val switched = activePlayer?.packageName != target.packageName
            activePlayer = target
            reconnectAttempts = 0
            val b = activeBrowser()
            if (switched || b == null ||
                _state.value.connectionState != MusicConnectionState.CONNECTED ||
                _state.value.browseError != null ||
                _state.value.browseItems.isEmpty()
            ) {
                Log.i(TAG, "refreshLibrary forcing clean reconnect to ${target.packageName}")
                pendingRefreshAfterConnect = true
                disconnectInternal()
                connectIfNeeded()
                return@post
            }
            val currentFolder = _state.value.breadcrumbs.lastOrNull()
            when {
                currentFolder?.mediaId == QUEUE_VIRTUAL_ID -> loadQueueItems()
                currentFolder != null && !_state.value.usingQueueFallback -> loadChildren(currentFolder.mediaId)
                else -> loadLibraryRoot()
            }
        }
    }

    fun browseInto(item: MusicBrowseItem) {
        mainHandler.post {
            val b = activeBrowser()
            if (b == null) {
                pendingRefreshAfterConnect = true
                connectIfNeeded()
                return@post
            }
            val nextBreadcrumbs = _state.value.breadcrumbs + MusicBrowseBreadcrumb(item.mediaId, item.title)
            if (item.mediaId == QUEUE_VIRTUAL_ID) {
                _state.value = _state.value.copy(
                    breadcrumbs = nextBreadcrumbs,
                    browseError = null
                )
                loadQueueItems()
                return@post
            }
            _state.value = _state.value.copy(
                breadcrumbs = nextBreadcrumbs,
                usingQueueFallback = false,
                browseError = null
            )
            loadChildren(item.mediaId)
        }
    }

    fun navigateUp(): Boolean {
        val crumbs = _state.value.breadcrumbs
        if (crumbs.size <= 1) return false
        val target = crumbs.dropLast(1)
        _state.value = _state.value.copy(
            breadcrumbs = target,
            usingQueueFallback = false,
            browseError = null
        )
        if (target.last().mediaId == QUEUE_VIRTUAL_ID) {
            loadQueueItems()
        } else {
            loadChildren(target.last().mediaId)
        }
        return true
    }

    fun togglePlayPause() {
        mainHandler.post {
            if (_state.value.isUsingSystemSession) {
                systemBridge.togglePlayPause()
                mainHandler.postDelayed({ syncSystemSessionFallback() }, 150L)
                return@post
            }
            val b = activeBrowser()
            if (b == null) {
                if (systemBridge.readSnapshot() != null) {
                    systemBridge.togglePlayPause()
                    mainHandler.postDelayed({ syncSystemSessionFallback() }, 150L)
                    return@post
                }
                if (resolveTargetPlayer() != null) {
                    pendingToggleAfterConnect = true
                    connectIfNeeded()
                } else {
                    SystemMediaSessionBridge.dispatchMediaKeyPlayPause(appContext)
                }
                return@post
            }
            try {
                if (b.isPlaying) {
                    b.pause()
                } else if (b.playbackState == Player.STATE_IDLE && b.mediaItemCount > 0) {
                    b.prepare()
                    b.play()
                } else {
                    b.play()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "togglePlayPause failed", t)
            }
        }
    }

    fun skipNext() {
        mainHandler.post {
            if (_state.value.isUsingSystemSession) {
                systemBridge.skipNext()
                mainHandler.postDelayed({ syncSystemSessionFallback() }, 200L)
                return@post
            }
            val b = activeBrowser() ?: return@post
            try {
                if (b.hasNextMediaItem() || b.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)) {
                    b.seekToNext()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "skipNext failed", t)
            }
        }
    }

    fun skipPrevious() {
        mainHandler.post {
            if (_state.value.isUsingSystemSession) {
                systemBridge.skipPrevious()
                mainHandler.postDelayed({ syncSystemSessionFallback() }, 200L)
                return@post
            }
            val b = activeBrowser() ?: return@post
            try {
                if (b.hasPreviousMediaItem() || b.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS)) {
                    b.seekToPrevious()
                } else if (b.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) {
                    b.seekTo(0L)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "skipPrevious failed", t)
            }
        }
    }

    fun toggleShuffle() {
        mainHandler.post {
            val b = activeBrowser() ?: return@post
            try {
                b.shuffleModeEnabled = !b.shuffleModeEnabled
            } catch (t: Throwable) {
                Log.w(TAG, "toggleShuffle failed", t)
            }
        }
    }

    fun cycleRepeatMode() {
        mainHandler.post {
            val b = activeBrowser() ?: return@post
            val nextMode = when (b.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            try {
                b.repeatMode = nextMode
            } catch (t: Throwable) {
                Log.w(TAG, "cycleRepeatMode failed", t)
            }
        }
    }

    fun seekTo(positionMs: Long) {
        mainHandler.post {
            val dur = _state.value.durationMs
            val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
            if (_state.value.isUsingSystemSession) {
                systemBridge.seekTo(clamped)
                _state.value = _state.value.copy(positionMs = clamped)
                return@post
            }
            val b = activeBrowser() ?: return@post
            try {
                b.seekTo(clamped)
                _state.value = _state.value.copy(positionMs = clamped)
            } catch (t: Throwable) {
                Log.w(TAG, "seekTo failed", t)
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        val cur = _state.value
        val target = MusicFormatters.seekPositionForStep(cur.positionMs, cur.durationMs, deltaMs)
        seekTo(target)
    }

    fun playBrowseItem(item: MusicBrowseItem) {
        mainHandler.post {
            if (item.mediaId.startsWith("sysq_")) {
                val qId = item.mediaId.removePrefix("sysq_").toLongOrNull()
                if (qId != null) {
                    systemBridge.skipToQueueId(qId)
                    mainHandler.postDelayed({ syncSystemSessionFallback() }, 200L)
                }
                return@post
            }
            val b = activeBrowser() ?: run {
                connectIfNeeded()
                return@post
            }
            try {
                if (_state.value.usingQueueFallback) {
                    val idx = _state.value.browseItems.indexOfFirst { it.mediaId == item.mediaId }
                    if (idx >= 0 && idx < b.mediaItemCount) {
                        b.seekTo(idx, 0L)
                        b.play()
                    }
                    return@post
                }

                val clickedMediaItem = currentFolderMediaItems.firstOrNull { it.mediaId == item.mediaId }
                if (clickedMediaItem == null) {
                    Log.w(TAG, "playBrowseItem: mediaId=${item.mediaId} not found in currentFolderMediaItems")
                    return@post
                }

                if (!item.isBrowsable && item.isPlayable) {
                    val playableSiblings = currentFolderMediaItems.filter {
                        it.mediaMetadata.isPlayable == true
                    }
                    val startIdx = playableSiblings.indexOfFirst { it.mediaId == item.mediaId }
                    if (playableSiblings.isNotEmpty() && startIdx >= 0 &&
                        b.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                    ) {
                        b.setMediaItems(playableSiblings, startIdx, C.TIME_UNSET)
                    } else {
                        b.setMediaItem(clickedMediaItem)
                    }
                } else {
                    b.setMediaItem(clickedMediaItem)
                }
                b.prepare()
                b.play()
                Log.i(TAG, "Playing Square mediaItem id=${item.mediaId} title=${item.title}")
            } catch (t: Throwable) {
                Log.w(TAG, "playBrowseItem failed for id=${item.mediaId}", t)
                _state.value = _state.value.copy(
                    browseError = resCtx().getString(R.string.music_error_play_item, item.title)
                )
            }
        }
    }

    fun playAllInCurrentFolder() {
        mainHandler.post {
            val b = activeBrowser() ?: return@post
            val playables = currentFolderMediaItems.filter { it.mediaMetadata.isPlayable == true }
            if (playables.isEmpty()) return@post
            try {
                b.setMediaItems(playables, 0, C.TIME_UNSET)
                b.prepare()
                b.play()
                Log.i(TAG, "Playing all ${playables.size} playable items in current folder")
            } catch (t: Throwable) {
                Log.w(TAG, "playAllInCurrentFolder failed", t)
            }
        }
    }

    fun release() {
        isOverlayVisible = false
        systemBridge.stopListening()
        mainHandler.removeCallbacks(idleDisconnectRunnable)
        mainHandler.removeCallbacks(connectTimeoutRunnable)
        mainHandler.removeCallbacks(autoReconnectRunnable)
        disconnectInternal()
        artworkExecutor.shutdownNow()
    }

    private fun connectIfNeeded() {
        if (activeBrowser() != null || browserFuture != null) return
        val target = resolveBrowseCapablePlayer()
        if (target == null) {
            if (!syncSystemSessionFallback()) {
                val anyPlayer = resolveTargetPlayer()
                _state.value = _state.value.copy(
                    isSquareInstalled = anyPlayer != null,
                    isUsingSystemSession = anyPlayer != null,
                    connectionState = if (anyPlayer != null) MusicConnectionState.CONNECTED else MusicConnectionState.NOT_INSTALLED
                )
            }
            return
        }
        activePlayer = target
        mainHandler.removeCallbacks(autoReconnectRunnable)
        _state.value = _state.value.copy(
            sourceLabel = target.label,
            sourcePackage = target.packageName,
            isSquareInstalled = true,
            connectionState = MusicConnectionState.CONNECTING,
            browseError = null
        )
        val component = ComponentName(target.packageName, target.serviceClassName)
        Log.i(TAG, "Connecting MediaBrowser to ${component.flattenToShortString()}")
        val token = SessionToken(appContext, component)
        val future = MediaBrowser.Builder(appContext, token)
            .setListener(browserListener)
            .buildAsync()
        browserFuture = future
        mainHandler.removeCallbacks(connectTimeoutRunnable)
        mainHandler.postDelayed(connectTimeoutRunnable, CONNECT_TIMEOUT_MS)
        future.addListener(
            {
                if (browserFuture !== future) return@addListener
                mainHandler.removeCallbacks(connectTimeoutRunnable)
                try {
                    val connected = future.get()
                    browser = connected
                    reconnectAttempts = 0
                    connected.addListener(playerListener)
                    Log.i(
                        TAG,
                        "Connected to ${target.label} MediaBrowser (commands=${connected.availableCommands.size()}, " +
                            "mediaItems=${connected.mediaItemCount}, isPlaying=${connected.isPlaying})"
                    )
                    _state.value = _state.value.copy(
                        sourceLabel = target.label,
                        sourcePackage = target.packageName,
                        connectionState = MusicConnectionState.CONNECTED,
                        browseError = null
                    )
                    syncPlaybackSnapshot()
                    if (pendingToggleAfterConnect) {
                        pendingToggleAfterConnect = false
                        togglePlayPause()
                    }
                    pendingRefreshAfterConnect = false
                    loadLibraryRoot()
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to connect to ${target.label} MediaBrowser", t)
                    disconnectInternal(preserveRetryState = true)
                    pendingToggleAfterConnect = false
                    pendingRefreshAfterConnect = false
                    if (!syncSystemSessionFallback()) {
                        _state.value = _state.value.copy(
                            connectionState = MusicConnectionState.ERROR,
                            browseError = resCtx().getString(R.string.music_error_connect_player, target.label)
                        )
                    }
                    scheduleAutoReconnectIfVisible(RETRY_DELAY_DISCONNECT_MS)
                }
            },
            mainExecutor
        )
    }

    private fun disconnectInternal(preserveRetryState: Boolean = false) {
        mainHandler.removeCallbacks(connectTimeoutRunnable)
        if (!preserveRetryState) {
            mainHandler.removeCallbacks(autoReconnectRunnable)
        }
        val b = browser
        browser = null
        val f = browserFuture
        browserFuture = null
        try {
            b?.removeListener(playerListener)
        } catch (_: Throwable) {
        }
        try {
            if (f != null) {
                MediaBrowser.releaseFuture(f)
            } else {
                b?.release()
            }
        } catch (_: Throwable) {
        }
        if (_state.value.connectionState == MusicConnectionState.CONNECTED ||
            _state.value.connectionState == MusicConnectionState.CONNECTING
        ) {
            _state.value = _state.value.copy(connectionState = MusicConnectionState.DISCONNECTED)
        }
    }

    private fun loadLibraryRoot() {
        val b = activeBrowser() ?: run {
            scheduleAutoReconnectIfVisible(RETRY_DELAY_DISCONNECT_MS)
            return
        }
        _state.value = _state.value.copy(isLoadingBrowse = true, browseError = null)
        val future = try {
            b.getLibraryRoot(null)
        } catch (t: Throwable) {
            Log.w(TAG, "getLibraryRoot threw", t)
            if (!b.isConnected) {
                disconnectInternal(preserveRetryState = true)
                _state.value = _state.value.copy(isLoadingBrowse = false)
                scheduleAutoReconnectIfVisible(RETRY_DELAY_RETRY_MS)
                return
            }
            _state.value = _state.value.copy(
                isLoadingBrowse = false,
                browseError = resCtx().getString(R.string.music_error_library_unavailable)
            )
            populateQueueFallbackIfPossible()
            return
        }
        future.addListener(
            {
                try {
                    val result = future.get()
                    val rootItem = result.value
                    Log.i(
                        TAG,
                        "getLibraryRoot resultCode=${result.resultCode}, " +
                            "rootId=${rootItem?.mediaId}, title=${rootItem?.mediaMetadata?.title}"
                    )
                    if (result.resultCode == LibraryResult.RESULT_SUCCESS && rootItem != null) {
                        val rootId = rootItem.mediaId
                        val rootTitle = rootItem.mediaMetadata.title?.toString()
                            ?.takeIf { it.isNotBlank() }
                            ?: resCtx().getString(R.string.music_library_default_title)
                        _state.value = _state.value.copy(
                            libraryRootId = rootId,
                            breadcrumbs = listOf(MusicBrowseBreadcrumb(rootId, rootTitle)),
                            usingQueueFallback = false
                        )
                        loadChildren(rootId)
                    } else {
                        Log.w(TAG, "getLibraryRoot returned code=${result.resultCode}; using queue fallback")
                        _state.value = _state.value.copy(isLoadingBrowse = false)
                        if (!populateQueueFallbackIfPossible()) {
                            _state.value = _state.value.copy(
                                browseError = resCtx().getString(R.string.music_error_root_unavailable, result.resultCode)
                            )
                        }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "getLibraryRoot failed", t)
                    if (!b.isConnected) {
                        disconnectInternal(preserveRetryState = true)
                        _state.value = _state.value.copy(isLoadingBrowse = false)
                        scheduleAutoReconnectIfVisible(RETRY_DELAY_RETRY_MS)
                        return@addListener
                    }
                    _state.value = _state.value.copy(isLoadingBrowse = false)
                    if (!populateQueueFallbackIfPossible()) {
                        _state.value = _state.value.copy(
                            browseError = resCtx().getString(R.string.music_error_library_read)
                        )
                    }
                }
            },
            mainExecutor
        )
    }

    private fun loadChildren(parentId: String) {
        val b = activeBrowser() ?: run {
            scheduleAutoReconnectIfVisible(RETRY_DELAY_DISCONNECT_MS)
            return
        }
        _state.value = _state.value.copy(isLoadingBrowse = true, browseError = null)
        val future = try {
            b.getChildren(parentId, 0, PAGE_SIZE, null)
        } catch (t: Throwable) {
            Log.w(TAG, "getChildren($parentId) threw", t)
            if (!b.isConnected) {
                disconnectInternal(preserveRetryState = true)
                _state.value = _state.value.copy(isLoadingBrowse = false)
                scheduleAutoReconnectIfVisible(RETRY_DELAY_RETRY_MS)
                return
            }
            _state.value = _state.value.copy(
                isLoadingBrowse = false,
                browseError = resCtx().getString(R.string.music_error_folder_load)
            )
            return
        }
        future.addListener(
            {
                try {
                    val result = future.get()
                    val rawItems = result.value?.toList().orEmpty()
                    Log.i(
                        TAG,
                        "getChildren(parentId=$parentId) resultCode=${result.resultCode}, count=${rawItems.size}"
                    )
                    rawItems.take(8).forEachIndexed { i, mi ->
                        Log.i(
                            TAG,
                            "  [$i] id=${mi.mediaId} title='${mi.mediaMetadata.title}' " +
                                "browsable=${mi.mediaMetadata.isBrowsable} playable=${mi.mediaMetadata.isPlayable} " +
                                "art=${mi.mediaMetadata.artworkUri} type=${mi.mediaMetadata.mediaType}"
                        )
                    }

                    if (result.resultCode == LibraryResult.RESULT_SUCCESS && rawItems.isNotEmpty()) {
                        currentFolderMediaItems = rawItems
                        val mapped = rawItems.map { mapMediaItemToBrowseItem(it) }.toMutableList()
                        if (parentId == _state.value.libraryRootId) {
                            buildQueueEntryItem()?.let { mapped.add(it) }
                        }
                        _state.value = _state.value.copy(
                            browseItems = mapped,
                            isLoadingBrowse = false,
                            browseError = null,
                            usingQueueFallback = false
                        )
                        scheduleBrowseArtworks(rawItems)
                    } else if (result.resultCode == LibraryResult.RESULT_SUCCESS) {
                        currentFolderMediaItems = emptyList()
                        if (_state.value.breadcrumbs.size <= 1 && loadQueueItems()) {
                            return@addListener
                        }
                        _state.value = _state.value.copy(
                            browseItems = emptyList(),
                            isLoadingBrowse = false,
                            browseError = null,
                            usingQueueFallback = false
                        )
                    } else {
                        _state.value = _state.value.copy(isLoadingBrowse = false)
                        if (_state.value.breadcrumbs.size <= 1 && loadQueueItems()) {
                            return@addListener
                        }
                        _state.value = _state.value.copy(
                            browseError = resCtx().getString(R.string.music_error_content_unavailable, result.resultCode)
                        )
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "getChildren($parentId) failed", t)
                    if (!b.isConnected) {
                        disconnectInternal(preserveRetryState = true)
                        _state.value = _state.value.copy(isLoadingBrowse = false)
                        scheduleAutoReconnectIfVisible(RETRY_DELAY_RETRY_MS)
                        return@addListener
                    }
                    _state.value = _state.value.copy(
                        isLoadingBrowse = false,
                        browseError = resCtx().getString(R.string.music_error_folder_unreadable)
                    )
                }
            },
            mainExecutor
        )
    }

    private fun populateQueueFallbackIfPossible(): Boolean = loadQueueItems()

    private fun buildQueueEntryItem(): MusicBrowseItem? {
        val count = activeBrowser()?.mediaItemCount ?: 0
        if (count <= 0) return null
        val ctx = resCtx()
        val sub = ctx.resources.getQuantityString(R.plurals.music_queue_track_count, count, count)
        return MusicBrowseItem(
            mediaId = QUEUE_VIRTUAL_ID,
            title = ctx.getString(R.string.music_queue_title),
            subtitle = sub,
            isBrowsable = true,
            isPlayable = false,
            artworkUri = null,
            mediaType = 0
        )
    }

    private fun syncRootQueueItemCount() {
        val items = _state.value.browseItems
        val queueEntry = buildQueueEntryItem()
        val existingIdx = items.indexOfFirst { it.mediaId == QUEUE_VIRTUAL_ID }
        when {
            queueEntry != null && existingIdx >= 0 && items[existingIdx].subtitle != queueEntry.subtitle -> {
                val updated = items.toMutableList()
                updated[existingIdx] = queueEntry
                _state.value = _state.value.copy(browseItems = updated)
            }
            queueEntry != null && existingIdx < 0 && items.isNotEmpty() -> {
                _state.value = _state.value.copy(browseItems = items + queueEntry)
            }
            queueEntry == null && existingIdx >= 0 -> {
                _state.value = _state.value.copy(browseItems = items.filterNot { it.mediaId == QUEUE_VIRTUAL_ID })
            }
        }
    }

    private fun loadQueueItems(): Boolean {
        val b = activeBrowser() ?: return false
        val ctx = resCtx()
        val count = b.currentTimeline.windowCount
        if (count <= 0) return false
        val queueItems = mutableListOf<MediaItem>()
        val browsed = mutableListOf<MusicBrowseItem>()
        val artKeys = mutableListOf<String>()
        for (i in 0 until minOf(count, QUEUE_PAGE_SIZE)) {
            val mi = try {
                b.getMediaItemAt(i)
            } catch (_: Throwable) {
                null
            } ?: continue
            queueItems.add(mi)
            val meta = mi.mediaMetadata
            val title = meta.title?.toString()?.takeIf { it.isNotBlank() }
                ?: ctx.getString(R.string.music_track_fallback, i + 1)
            val subtitle = meta.artist?.toString()?.takeIf { it.isNotBlank() }
                ?: meta.subtitle?.toString()?.takeIf { it.isNotBlank() }
                ?: ctx.getString(R.string.music_queue_title)
            val slotId = "q_${i}_${mi.mediaId}"
            artKeys.add(slotId)
            browsed.add(
                MusicBrowseItem(
                    mediaId = slotId,
                    title = title,
                    subtitle = subtitle,
                    isBrowsable = false,
                    isPlayable = true,
                    artworkUri = meta.artworkUri?.toString(),
                    mediaType = meta.mediaType ?: MediaMetadata.MEDIA_TYPE_MUSIC
                )
            )
        }
        if (browsed.isEmpty()) return false
        currentFolderMediaItems = queueItems
        _state.value = _state.value.copy(
            browseItems = browsed,
            isLoadingBrowse = false,
            browseError = null,
            usingQueueFallback = true
        )
        scheduleBrowseArtworks(queueItems, keyOverrides = artKeys)
        Log.i(TAG, "Loaded queue items: ${browsed.size} tracks")
        return true
    }

    private fun mapMediaItemToBrowseItem(mi: MediaItem): MusicBrowseItem {
        val meta = mi.mediaMetadata
        val title = meta.title?.toString()?.takeIf { it.isNotBlank() } ?: mi.mediaId
        val subtitle = buildString {
            val sub = meta.subtitle?.toString()?.takeIf { it.isNotBlank() }
            val artist = meta.artist?.toString()?.takeIf { it.isNotBlank() }
            val album = meta.albumTitle?.toString()?.takeIf { it.isNotBlank() }
            when {
                sub != null -> append(sub)
                artist != null -> append(artist)
                album != null -> append(album)
                else -> append(
                    MusicFormatters.fallbackSubtitleForType(
                        mediaType = meta.mediaType,
                        isBrowsable = meta.isBrowsable == true,
                        isFrench = AegisLocaleManager.isFrench(appContext)
                    )
                )
            }
        }
        return MusicBrowseItem(
            mediaId = mi.mediaId,
            title = title,
            subtitle = subtitle,
            isBrowsable = meta.isBrowsable == true,
            isPlayable = meta.isPlayable == true || meta.isBrowsable != true,
            artworkUri = meta.artworkUri?.toString(),
            mediaType = meta.mediaType ?: 0
        )
    }

    private fun syncPlaybackSnapshot() {
        val b = activeBrowser() ?: run {
            syncSystemSessionFallback()
            return
        }
        val sysSnap = systemBridge.readSnapshot()
        if (sysSnap != null && sysSnap.isPlaying && !b.isPlaying) {
            syncSystemSessionFallback()
            return
        }
        val curItem = b.currentMediaItem
        val meta = b.mediaMetadata
        val itemMeta = curItem?.mediaMetadata

        val title = (meta.title ?: itemMeta?.title)?.toString()?.trim().orEmpty()
        if (title.isBlank() && sysSnap != null && sysSnap.title.isNotBlank()) {
            syncSystemSessionFallback()
            return
        }
        val artist = (meta.artist ?: itemMeta?.artist ?: meta.subtitle ?: itemMeta?.subtitle)
            ?.toString()?.trim().orEmpty()
        val album = (meta.albumTitle ?: itemMeta?.albumTitle)?.toString()?.trim().orEmpty()
        val artworkUri = (meta.artworkUri ?: itemMeta?.artworkUri)?.toString()
        val artworkBytes = meta.artworkData ?: itemMeta?.artworkData
        val dur = b.duration.let { if (it == C.TIME_UNSET || it < 0L) 0L else it }
        val pos = b.currentPosition.coerceAtLeast(0L)
        val isPlaying = b.isPlaying
        val isBuffering = b.playbackState == Player.STATE_BUFFERING
        val hasActive = title.isNotBlank() && (isPlaying || isBuffering || dur > 0L || pos > 0L || curItem != null)

        val queueSize = b.mediaItemCount
        val queueIndex = if (queueSize > 0) b.currentMediaItemIndex else -1
        val nextItem = if (b.hasNextMediaItem()) {
            val nextIdx = b.nextMediaItemIndex
            if (nextIdx in 0 until queueSize) {
                try {
                    b.getMediaItemAt(nextIdx)
                } catch (_: Throwable) {
                    null
                }
            } else null
        } else null

        val repeat = when (b.repeatMode) {
            Player.REPEAT_MODE_ALL -> MusicRepeatMode.ALL
            Player.REPEAT_MODE_ONE -> MusicRepeatMode.ONE
            else -> MusicRepeatMode.OFF
        }

        val trackArtKey = if (hasActive) {
            "track:${curItem?.mediaId ?: title}:${artworkUri ?: (artworkBytes?.size ?: 0)}"
        } else null

        _state.value = _state.value.copy(
            connectionState = MusicConnectionState.CONNECTED,
            sourceLabel = activePlayer?.label ?: _state.value.sourceLabel,
            sourcePackage = activePlayer?.packageName ?: _state.value.sourcePackage,
            isUsingSystemSession = false,
            hasActiveTrack = hasActive,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            trackId = curItem?.mediaId,
            title = title,
            artist = artist,
            album = album,
            artworkKey = trackArtKey,
            positionMs = pos,
            durationMs = dur,
            shuffleEnabled = b.shuffleModeEnabled,
            repeatMode = repeat,
            upNextTitle = nextItem?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() },
            upNextArtist = nextItem?.mediaMetadata?.artist?.toString()?.takeIf { it.isNotBlank() },
            canSkipPrevious = b.hasPreviousMediaItem() || b.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS),
            canSkipNext = b.hasNextMediaItem() || b.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT),
            canSeek = b.isCurrentMediaItemSeekable || dur > 0L,
            queueSize = queueSize,
            queueIndex = queueIndex
        )

        if (trackArtKey == null) {
            lastArtworkKeyLoaded = null
            _currentArtwork.value = null
        } else if (trackArtKey != lastArtworkKeyLoaded) {
            lastArtworkKeyLoaded = trackArtKey
            loadTrackArtwork(trackArtKey, artworkBytes, artworkUri)
        }
    }

    private fun loadTrackArtwork(cacheKey: String, bytes: ByteArray?, uriString: String?) {
        val cached = synchronized(artworkCache) { artworkCache[cacheKey] }
        if (cached != null) {
            _currentArtwork.value = cached
            return
        }
        if (bytes == null && uriString.isNullOrBlank()) {
            _currentArtwork.value = null
            return
        }
        val shouldRun = synchronized(artworkInFlight) { artworkInFlight.add(cacheKey) }
        if (!shouldRun) return

        artworkExecutor.execute {
            try {
                val bmp = decodeArtwork(bytes, uriString, maxSizePx = 512)
                if (bmp != null) {
                    val img = bmp.asImageBitmap()
                    putArtworkCache(cacheKey, img)
                    mainHandler.post {
                        if (_state.value.artworkKey == cacheKey) {
                            _currentArtwork.value = img
                        }
                    }
                } else {
                    mainHandler.post {
                        if (_state.value.artworkKey == cacheKey) {
                            _currentArtwork.value = null
                        }
                    }
                }
            } finally {
                synchronized(artworkInFlight) { artworkInFlight.remove(cacheKey) }
            }
        }
    }

    private fun scheduleBrowseArtworks(
        items: List<MediaItem>,
        keyOverrides: List<String>? = null
    ) {
        val currentMap = _browseArtworks.value.toMutableMap()
        items.take(60).forEachIndexed { index, mi ->
            val mediaId = keyOverrides?.getOrNull(index) ?: mi.mediaId.ifBlank { return@forEachIndexed }
            val meta = mi.mediaMetadata
            val uriStr = meta.artworkUri?.toString()
            val bytes = meta.artworkData
            if (bytes == null && uriStr.isNullOrBlank()) return@forEachIndexed

            val cacheKey = "item:$mediaId:${uriStr ?: bytes?.size}"
            val cached = synchronized(artworkCache) { artworkCache[cacheKey] }
            if (cached != null) {
                currentMap[mediaId] = cached
                return@forEachIndexed
            }
            val shouldRun = synchronized(artworkInFlight) { artworkInFlight.add(cacheKey) }
            if (!shouldRun) return@forEachIndexed

            artworkExecutor.execute {
                try {
                    val bmp = decodeArtwork(bytes, uriStr, maxSizePx = 220)
                    if (bmp != null) {
                        val img = bmp.asImageBitmap()
                        putArtworkCache(cacheKey, img)
                        mainHandler.post {
                            val updated = _browseArtworks.value.toMutableMap()
                            updated[mediaId] = img
                            _browseArtworks.value = updated
                        }
                    }
                } finally {
                    synchronized(artworkInFlight) { artworkInFlight.remove(cacheKey) }
                }
            }
        }
        if (currentMap.size != _browseArtworks.value.size) {
            _browseArtworks.value = currentMap
        }
    }

    private fun putArtworkCache(key: String, bitmap: ImageBitmap) {
        synchronized(artworkCache) {
            if (artworkCache.size >= 32) {
                val oldest = artworkCache.keys.firstOrNull()
                if (oldest != null) artworkCache.remove(oldest)
            }
            artworkCache[key] = bitmap
        }
    }

    private fun decodeArtwork(bytes: ByteArray?, uriString: String?, maxSizePx: Int): Bitmap? {
        if (bytes != null && bytes.isNotEmpty()) {
            return decodeSampledBytes(bytes, maxSizePx)
        }
        if (uriString.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(uriString)
            val scheme = uri.scheme?.lowercase()
            val rawBytes = when (scheme) {
                "content", "file" -> {
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes()
                    }
                }
                "http", "https" -> {
                    val conn = (URL(uriString).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 4000
                        readTimeout = 4000
                        instanceFollowRedirects = true
                    }
                    try {
                        if (conn.responseCode in 200..299) {
                            conn.inputStream.use { input ->
                                val out = ByteArrayOutputStream()
                                val buf = ByteArray(8192)
                                var total = 0
                                while (true) {
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    total += n
                                    if (total > MAX_ARTWORK_BYTES) break
                                    out.write(buf, 0, n)
                                }
                                out.toByteArray()
                            }
                        } else null
                    } finally {
                        conn.disconnect()
                    }
                }
                else -> null
            }
            rawBytes?.takeIf { it.isNotEmpty() }?.let { decodeSampledBytes(it, maxSizePx) }
        } catch (t: Throwable) {
            Log.w(TAG, "decodeArtwork failed for $uriString", t)
            null
        }
    }

    private fun decodeSampledBytes(data: ByteArray, maxSizePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxSizePx * 2 || bounds.outHeight / sampleSize > maxSizePx * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    }

    companion object {
        private const val TAG = "SilkMusicController"
        const val SQUARE_PACKAGE = "dev.lelonio.square"
        const val SQUARE_SERVICE_CLASS = "dev.lelonio.square.playback.PlaybackService"
        const val QUEUE_VIRTUAL_ID = "silk/queue"
        private const val PAGE_SIZE = 50
        private const val QUEUE_PAGE_SIZE = 200
        private const val IDLE_DISCONNECT_DELAY_MS = 30_000L
        private const val CONNECT_TIMEOUT_MS = 5_000L
        private const val RETRY_DELAY_DISCONNECT_MS = 900L
        private const val RETRY_DELAY_RETRY_MS = 1_000L
        private const val MAX_RECONNECT_ATTEMPTS = 3
        private const val MAX_ARTWORK_BYTES = 4 * 1024 * 1024
    }
}
