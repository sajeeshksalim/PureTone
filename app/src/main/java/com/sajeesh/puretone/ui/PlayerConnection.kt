package com.sajeesh.puretone.ui

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.sajeesh.puretone.library.MusicLibrary
import com.sajeesh.puretone.library.Track
import com.sajeesh.puretone.library.isLossless
import com.sajeesh.puretone.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Connects the phone screen to the background player and exposes its state to the UI. */
class PlayerConnection(private val context: Context, private val scope: CoroutineScope) {

    var controller by mutableStateOf<MediaController?>(null)
        private set

    var hasItem by mutableStateOf(false)
        private set
    var title by mutableStateOf("")
        private set
    var artist by mutableStateOf("")
        private set
    var album by mutableStateOf("")
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeatMode by mutableStateOf(Player.REPEAT_MODE_OFF)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var quality by mutableStateOf("")
        private set
    var lossless by mutableStateOf(false)
        private set
    var artwork by mutableStateOf<ImageBitmap?>(null)
        private set
    var currentTrackId by mutableStateOf<Long?>(null)
        private set

    private var detailsJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = syncState()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = loadDetails(mediaItem)
    }

    fun connect() {
        scope.launch {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val c = MediaController.Builder(context, token).buildAsync().await()
            controller = c
            c.addListener(listener)
            syncState()
            loadDetails(c.currentMediaItem)
            // Progress ticker
            while (isActive) {
                controller?.let {
                    positionMs = it.currentPosition.coerceAtLeast(0)
                    durationMs = it.duration.coerceAtLeast(0)
                }
                delay(500)
            }
        }
    }

    fun release() {
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    private fun syncState() {
        val c = controller ?: return
        hasItem = c.currentMediaItem != null
        isPlaying = c.isPlaying
        shuffle = c.shuffleModeEnabled
        repeatMode = c.repeatMode
        val md = c.mediaMetadata
        title = md.title?.toString() ?: ""
        artist = md.artist?.toString() ?: ""
        album = md.albumTitle?.toString() ?: ""
        durationMs = c.duration.coerceAtLeast(0)
    }

    /** Reads the real file properties (bit depth, sample rate) and the album art. */
    private fun loadDetails(item: MediaItem?) {
        val id = item?.mediaId?.let { MusicLibrary.trackIdOf(it) }
        currentTrackId = id
        detailsJob?.cancel()
        if (id == null) {
            quality = ""; artwork = null; lossless = false
            return
        }
        detailsJob = scope.launch {
            val track = withContext(Dispatchers.IO) { MusicLibrary.trackById(context, id) } ?: return@launch
            quality = withContext(Dispatchers.IO) { describe(track) }
            lossless = isLossless(track.format)
            artwork = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.loadThumbnail(track.uri, Size(800, 800), null).asImageBitmap()
                } catch (e: Exception) {
                    null
                }
            }
        }
    }

    private fun describe(track: Track): String {
        val parts = mutableListOf(track.format)
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, track.uri)
            if (isLossless(track.format) && Build.VERSION.SDK_INT >= 31) {
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                    ?.toIntOrNull()?.takeIf { it > 0 }?.let { parts += "$it-bit" }
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull()?.takeIf { it > 0 }?.let { parts += khz(it) }
            } else {
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toIntOrNull()?.takeIf { it > 0 }?.let { parts += "${it / 1000} kbps" }
            }
        } catch (_: Exception) {
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
        return parts.joinToString(" · ")
    }

    private fun khz(hz: Int): String =
        if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format("%.1f kHz", hz / 1000.0)

    // ------------------------------------------------------------- actions

    fun play(track: Track, parentId: String) {
        val c = controller ?: return
        c.setMediaItem(MediaItem.Builder().setMediaId(MusicLibrary.trackMediaId(parentId, track)).build())
        c.prepare()
        c.play()
    }

    fun shuffleAll(parentId: String) {
        val c = controller ?: return
        c.shuffleModeEnabled = true
        c.setMediaItem(MediaItem.Builder().setMediaId(parentId).build())
        c.prepare()
        c.play()
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() = controller?.seekToNext()
    fun previous() = controller?.seekToPrevious()
    fun seekTo(ms: Long) = controller?.seekTo(ms)
    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
}
