package com.sajeesh.puretone.library

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val mimeType: String,
    val folder: String,
    val trackNumber: Int,
    val fileName: String,
    val modified: Long = 0L,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val artworkUri: Uri get() = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
    val format: String get() = formatLabel(mimeType, fileName)
}

fun formatLabel(mime: String?, fileName: String? = null): String {
    val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
    return when {
        mime == null -> ext.uppercase()
        mime.contains("flac") -> "FLAC"
        mime.contains("wav") || mime.contains("wave") -> "WAV"
        mime.contains("alac") -> "ALAC"
        mime.contains("aiff") -> "AIFF"
        mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
        mime.contains("ogg") -> "OGG"
        mime.contains("opus") -> "OPUS"
        ext == "m4a" || mime.contains("mp4") -> "M4A"
        else -> ext.uppercase().ifEmpty { mime.substringAfter('/').uppercase() }
    }
}

/** Formats that are lossless (shown with a badge). M4A may be ALAC or AAC, so it is not assumed. */
fun isLossless(format: String) = format in setOf("FLAC", "WAV", "ALAC", "AIFF")

/**
 * Reads the songs on the phone (Music, Downloads, SD card) through Android's media index,
 * and builds the browse tree shown on the phone and in Android Auto.
 *
 * Media IDs:
 *   root, songs, albums, artists, folders, lossless
 *   album:<albumId>, artist:<name>, folder:<path>
 *   t|<parentId>|<trackId>   (a playable song inside a list)
 */
object MusicLibrary {

    const val ROOT = "root"
    const val SONGS = "songs"
    const val LOSSLESS = "lossless"
    const val ALBUMS = "albums"
    const val ARTISTS = "artists"
    const val FOLDERS = "folders"

    @Volatile
    private var cache: List<Track>? = null

    /**
     * Show only lossless songs (FLAC, WAV, AIFF, ALAC) everywhere in the library and in
     * Android Auto. Doesn't affect the built-in dua and welcome sounds, which aren't library songs.
     */
    fun losslessOnly(context: Context): Boolean =
        context.getSharedPreferences("library_prefs", Context.MODE_PRIVATE).getBoolean("losslessOnly", true)

    fun setLosslessOnly(context: Context, on: Boolean) {
        context.getSharedPreferences("library_prefs", Context.MODE_PRIVATE).edit().putBoolean("losslessOnly", on).apply()
        invalidate()
    }

    private fun isM4a(t: Track): Boolean {
        val ext = t.fileName.substringAfterLast('.', "").lowercase()
        return ext == "m4a" || ext == "mp4" || t.mimeType.contains("mp4") || t.mimeType.contains("m4a")
    }

    /** M4A can be lossless (ALAC) or lossy (AAC): check the codec inside the file once, then remember it. */
    private fun isAlac(context: Context, t: Track): Boolean {
        val prefs = context.getSharedPreferences("codec_cache", Context.MODE_PRIVATE)
        val key = "${t.id}:${t.modified}"
        prefs.getString(key, null)?.let { return it == "alac" }
        var alac = false
        val ex = android.media.MediaExtractor()
        try {
            ex.setDataSource(context, t.uri, null)
            for (i in 0 until ex.trackCount) {
                val mime = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    alac = mime == "audio/alac"
                    break
                }
            }
        } catch (e: Exception) {
            alac = false
        } finally {
            ex.release()
        }
        prefs.edit().putString(key, if (alac) "alac" else "lossy").apply()
        return alac
    }

    fun hasPermission(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    fun invalidate() {
        cache = null
    }

    @Synchronized
    fun tracks(context: Context): List<Track> {
        cache?.let { return it }
        if (!hasPermission(context)) return emptyList()
        val result = ArrayList<Track>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_MODIFIED,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection, selection, null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val iMime = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val iPath = c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
                val iTrack = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val iMod = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                while (c.moveToNext()) {
                    val artist = c.getString(iArtist)
                    result += Track(
                        id = c.getLong(iId),
                        title = c.getString(iTitle) ?: c.getString(iName) ?: "Unknown",
                        artist = if (artist.isNullOrBlank() || artist == "<unknown>") "Unknown artist" else artist,
                        album = c.getString(iAlbum) ?: "Unknown album",
                        albumId = c.getLong(iAlbumId),
                        durationMs = c.getLong(iDur),
                        mimeType = c.getString(iMime) ?: "",
                        folder = (c.getString(iPath) ?: "").trimEnd('/'),
                        trackNumber = c.getInt(iTrack) % 1000,
                        fileName = c.getString(iName) ?: "",
                        modified = c.getLong(iMod),
                    )
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        }
        // Mark ALAC files (inside .m4a) so they get the lossless badge.
        val marked = result.map { t ->
            if (isM4a(t) && isAlac(context, t)) t.copy(mimeType = "audio/alac") else t
        }
        val shown = if (losslessOnly(context)) marked.filter { isLossless(it.format) } else marked
        cache = shown
        return shown
    }

    fun trackById(context: Context, id: Long): Track? = tracks(context).firstOrNull { it.id == id }

    /** Songs inside a browsable list, in play order. */
    fun tracksIn(context: Context, parentId: String): List<Track> {
        val all = tracks(context)
        return when {
            parentId == SONGS -> all
            parentId == LOSSLESS -> all.filter { isLossless(it.format) }
            parentId.startsWith("album:") -> {
                val albumId = parentId.removePrefix("album:").toLongOrNull()
                all.filter { it.albumId == albumId }.sortedWith(compareBy({ it.trackNumber }, { it.title.lowercase() }))
            }
            parentId.startsWith("artist:") -> {
                val name = parentId.removePrefix("artist:")
                all.filter { it.artist == name }.sortedWith(compareBy({ it.album.lowercase() }, { it.trackNumber }))
            }
            parentId.startsWith("folder:") -> {
                val path = parentId.removePrefix("folder:")
                all.filter { it.folder == path }.sortedBy { it.fileName.lowercase() }
            }
            parentId.startsWith(SEARCH_PREFIX) -> search(context, parentId.removePrefix(SEARCH_PREFIX))
            else -> emptyList()
        }
    }

    /** List id for search results, so tapping a result plays through all matches. */
    const val SEARCH_PREFIX = "search:"

    fun searchListId(query: String) = SEARCH_PREFIX + query.trim().replace("|", " ")

    fun search(context: Context, query: String): List<Track> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return tracks(context).filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q)
        }
    }

    // ---------- MediaItem builders (used by Android Auto and the phone UI) ----------

    fun rootItem(): MediaItem = folderItem(ROOT, "PureTone", null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    fun children(context: Context, parentId: String): List<MediaItem> {
        val all = tracks(context)
        return when {
            parentId == ROOT -> listOf(
                folderItem(SONGS, "All songs", "${all.size} songs", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                folderItem(LOSSLESS, "Lossless only", "FLAC · WAV · ALAC", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                folderItem(ALBUMS, "Albums", null, MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
                folderItem(ARTISTS, "Artists", null, MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
                folderItem(FOLDERS, "Folders", null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            )
            parentId == ALBUMS -> all.groupBy { it.albumId }.values
                .sortedBy { it.first().album.lowercase() }
                .map { tracks ->
                    val t = tracks.first()
                    folderItem("album:${t.albumId}", t.album, t.artist, MediaMetadata.MEDIA_TYPE_ALBUM, t.artworkUri)
                }
            parentId == ARTISTS -> all.groupBy { it.artist }.entries
                .sortedBy { it.key.lowercase() }
                .map { (artist, tracks) ->
                    folderItem("artist:$artist", artist, "${tracks.size} songs", MediaMetadata.MEDIA_TYPE_ARTIST)
                }
            parentId == FOLDERS -> all.groupBy { it.folder }.entries
                .sortedBy { it.key.lowercase() }
                .map { (path, tracks) ->
                    val name = path.substringAfterLast('/').ifEmpty { path.ifEmpty { "Internal storage" } }
                    folderItem("folder:$path", name, "${tracks.size} songs · $path", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                }
            else -> tracksIn(context, parentId).map { trackItem(it, parentId) }
        }
    }

    fun folderItem(
        id: String,
        title: String,
        subtitle: String?,
        type: Int,
        artwork: Uri? = null,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(type)
                .setArtworkUri(artwork)
                .build()
        )
        .build()

    fun trackMediaId(parentId: String, track: Track) = "t|$parentId|${track.id}"

    fun trackItem(track: Track, parentId: String): MediaItem = MediaItem.Builder()
        .setMediaId(trackMediaId(parentId, track))
        .setUri(track.uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .setSubtitle("${track.artist} · ${track.format}")
                .setArtworkUri(track.artworkUri)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(Bundle().apply { putLong("trackId", track.id) })
                .build()
        )
        .build()

    /** Turns a media ID coming from Android Auto / the phone UI back into a playable item. */
    fun resolve(context: Context, mediaId: String): MediaItem? {
        val parent = parentOf(mediaId) ?: return null
        val id = trackIdOf(mediaId) ?: return null
        val track = trackById(context, id) ?: return null
        return trackItem(track, parent)
    }

    fun parentOf(mediaId: String): String? =
        if (mediaId.startsWith("t|") && mediaId.lastIndexOf('|') > 1) mediaId.substring(2, mediaId.lastIndexOf('|')) else null

    fun trackIdOf(mediaId: String): Long? =
        if (mediaId.startsWith("t|")) mediaId.substringAfterLast('|').toLongOrNull() else null
}
