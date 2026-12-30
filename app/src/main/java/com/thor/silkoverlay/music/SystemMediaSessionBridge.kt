package com.thor.silkoverlay.music

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import com.thor.silkoverlay.service.AegisNotificationListenerService
import kotlin.math.roundToLong

data class SystemMediaSnapshot(
    val packageName: String,
    val appLabel: String,
    val isPlaying: Boolean,
    val isBuffering: Boolean,
    val title: String,
    val artist: String,
    val album: String,
    val positionMs: Long,
    val durationMs: Long,
    val artworkBitmap: Bitmap?,
    val artworkUri: String?,
    val artworkKey: String?,
    val canSkipPrevious: Boolean,
    val canSkipNext: Boolean,
    val canSeek: Boolean,
    val queueItems: List<MusicBrowseItem>,
    val queueIds: List<Long>,
    val activeQueueIndex: Int
)

/**
 * Universal fallback bridge reading any active Android media session (Spotify, YouTube Music,
 * Apple Music, VLC, Poweramp, etc.) via [MediaSessionManager.getActiveSessions].
 *
 * Requires [AegisNotificationListenerService] permission for metadata & artwork; falls back
 * gracefully to [AudioManager.dispatchMediaKeyEvent] when permission is not granted.
 */
class SystemMediaSessionBridge(private val appContext: Context) {

    private var activeController: MediaController? = null
    private var controllerCallback: MediaController.Callback? = null
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var onSessionChangedCallback: (() -> Unit)? = null

    fun hasAccess(): Boolean = AegisNotificationListenerService.isEnabled(appContext)

    fun startListening(onUpdate: () -> Unit) {
        stopListening()
        onSessionChangedCallback = onUpdate
        val msm = try {
            appContext.getSystemService(MediaSessionManager::class.java)
        } catch (_: Throwable) {
            null
        } ?: return
        val listener = MediaSessionManager.OnActiveSessionsChangedListener {
            onSessionChangedCallback?.invoke()
        }
        try {
            msm.addOnActiveSessionsChangedListener(
                listener,
                AegisNotificationListenerService.componentName(appContext)
            )
            sessionsListener = listener
        } catch (_: SecurityException) {
            sessionsListener = null
        } catch (t: Throwable) {
            Log.d(TAG, "addOnActiveSessionsChangedListener failed", t)
            sessionsListener = null
        }
    }

    fun stopListening() {
        onSessionChangedCallback = null
        detachControllerCallback()
        val listener = sessionsListener ?: return
        sessionsListener = null
        try {
            appContext.getSystemService(MediaSessionManager::class.java)
                ?.removeOnActiveSessionsChangedListener(listener)
        } catch (_: Throwable) {
        }
    }

    private fun detachControllerCallback() {
        val prevCtrl = activeController
        val prevCb = controllerCallback
        if (prevCtrl != null && prevCb != null) {
            try {
                prevCtrl.unregisterCallback(prevCb)
            } catch (_: Throwable) {
            }
        }
        controllerCallback = null
    }

    private fun attachControllerCallback(ctrl: MediaController) {
        if (activeController?.sessionToken == ctrl.sessionToken && controllerCallback != null) return
        detachControllerCallback()
        val cb = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                onSessionChangedCallback?.invoke()
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                onSessionChangedCallback?.invoke()
            }

            override fun onQueueChanged(queue: MutableList<android.media.session.MediaSession.QueueItem>?) {
                onSessionChangedCallback?.invoke()
            }

            override fun onSessionDestroyed() {
                onSessionChangedCallback?.invoke()
            }
        }
        try {
            ctrl.registerCallback(cb)
            controllerCallback = cb
        } catch (_: Throwable) {
        }
    }

    fun readSnapshot(preferredPackage: String = MusicPlayerDiscovery.AUTO_PACKAGE): SystemMediaSnapshot? {
        val msm = try {
            appContext.getSystemService(MediaSessionManager::class.java)
        } catch (_: Throwable) {
            null
        } ?: return null

        val sessions = try {
            msm.getActiveSessions(AegisNotificationListenerService.componentName(appContext))
        } catch (_: SecurityException) {
            detachControllerCallback()
            activeController = null
            return null
        } catch (t: Throwable) {
            Log.d(TAG, "getActiveSessions failed", t)
            detachControllerCallback()
            activeController = null
            return null
        }

        val candidates = sessions.filter { ctrl ->
            val pkg = ctrl.packageName
            !MusicPlayerDiscovery.isExcludedPackage(pkg)
        }
        if (candidates.isEmpty()) {
            detachControllerCallback()
            activeController = null
            return null
        }

        val chosen = candidates.maxWithOrNull(
            compareBy<MediaController> { scoreController(it, preferredPackage) }
                .thenBy { it.playbackState?.lastPositionUpdateTime ?: 0L }
        ) ?: return null

        val state = chosen.playbackState
        val meta = chosen.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        if (title.isBlank() && state?.state != PlaybackState.STATE_PLAYING) {
            detachControllerCallback()
            activeController = null
            return null
        }

        attachControllerCallback(chosen)
        activeController = chosen
        val pkg = chosen.packageName
        val appLabel = try {
            val pm = appContext.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString().ifBlank { pkg }
        } catch (_: Throwable) {
            pkg
        }

        val isPlaying = state?.state == PlaybackState.STATE_PLAYING
        val isBuffering = state?.state == PlaybackState.STATE_BUFFERING ||
            state?.state == PlaybackState.STATE_CONNECTING

        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val durationMs = (meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)
        val rawPos = (state?.position ?: 0L).coerceAtLeast(0L)
        val positionMs = if (isPlaying && state != null && state.lastPositionUpdateTime > 0L) {
            val elapsed = (SystemClock.elapsedRealtime() - state.lastPositionUpdateTime).coerceAtLeast(0L)
            val speed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1f
            val est = rawPos + (elapsed * speed).roundToLong()
            if (durationMs > 0L) est.coerceIn(0L, durationMs) else est
        } else {
            if (durationMs > 0L) rawPos.coerceIn(0L, durationMs) else rawPos
        }

        val artBmp = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val artUri = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ART_URI)
        val artworkKey = "sys:$pkg:$title:${artUri ?: (artBmp?.generationId ?: 0)}"

        val actions = state?.actions ?: 0L
        val canPrev = (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L
        val canNext = (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
        val canSeek = (actions and PlaybackState.ACTION_SEEK_TO) != 0L || durationMs > 0L

        val rawQueue = try {
            chosen.queue.orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val activeQueueItemId = state?.activeQueueItemId ?: -1L
        var activeQueueIndex = -1
        val queueIds = ArrayList<Long>(rawQueue.size)
        val queueItems = rawQueue.take(100).mapIndexed { idx, qi ->
            if (qi.queueId == activeQueueItemId) activeQueueIndex = idx
            queueIds.add(qi.queueId)
            val desc = qi.description
            MusicBrowseItem(
                mediaId = "sysq_${qi.queueId}",
                title = desc.title?.toString()?.takeIf { it.isNotBlank() } ?: "Track ${idx + 1}",
                subtitle = desc.subtitle?.toString()?.takeIf { it.isNotBlank() } ?: appLabel,
                isBrowsable = false,
                isPlayable = true,
                artworkUri = desc.iconUri?.toString(),
                mediaType = 0
            )
        }

        return SystemMediaSnapshot(
            packageName = pkg,
            appLabel = appLabel,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            title = title,
            artist = artist,
            album = album,
            positionMs = positionMs,
            durationMs = durationMs,
            artworkBitmap = artBmp,
            artworkUri = artUri,
            artworkKey = artworkKey,
            canSkipPrevious = canPrev,
            canSkipNext = canNext,
            canSeek = canSeek,
            queueItems = queueItems,
            queueIds = queueIds,
            activeQueueIndex = activeQueueIndex
        )
    }

    private fun scoreController(ctrl: MediaController, preferredPackage: String): Int {
        val state = ctrl.playbackState?.state
        val hasTitle = !(ctrl.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: ctrl.metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)).isNullOrBlank()
        val base = when {
            state == PlaybackState.STATE_PLAYING -> 4
            state == PlaybackState.STATE_BUFFERING || state == PlaybackState.STATE_CONNECTING -> 3
            state == PlaybackState.STATE_PAUSED && hasTitle -> 2
            hasTitle -> 1
            else -> 0
        }
        val prefBoost = if (preferredPackage != MusicPlayerDiscovery.AUTO_PACKAGE &&
            ctrl.packageName == preferredPackage && base > 0
        ) 1 else 0
        return base * 2 + prefBoost
    }

    fun togglePlayPause(): Boolean {
        val ctrl = activeController ?: return dispatchMediaKeyPlayPause(appContext)
        return try {
            val isPlaying = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
            if (isPlaying) ctrl.transportControls.pause() else ctrl.transportControls.play()
            true
        } catch (t: Throwable) {
            Log.d(TAG, "SystemMediaSession togglePlayPause failed", t)
            dispatchMediaKeyPlayPause(appContext)
        }
    }

    fun skipNext(): Boolean {
        val ctrl = activeController ?: return dispatchMediaKey(appContext, KeyEvent.KEYCODE_MEDIA_NEXT)
        return try {
            ctrl.transportControls.skipToNext()
            true
        } catch (t: Throwable) {
            Log.d(TAG, "SystemMediaSession skipNext failed", t)
            dispatchMediaKey(appContext, KeyEvent.KEYCODE_MEDIA_NEXT)
        }
    }

    fun skipPrevious(): Boolean {
        val ctrl = activeController ?: return dispatchMediaKey(appContext, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        return try {
            ctrl.transportControls.skipToPrevious()
            true
        } catch (t: Throwable) {
            Log.d(TAG, "SystemMediaSession skipPrevious failed", t)
            dispatchMediaKey(appContext, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }

    fun seekTo(positionMs: Long): Boolean {
        val ctrl = activeController ?: return false
        return try {
            ctrl.transportControls.seekTo(positionMs.coerceAtLeast(0L))
            true
        } catch (t: Throwable) {
            Log.d(TAG, "SystemMediaSession seekTo failed", t)
            false
        }
    }

    fun skipToQueueId(queueId: Long): Boolean {
        val ctrl = activeController ?: return false
        return try {
            ctrl.transportControls.skipToQueueItem(queueId)
            true
        } catch (t: Throwable) {
            Log.d(TAG, "SystemMediaSession skipToQueueId failed", t)
            false
        }
    }

    companion object {
        private const val TAG = "SysMediaBridge"

        fun dispatchMediaKeyPlayPause(context: Context): Boolean =
            dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)

        fun dispatchMediaKey(context: Context, keyCode: Int): Boolean {
            return try {
                val am = context.getSystemService(AudioManager::class.java) ?: return false
                val now = SystemClock.uptimeMillis()
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
                true
            } catch (t: Throwable) {
                Log.d(TAG, "dispatchMediaKey($keyCode) failed", t)
                false
            }
        }
    }
}
