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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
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
import kotlinx.coroutines.delay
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

private data class SearchResults(
    val songs: List<Track> = emptyList(),
    val artists: List<MediaItem> = emptyList(),
    val albums: List<MediaItem> = emptyList(),
) {
    val isEmpty get() = songs.isEmpty() && artists.isEmpty() && albums.isEmpty()
}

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

    var losslessOnly by remember { mutableStateOf(MusicLibrary.losslessOnly(context)) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(SearchResults()) }
    val showSearch = searching && stack.isEmpty()

    LaunchedEffect(query, searching, refresh, reloadKey, hasPermission) {
        val q = query.trim()
        if (!searching || q.isEmpty()) {
            results = SearchResults()
            return@LaunchedEffect
        }
        delay(200) // wait until typing pauses
        val lower = q.lowercase()
        results = withContext(Dispatchers.IO) {
            fun matches(item: MediaItem) = item.mediaMetadata.title?.toString()?.lowercase()?.contains(lower) == true
            SearchResults(
                songs = MusicLibrary.search(context, q),
                artists = MusicLibrary.children(context, MusicLibrary.ARTISTS).filter(::matches),
                albums = MusicLibrary.children(context, MusicLibrary.ALBUMS).filter(::matches),
            )
        }
    }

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

    BackHandler(enabled = stack.isNotEmpty() || searching) {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        else { searching = false; query = "" }
    }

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
            if (!showSearch && isTrackList && tracks.isNotEmpty()) {
                IconButton(onClick = { player.shuffleAll(currentId) }) {
                    Icon(Icons.Filled.Shuffle, "Shuffle", tint = Pt.Teal)
                }
            }
            if (stack.isEmpty()) {
                IconButton(onClick = {
                    if (searching) { searching = false; query = "" } else searching = true
                }) {
                    Icon(
                        if (searching) Icons.Filled.Close else Icons.Filled.Search,
                        if (searching) "Close search" else "Search",
                        tint = if (searching) Pt.Teal else Pt.Text
                    )
                }
            }
            IconButton(onClick = { MusicLibrary.invalidate(); refresh++ }) {
                Icon(Icons.Filled.Refresh, "Rescan", tint = Pt.TextDim)
            }
        }

        if (showSearch) {
            SearchBar(query) { query = it }
        } else if (stack.isEmpty()) {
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
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (losslessOnly) "Lossless only · FLAC, WAV, AIFF, ALAC" else "Showing all formats",
                    color = if (losslessOnly) Pt.Teal else Pt.TextDim, fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = losslessOnly,
                    onCheckedChange = {
                        losslessOnly = it
                        MusicLibrary.setLosslessOnly(context, it)
                        refresh++
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Pt.Bg1,
                        checkedTrackColor = Pt.Teal,
                        uncheckedThumbColor = Pt.TextDim,
                        uncheckedTrackColor = Color(0x22FFFFFF),
                    ),
                )
            }
        }

        when {
            !hasPermission -> PermissionCard(onRequestPermission)
            showSearch -> when {
                query.isBlank() -> EmptyCard("Type a song, artist or album name.")
                results.isEmpty -> EmptyCard("No matches for \"${query.trim()}\".")
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 170.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (results.artists.isNotEmpty()) {
                        item(key = "h_artists") { SectionHeader("Artists") }
                        items(results.artists, key = { "a_" + it.mediaId }) { item ->
                            val md = item.mediaMetadata
                            FolderRow(Icons.Filled.Person, md.title?.toString() ?: "", md.subtitle?.toString()) {
                                stack.add(Level(item.mediaId, md.title?.toString() ?: ""))
                            }
                        }
                    }
                    if (results.albums.isNotEmpty()) {
                        item(key = "h_albums") { SectionHeader("Albums") }
                        items(results.albums, key = { "b_" + it.mediaId }) { item ->
                            val md = item.mediaMetadata
                            FolderRow(Icons.Filled.Album, md.title?.toString() ?: "", md.subtitle?.toString()) {
                                stack.add(Level(item.mediaId, md.title?.toString() ?: ""))
                            }
                        }
                    }
                    if (results.songs.isNotEmpty()) {
                        item(key = "h_songs") { SectionHeader("Songs · ${results.songs.size}") }
                        val listId = MusicLibrary.searchListId(query)
                        items(results.songs, key = { "s_" + it.id }) { t ->
                            TrackRow(t, playing = player.currentTrackId == t.id) { player.play(t, listId) }
                        }
                    }
                }
            }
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
private fun SearchBar(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(Pt.Glass)
            .border(1.dp, Pt.GlassBorder, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, null, tint = Pt.TextDim, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Songs, artists, albums", color = Pt.TextDim, fontSize = 15.sp)
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Pt.Text, fontSize = 15.sp),
                cursorBrush = SolidColor(Pt.Teal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Filled.Close, "Clear", tint = Pt.TextDim,
                modifier = Modifier.size(20.dp).clip(RoundedCornerShape(50)).clickable { onChange("") }
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text, color = Pt.Teal, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 2.dp)
    )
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
