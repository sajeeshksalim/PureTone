package com.sajeesh.puretone.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import com.sajeesh.puretone.MainActivity
import com.sajeesh.puretone.R
import com.sajeesh.puretone.eq.EqStore
import com.sajeesh.puretone.eq.EqualizerAudioProcessor
import com.sajeesh.puretone.carsound.Engine
import com.sajeesh.puretone.library.MusicLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * The music engine. Runs in the background, plays the audio, and is what
 * Android Auto connects to (browse lists, play/pause/skip, EQ buttons).
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    companion object {
        const val CMD_EQ_TOGGLE = "puretone.EQ_TOGGLE"
        const val CMD_EQ_NEXT_PRESET = "puretone.EQ_NEXT_PRESET"
        private const val PREFS = "playback_prefs"
    }

    private var session: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer
    private val executor: ListeningExecutorService =
        MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var carSession = 0

    private val eqToggleCommand = SessionCommand(CMD_EQ_TOGGLE, Bundle.EMPTY)
    private val eqPresetCommand = SessionCommand(CMD_EQ_NEXT_PRESET, Bundle.EMPTY)

    override fun onCreate() {
        super.onCreate()
        EqStore.init(this)

        val equalizer = EqualizerAudioProcessor()
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf<AudioProcessor>(equalizer))
                .build()
        }

        player = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = saveResumePoint()
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) saveResumePoint()
                // Re-announced each time, so Car Sound attaches again after a failed try
                if (isPlaying) Engine.open(player.audioSessionId, Engine.PLAYER)
                Engine.setPureTonePlaying(isPlaying)
            }
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                Engine.close(carSession)
                carSession = audioSessionId
                Engine.open(audioSessionId, Engine.PLAYER)
            }
        })

        carSession = player.audioSessionId
        Engine.open(carSession, Engine.PLAYER)

        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(openApp)
            .build()

        // Keep the Android Auto EQ buttons in sync with the current EQ state.
        scope.launch {
            EqStore.state.collect { updateCarButtons() }
        }
    }

    private fun updateCarButtons() {
        val eq = EqStore.state.value
        val toggle = CommandButton.Builder()
            .setDisplayName(if (eq.enabled) "EQ: ${eq.presetName}" else "EQ off (pure)")
            .setIconResId(if (eq.enabled) R.drawable.ic_eq else R.drawable.ic_eq_off)
            .setSessionCommand(eqToggleCommand)
            .build()
        val preset = CommandButton.Builder()
            .setDisplayName("Next EQ preset")
            .setIconResId(R.drawable.ic_preset)
            .setSessionCommand(eqPresetCommand)
            .build()
        session?.setCustomLayout(ImmutableList.of(toggle, preset))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        Engine.setPureTonePlaying(false)
        Engine.close(carSession)
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        executor.shutdown()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ resume

    private fun saveResumePoint() {
        val item = player.currentMediaItem ?: return
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString("mediaId", item.mediaId)
            .putLong("position", player.currentPosition.coerceAtLeast(0))
            .apply()
    }

    // ------------------------------------------------------------------ queue building

    private fun buildQueue(
        requested: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): MediaSession.MediaItemsWithStartPosition {
        val ctx = this
        if (requested.size == 1) {
            val item = requested[0]

            // Voice: "Hey Google, play <song/artist> on PureTone"
            val query = item.requestMetadata.searchQuery
            if (item.mediaId.isEmpty() && query != null) {
                val found = MusicLibrary.search(ctx, query)
                    .ifEmpty { MusicLibrary.tracks(ctx).shuffled() }
                return MediaSession.MediaItemsWithStartPosition(
                    found.map { MusicLibrary.trackItem(it, MusicLibrary.SONGS) }, 0, C.TIME_UNSET
                )
            }

            // A song tapped inside a list: queue the whole list, starting at that song.
            val parent = MusicLibrary.parentOf(item.mediaId)
            val trackId = MusicLibrary.trackIdOf(item.mediaId)
            if (parent != null && trackId != null) {
                val list = MusicLibrary.tracksIn(ctx, parent)
                val index = list.indexOfFirst { it.id == trackId }
                if (index >= 0) {
                    return MediaSession.MediaItemsWithStartPosition(
                        list.map { MusicLibrary.trackItem(it, parent) }, index, startPositionMs
                    )
                }
            }

            // A whole album / artist / folder sent to play.
            val list = MusicLibrary.tracksIn(ctx, item.mediaId)
            if (list.isNotEmpty()) {
                return MediaSession.MediaItemsWithStartPosition(
                    list.map { MusicLibrary.trackItem(it, item.mediaId) }, 0, C.TIME_UNSET
                )
            }
        }
        val resolved = requested.mapNotNull { MusicLibrary.resolve(ctx, it.mediaId) }
        val index = if (startIndex == C.INDEX_UNSET || resolved.isEmpty()) startIndex
        else startIndex.coerceIn(0, resolved.size - 1)
        return MediaSession.MediaItemsWithStartPosition(resolved, index, startPositionMs)
    }

    // ------------------------------------------------------------------ Android Auto / controller callback

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(eqToggleCommand)
                .add(eqPresetCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
            updateCarButtons()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_EQ_TOGGLE -> EqStore.toggleEnabled()
                CMD_EQ_NEXT_PRESET -> EqStore.nextPreset()
                else -> return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            MusicLibrary.invalidate() // pick up newly copied songs
            return Futures.immediateFuture(LibraryResult.ofItem(MusicLibrary.rootItem(), params))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = executor.submit(Callable<LibraryResult<MediaItem>> {
            val item = MusicLibrary.resolve(this@PlaybackService, mediaId)
            if (item != null) LibraryResult.ofItem(item, null)
            else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        })

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = executor.submit(Callable<LibraryResult<ImmutableList<MediaItem>>> {
            val ctx = this@PlaybackService
            val items = if (!MusicLibrary.hasPermission(ctx)) {
                listOf(noticeItem("Open PureTone on your phone and allow music access"))
            } else {
                MusicLibrary.children(ctx, parentId)
            }
            LibraryResult.ofItemList(paged(items, page, pageSize), params)
        })

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            executor.execute {
                val count = MusicLibrary.search(this@PlaybackService, query).size
                session.notifySearchResultChanged(browser, query, count, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = executor.submit(Callable<LibraryResult<ImmutableList<MediaItem>>> {
            val items = MusicLibrary.search(this@PlaybackService, query)
                .map { MusicLibrary.trackItem(it, MusicLibrary.SONGS) }
            LibraryResult.ofItemList(paged(items, page, pageSize), params)
        })

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = executor.submit(Callable<MutableList<MediaItem>> {
            buildQueue(mediaItems, C.INDEX_UNSET, C.TIME_UNSET).mediaItems.toMutableList()
        })

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = executor.submit(Callable<MediaSession.MediaItemsWithStartPosition> {
            buildQueue(mediaItems, startIndex, startPositionMs)
        })

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = executor.submit(Callable<MediaSession.MediaItemsWithStartPosition> {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val mediaId = prefs.getString("mediaId", null)
            val position = prefs.getLong("position", 0L)
            if (mediaId != null) {
                buildQueue(listOf(MediaItem.Builder().setMediaId(mediaId).build()), 0, position)
            } else {
                val all = MusicLibrary.tracks(this@PlaybackService)
                MediaSession.MediaItemsWithStartPosition(
                    all.map { MusicLibrary.trackItem(it, MusicLibrary.SONGS) }, 0, 0L
                )
            }
        })
    }

    private fun noticeItem(text: String): MediaItem = MediaItem.Builder()
        .setMediaId("notice")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(text)
                .setIsBrowsable(false)
                .setIsPlayable(false)
                .build()
        )
        .build()

    private fun paged(items: List<MediaItem>, page: Int, pageSize: Int): ImmutableList<MediaItem> {
        if (pageSize <= 0 || page < 0) return ImmutableList.copyOf(items)
        val from = page.toLong() * pageSize
        if (from >= items.size) return ImmutableList.of()
        val to = minOf(items.size.toLong(), from + pageSize).toInt()
        return ImmutableList.copyOf(items.subList(from.toInt(), to))
    }
}
