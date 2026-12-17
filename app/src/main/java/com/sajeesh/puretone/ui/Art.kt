package com.sajeesh.puretone.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sajeesh.puretone.library.MusicLibrary
import com.sajeesh.puretone.library.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Album-art thumbnails, kept in memory so lists scroll smoothly. */
private object ArtCache {
    val images = LruCache<String, ImageBitmap>(240)
    val missing = HashSet<String>()
}

/**
 * Square (or round) album art. [key] identifies the picture (e.g. one per album);
 * [uri] is loaded only when it isn't cached yet.
 */
@Composable
fun Art(
    key: String,
    size: Dp,
    shape: Shape = RoundedCornerShape(4.dp),
    placeholder: ImageVector = Icons.Filled.MusicNote,
    modifier: Modifier = Modifier,
    uri: suspend () -> Uri?,
) {
    val context = LocalContext.current
    var bmp by remember(key) { mutableStateOf(ArtCache.images.get(key)) }
    LaunchedEffect(key) {
        if (bmp != null || key in ArtCache.missing) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            try {
                val u = uri() ?: return@withContext null
                context.contentResolver.loadThumbnail(u, Size(320, 320), null).asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
        if (loaded != null) {
            ArtCache.images.put(key, loaded)
            bmp = loaded
        } else {
            ArtCache.missing += key
        }
    }
    Box(
        modifier.size(size).clip(shape).background(Pt.Elevated),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) {
            Image(b, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(placeholder, null, tint = Pt.TextFaint, modifier = Modifier.size(size * 0.42f))
        }
    }
}

/** Art for a song (shared by all songs of its album). */
@Composable
fun TrackArt(track: Track, size: Dp, modifier: Modifier = Modifier) =
    Art("album:${track.albumId}", size, modifier = modifier) { track.uri }

/** Art for an album / artist / folder list item: the picture of its first song. */
@Composable
fun ListArt(mediaId: String, size: Dp, shape: Shape, placeholder: ImageVector, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Art(mediaId, size, shape, placeholder, modifier) {
        MusicLibrary.tracksIn(context, mediaId).firstOrNull()?.uri
    }
}

/** A deep version of the artwork's main colour, for the player's background gradient. */
fun ImageBitmap.deepColor(): Color {
    return try {
        val small = Bitmap.createScaledBitmap(asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false), 8, 8, true)
        var r = 0f; var g = 0f; var b = 0f
        for (x in 0 until 8) for (y in 0 until 8) {
            val p = small.getPixel(x, y)
            r += (p shr 16 and 0xFF); g += (p shr 8 and 0xFF); b += (p and 0xFF)
        }
        r /= 64f; g /= 64f; b /= 64f
        // Keep the hue, but dark enough for white text.
        val max = maxOf(r, g, b, 1f)
        val scale = minOf(1f, 150f / max)
        Color(r * scale / 255f, g * scale / 255f, b * scale / 255f)
    } catch (e: Exception) {
        Color(0xFF404040)
    }
}

/** Art for the song with this id (used by the mini player). */
@Composable
fun TrackArtById(trackId: Long?, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (trackId == null) {
        Art("none", size, modifier = modifier) { null }
        return
    }
    val track by produceState<Track?>(null, trackId) {
        value = withContext(Dispatchers.IO) { MusicLibrary.trackById(context, trackId) }
    }
    val t = track
    if (t != null) TrackArt(t, size, modifier) else Art("t$trackId", size, modifier = modifier) { null }
}
