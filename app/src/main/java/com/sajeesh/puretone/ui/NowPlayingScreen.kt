package com.sajeesh.puretone.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.sajeesh.puretone.eq.EqStore

@Composable
fun NowPlayingScreen(player: PlayerConnection, onOpenEq: () -> Unit, modifier: Modifier = Modifier) {
    val eq by EqStore.state.collectAsState()

    if (!player.hasItem) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Pick a song from your library", color = Pt.TextDim, fontSize = 16.sp)
        }
        return
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Artwork
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(30.dp, RoundedCornerShape(28.dp), ambientColor = Pt.Violet, spotColor = Pt.Teal)
                .clip(RoundedCornerShape(28.dp))
                .background(Pt.Glass)
                .border(1.dp, Pt.GlassBorder, RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center
        ) {
            val art = player.artwork
            if (art != null) {
                Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Filled.MusicNote, null, tint = Pt.Violet, modifier = Modifier.size(96.dp))
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            player.title, color = Pt.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
        Text(
            listOf(player.artist, player.album).filter { it.isNotBlank() }.joinToString(" — "),
            color = Pt.TextDim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (player.quality.isNotBlank()) {
                Chip(player.quality, highlighted = player.lossless)
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Pt.Glass)
                    .border(1.dp, Pt.GlassBorder, RoundedCornerShape(50))
                    .clickable(onClick = onOpenEq)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.GraphicEq, null, tint = if (eq.enabled) Pt.Teal else Pt.TextDim, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (eq.enabled) "EQ: ${eq.presetName}" else "Pure · EQ off",
                    color = Pt.Text, fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        // Seek bar
        var dragging by remember { mutableStateOf(false) }
        var dragValue by remember { mutableStateOf(0f) }
        val duration = player.durationMs.coerceAtLeast(1L).toFloat()
        val progress = if (dragging) dragValue else (player.positionMs / duration).coerceIn(0f, 1f)
        Slider(
            value = progress,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = {
                player.seekTo((dragValue * duration).toLong())
                dragging = false
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Pt.Teal,
                inactiveTrackColor = Color(0x22FFFFFF),
            ),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime(if (dragging) (dragValue * duration).toLong() else player.positionMs), color = Pt.TextDim, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text(formatTime(player.durationMs), color = Pt.TextDim, fontSize = 12.sp)
        }

        Spacer(Modifier.height(12.dp))
        // Controls
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = player::toggleShuffle) {
                Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (player.shuffle) Pt.Teal else Pt.TextDim)
            }
            IconButton(onClick = { player.previous() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.SkipPrevious, "Previous", tint = Pt.Text, modifier = Modifier.size(38.dp))
            }
            Box(
                Modifier
                    .size(78.dp)
                    .shadow(20.dp, CircleShape, ambientColor = Pt.Teal, spotColor = Pt.Teal)
                    .clip(CircleShape)
                    .background(Pt.accent)
                    .clickable { player.togglePlay() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    if (player.isPlaying) "Pause" else "Play",
                    tint = Pt.Bg1, modifier = Modifier.size(42.dp)
                )
            }
            IconButton(onClick = { player.next() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.SkipNext, "Next", tint = Pt.Text, modifier = Modifier.size(38.dp))
            }
            IconButton(onClick = player::cycleRepeat) {
                Icon(
                    if (player.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    "Repeat",
                    tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) Pt.TextDim else Pt.Teal
                )
            }
        }
        Spacer(Modifier.height(100.dp))
    }
}

@Composable
private fun Chip(text: String, highlighted: Boolean) {
    Text(
        text,
        color = if (highlighted) Pt.Bg1 else Pt.Text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (highlighted) Modifier.background(Pt.accent)
                else Modifier.background(Pt.Glass).border(1.dp, Pt.GlassBorder, RoundedCornerShape(50))
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}
