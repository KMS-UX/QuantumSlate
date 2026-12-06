package com.quantumslate.dashboard.data.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Follows the device's active media sessions and exposes the one worth showing.
 *
 * Push, not poll: Android calls back when sessions appear, change track, pause or end, so
 * there is no refresh interval and no background work. All session calls happen on the main
 * thread, which is where the callbacks are delivered.
 */
@Singleton
class NowPlayingRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val listenerComponent = ComponentName(context, MediaNotificationListener::class.java)
    private val sessionManager = context.getSystemService(MediaSessionManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    private val _hasAccess = MutableStateFlow(false)
    val access: StateFlow<Boolean> = _hasAccess.asStateFlow()

    private var listening = false
    private var controllers: List<MediaController> = emptyList()
    private var current: MediaController? = null

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { sessions ->
        track(sessions.orEmpty())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() = refresh()
    }

    /** True when the user has enabled QuantumSlate under Notification access. */
    fun hasAccess(): Boolean =
        context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    /** Re-checks access and re-reads sessions. Idempotent; safe from any thread. */
    fun refresh() {
        mainHandler.post { refreshOnMain() }
    }

    private fun refreshOnMain() {
        val access = hasAccess()
        _hasAccess.value = access
        if (!access || sessionManager == null) {
            stopListening()
            return
        }
        try {
            if (!listening) {
                sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, mainHandler)
                listening = true
            }
            track(sessionManager.getActiveSessions(listenerComponent))
        } catch (e: SecurityException) {
            // Access was withdrawn between the check and the call.
            _hasAccess.value = false
            stopListening()
        }
    }

    private fun stopListening() {
        if (listening) {
            runCatching { sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener) }
            listening = false
        }
        track(emptyList())
    }

    private fun track(sessions: List<MediaController>) {
        controllers.forEach { runCatching { it.unregisterCallback(controllerCallback) } }
        controllers = sessions
        sessions.forEach { runCatching { it.registerCallback(controllerCallback, mainHandler) } }
        publish()
    }

    private fun publish() {
        val index = NowPlayingSelector.choose(controllers.map { it.candidate() })
        current = index?.let { controllers[it] }
        _nowPlaying.value = current?.let { runCatching { it.toNowPlaying() }.getOrNull() }
    }

    // ==================== Transport controls ====================

    fun playPause() = withCurrent {
        when (it.playbackState?.state) {
            PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING -> it.transportControls.pause()
            else -> it.transportControls.play()
        }
    }

    fun skipNext() = withCurrent { it.transportControls.skipToNext() }

    fun skipPrevious() = withCurrent { it.transportControls.skipToPrevious() }

    /** Opens the app that is playing, where the user can change station or playlist. */
    fun sourceLaunchIntent(): Intent? = current?.packageName?.let {
        context.packageManager.getLaunchIntentForPackage(it)
    }

    private fun withCurrent(action: (MediaController) -> Unit) {
        mainHandler.post {
            // A session can end between the tap and this call; that is not worth a crash.
            current?.let { runCatching { action(it) } }
        }
    }

    // ==================== Mapping ====================

    private fun MediaController.candidate(): SessionCandidate {
        val state = playbackState
        return SessionCandidate(
            state = when (state?.state) {
                PlaybackState.STATE_PLAYING,
                PlaybackState.STATE_FAST_FORWARDING,
                PlaybackState.STATE_REWINDING -> SessionState.PLAYING
                PlaybackState.STATE_BUFFERING,
                PlaybackState.STATE_CONNECTING,
                PlaybackState.STATE_SKIPPING_TO_NEXT,
                PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
                PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> SessionState.BUFFERING
                PlaybackState.STATE_PAUSED -> SessionState.PAUSED
                else -> SessionState.STOPPED
            },
            hasMetadata = metadata?.let { m ->
                !m.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() ||
                    !m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).isNullOrBlank()
            } == true,
            lastUpdated = state?.lastPositionUpdateTime ?: 0L
        )
    }

    private fun MediaController.toNowPlaying(): NowPlaying? {
        val m = metadata ?: return null
        val state = playbackState
        val (title, artist) = NowPlayingText.resolve(
            title = m.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            displayTitle = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            displaySubtitle = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        )
        // Zero means "unknown or unset"; many apps leave actions empty yet handle skips fine.
        val actions = state?.actions ?: 0L
        return NowPlaying(
            title = title,
            artist = artist,
            album = m.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            art = m.art(),
            isPlaying = state?.state == PlaybackState.STATE_PLAYING,
            positionMs = state?.position ?: 0L,
            positionUpdatedAt = state?.lastPositionUpdateTime ?: 0L,
            playbackSpeed = state?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            durationMs = m.getLong(MediaMetadata.METADATA_KEY_DURATION),
            sourcePackage = packageName,
            sourceLabel = labelFor(packageName),
            canSkipNext = actions == 0L || actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
            canSkipPrevious = actions == 0L || actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L
        )
    }

    private fun MediaMetadata.art(): Bitmap? =
        getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

    private fun labelFor(packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)
}
