package com.sajeesh.puretone.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.sajeesh.puretone.library.MusicLibrary
import com.sajeesh.puretone.library.Track
import com.sajeesh.puretone.library.isLossless
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Tab(val id: String, val label: String)

private val TABS = listOf(
    Tab(MusicLibrary.SONGS, "Songs"),
    Tab(MusicLibrary.LOSSLESS, "Lossless"),
    Tab(MusicLibrary.ALBUMS, "Albums"),
    Tab(MusicLibrary.ARTISTS, "Artists"),
    Tab(MusicLibrary.FOLDERS, "Folders"),
)

private data class Level(val id: String, val title: String)

@Composable
fun LibraryScreen(
    player: PlayerConnection,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    reloadKey: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(TABS[0]) }
    val stack = remember { mutableStateListOf<Level>() }
    var refresh by remember { mutableIntStateOf(0) }

    val currentId = stack.lastOrNull()?.id ?: tab.id
    val isTrackList = currentId == MusicLibrary.SONGS || currentId == MusicLibrary.LOSSLESS || currentId.contains(':')

    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var folders by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(currentId, refresh, reloadKey, hasPermission) {
        loading = true
        val trackList = isTrackList
        val result: Pair<List<Track>, List<MediaItem>> = withContext(Dispatchers.IO) {
            if (trackList) MusicLibrary.tracksIn(context, currentId) to emptyList()
            else emptyList<Track>() to MusicLibrary.children(context, currentId)
        }
        tracks = result.first
        folders = result.second
        loading = false
    }

    BackHandler(enabled = stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }

    Column(modifier.fillMaxSize()) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (stack.isNotEmpty()) {
                IconButton(onClick = { stack.removeAt(stack.lastIndex) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Pt.Text)
                }
            }
            Text(
                stack.lastOrNull()?.title ?: "PureTone",
                color = Pt.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isTrackList && tracks.isNotEmpty()) {
                IconButton(onClick = { player.shuffleAll(currentId) }) {
                    Icon(Icons.Filled.Shuffle, "Shuffle", tint = Pt.Teal)
                }
            }
            IconButton(onClick = { MusicLibrary.invalidate(); refresh++ }) {
                Icon(Icons.Filled.Refresh, "Rescan", tint = Pt.TextDim)
            }
        }

        if (stack.isEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(TABS) { t ->
                    val sel = t == tab
                    Text(
                        t.label,
                        color = if (sel) Pt.Bg1 else Pt.Text,
                        fontSize = 14.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .then(
                                if (sel) Modifier.background(Pt.accent)
                                else Modifier.background(Pt.Glass).border(1.dp, Pt.GlassBorder, RoundedCornerShape(50))
                            )
                            .clickable { tab = t }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    )
                }
            }
        }

        when {
            !hasPermission -> PermissionCard(onRequestPermission)
            !loading && isTrackList && tracks.isEmpty() -> EmptyCard(
                if (currentId == MusicLibrary.LOSSLESS) "No FLAC / WAV / ALAC files found yet.\nCopy them into your phone's Music folder."
                else "No songs found.\nCopy music into your phone's Music folder, then tap ⟳."
            )
            isTrackList -> LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 170.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(tracks, key = { it.id }) { t ->
                    TrackRow(t, playing = player.currentTrackId == t.id) { player.play(t, currentId) }
                }
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 170.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(folders, key = { it.mediaId }) { item ->
                    val md = item.mediaMetadata
                    val icon = when (md.mediaType) {
                        MediaMetadata.MEDIA_TYPE_ALBUM -> Icons.Filled.Album
                        MediaMetadata.MEDIA_TYPE_ARTIST -> Icons.Filled.Person
                        else -> Icons.Filled.Folder
                    }
                    FolderRow(icon, md.title?.toString() ?: "", md.subtitle?.toString()) {
                        stack.add(Level(item.mediaId, md.title?.toString() ?: ""))
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRow(track: Track, playing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .then(if (playing) Modifier.background(Pt.Glass).border(1.dp, Pt.Teal.copy(alpha = 0.5f), RoundedCornerShape(16.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Pt.Glass),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.MusicNote, null, tint = if (playing) Pt.Teal else Pt.TextDim)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, color = if (playing) Pt.Teal else Pt.Text, fontSize = 15.sp,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                "${track.artist} · ${formatTime(track.durationMs)}", color = Pt.TextDim, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        FormatBadge(track.format)
    }
}

@Composable
fun FormatBadge(format: String) {
    val lossless = isLossless(format)
    Text(
        format,
        color = if (lossless) Pt.Bg1 else Pt.TextDim,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .then(if (lossless) Modifier.background(Pt.accent) else Modifier.border(1.dp, Pt.GlassBorder, RoundedCornerShape(6.dp)))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun FolderRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Pt.Glass),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Pt.Violet) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Pt.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = Pt.TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PermissionCard(onRequest: () -> Unit) {
    Column(
        Modifier.padding(18.dp).fillMaxWidth().glass().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Allow music access", color = Pt.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "PureTone needs permission to read the songs on your phone. It only reads them — nothing is uploaded or changed.",
            color = Pt.TextDim, fontSize = 14.sp
        )
        Text(
            "Allow",
            color = Pt.Bg1, fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Pt.accent)
                .clickable(onClick = onRequest)
                .padding(horizontal = 22.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun EmptyCard(text: String) {
    Column(Modifier.padding(18.dp).fillMaxWidth().glass().padding(20.dp)) {
        Text(text, color = Pt.TextDim, fontSize = 14.sp)
    }
}

fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}
