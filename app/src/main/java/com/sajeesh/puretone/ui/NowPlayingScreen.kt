package com.sajeesh.puretone.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.sajeesh.puretone.eq.EqStore

/** Full-screen player, opened from the mini player. */
@Composable
fun NowPlayingScreen(
    player: PlayerConnection,
    onOpenEq: () -> Unit,
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val eq by EqStore.state.collectAsState()
    val art = player.artwork
    val tint by animateColorAsState(
        remember(art) { art?.deepColor() ?: Color(0xFF404040) },
        animationSpec = tween(600),
        label = "artTint",
    )

    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to tint, 0.75f to Pt.Bg1, 1f to Pt.Bg1))
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Close", tint = Pt.Text, modifier = Modifier.size(32.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PLAYING FROM ALBUM", color = Pt.Text, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
                    Text(
                        player.album.ifBlank { "PureTone" }, color = Pt.Text, fontSize = 13.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                IconButton(onClick = onOpenEq) {
                    Icon(Icons.Filled.GraphicEq, "Equalizer", tint = if (eq.enabled) Pt.Green else Pt.Text)
                }
            }

            if (!player.hasItem) {
                Spacer(Modifier.height(120.dp))
                Text("Pick a song from your library", color = Pt.TextDim, fontSize = 16.sp)
                return@Column
            }

            Spacer(Modifier.height(28.dp))
            // Artwork
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .shadow(24.dp, RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .background(Pt.Elevated),
                contentAlignment = Alignment.Center
            ) {
                if (art != null) {
                    Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Filled.MusicNote, null, tint = Pt.TextFaint, modifier = Modifier.size(96.dp))
                }
            }

            Spacer(Modifier.height(32.dp))
            // Title + artist (left), quality tag (right)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        player.title, color = Pt.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        player.artist, color = Pt.TextDim, fontSize = 16.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (player.quality.isNotBlank()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        player.quality,
                        color = Pt.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (player.lossless) Pt.Green else Pt.TextDim)
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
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
                    thumbColor = Pt.Text,
                    activeTrackColor = Pt.Text,
                    inactiveTrackColor = Color(0x4DFFFFFF),
                ),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(formatTime(if (dragging) (dragValue * duration).toLong() else player.positionMs), color = Pt.TextDim, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text(formatTime(player.durationMs), color = Pt.TextDim, fontSize = 12.sp)
            }

            Spacer(Modifier.height(8.dp))
            // Controls
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = player::toggleShuffle) {
                    Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (player.shuffle) Pt.Green else Pt.Text)
                }
                IconButton(onClick = { player.previous() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipPrevious, "Previous", tint = Pt.Text, modifier = Modifier.size(40.dp))
                }
                Box(
                    Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Pt.Text)
                        .clickable { player.togglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (player.isPlaying) "Pause" else "Play",
                        tint = Pt.Black, modifier = Modifier.size(38.dp)
                    )
                }
                IconButton(onClick = { player.next() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipNext, "Next", tint = Pt.Text, modifier = Modifier.size(40.dp))
                }
                IconButton(onClick = player::cycleRepeat) {
                    Icon(
                        if (player.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        "Repeat",
                        tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) Pt.Text else Pt.Green
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            // EQ status
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x33FFFFFF))
                    .clickable(onClick = onOpenEq)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.GraphicEq, null, tint = if (eq.enabled) Pt.Green else Pt.Text, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (eq.enabled) "EQ: ${eq.presetName}" else "Pure · EQ off", color = Pt.Text, fontSize = 12.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
