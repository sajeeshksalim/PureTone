package com.sajeesh.puretone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sajeesh.puretone.library.MusicLibrary
import com.sajeesh.puretone.library.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

private data class AlbumCard(val id: String, val title: String, val artist: String, val first: Track, val newest: Long)
private data class ArtistCard(val id: String, val name: String, val first: Track, val songs: Int)

private data class HomeData(
    val recent: List<AlbumCard> = emptyList(),
    val artists: List<ArtistCard> = emptyList(),
    val songCount: Int = 0,
)

@Composable
fun HomeScreen(
    player: PlayerConnection,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    reloadKey: Int,
    onOpen: (LibraryLevel) -> Unit,
    onOpenEq: () -> Unit,
    onOpenDua: () -> Unit,
) {
    val context = LocalContext.current
    var data by remember { mutableStateOf(HomeData()) }

    LaunchedEffect(hasPermission, reloadKey) {
        data = withContext(Dispatchers.IO) {
            val all = MusicLibrary.tracks(context)
            val albums = all.groupBy { it.albumId }.map { (id, ts) ->
                val first = ts.minWith(compareBy({ it.trackNumber }, { it.title }))
                AlbumCard("album:$id", first.album, first.artist, first, ts.maxOf { it.modified })
            }
            val artists = all.groupBy { it.artist }.map { (name, ts) ->
                ArtistCard("artist:$name", name, ts.first(), ts.size)
            }
            HomeData(
                recent = albums.sortedByDescending { it.newest }.take(12),
                artists = artists.sortedByDescending { it.songs }.take(12),
                songCount = all.size,
            )
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 170.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Greeting + settings
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    greeting(), color = Pt.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onOpenEq) { Icon(Icons.Filled.GraphicEq, "Equalizer", tint = Pt.Text) }
                IconButton(onClick = onOpenDua) { Icon(Icons.Filled.DirectionsCar, "Dua settings", tint = Pt.Text) }
            }
        }

        if (!hasPermission) {
            item {
                Column(Modifier.padding(16.dp).fillMaxWidth().glass().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Allow music access", color = Pt.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("PureTone reads the songs on your phone. Nothing is uploaded.", color = Pt.TextDim, fontSize = 14.sp)
                    GreenPill("Allow", onRequestPermission)
                }
            }
            return@LazyColumn
        }

        if (data.songCount == 0) {
            item {
                Text(
                    "No songs yet. Copy FLAC / WAV / ALAC files into your phone's Music folder.",
                    color = Pt.TextDim, fontSize = 14.sp, modifier = Modifier.padding(16.dp)
                )
            }
            return@LazyColumn
        }

        // Quick picks: 2-column grid of recent albums
        item {
            Column(
                Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                data.recent.take(6).chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { a ->
                            Row(
                                Modifier
                                    .weight(1f)
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Pt.Elevated)
                                    .clickable { onOpen(LibraryLevel(a.id, a.title)) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TrackArt(a.first, 56.dp)
                                Text(
                                    a.title, color = Pt.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                )
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // Shuffle everything
        item {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Pt.Green)
                        .clickable { player.shuffleAll(MusicLibrary.SONGS) }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Shuffle, null, tint = Pt.Black)
                    Spacer(Modifier.width(8.dp))
                    Text("Shuffle all · ${data.songCount} songs", color = Pt.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }

        item { ShelfTitle("Recently added") }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(data.recent, key = { it.id }) { a ->
                    Column(Modifier.width(140.dp).clickable { onOpen(LibraryLevel(a.id, a.title)) }) {
                        Art(a.id, 140.dp, RoundedCornerShape(6.dp), Icons.Filled.Album) { a.first.uri }
                        Spacer(Modifier.height(8.dp))
                        Text(a.title, color = Pt.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(a.artist, color = Pt.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        item { ShelfTitle("Your top artists") }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(data.artists, key = { it.id }) { a ->
                    Column(
                        Modifier.width(120.dp).clickable { onOpen(LibraryLevel(a.id, a.name)) },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Art(a.id, 120.dp, CircleShape, Icons.Filled.Person) { a.first.uri }
                        Spacer(Modifier.height(8.dp))
                        Text(a.name, color = Pt.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Artist", color = Pt.TextDim, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfTitle(text: String) {
    Text(
        text, color = Pt.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp)
    )
}

@Composable
fun GreenPill(text: String, onClick: () -> Unit) {
    Text(
        text, color = Pt.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Pt.Green)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp)
    )
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 4..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}
