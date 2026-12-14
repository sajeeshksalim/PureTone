package com.sajeesh.puretone

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sajeesh.puretone.eq.EqStore
import com.sajeesh.puretone.library.MusicLibrary
import com.sajeesh.puretone.ui.CarScreen
import com.sajeesh.puretone.ui.EqualizerScreen
import com.sajeesh.puretone.ui.LibraryScreen
import com.sajeesh.puretone.ui.NowPlayingScreen
import com.sajeesh.puretone.ui.PlayerConnection
import com.sajeesh.puretone.ui.Pt
import com.sajeesh.puretone.ui.PureToneTheme
import com.sajeesh.puretone.ui.glass

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        EqStore.init(this)
        setContent {
            PureToneTheme { AppShell() }
        }
    }
}

private enum class Screen(val label: String, val icon: ImageVector) {
    Library("Library", Icons.Filled.LibraryMusic),
    Playing("Playing", Icons.Filled.PlayCircle),
    Eq("Equalizer", Icons.Filled.GraphicEq),
    Car("Car", Icons.Filled.DirectionsCar),
}

@Composable
private fun AppShell() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember { PlayerConnection(context.applicationContext, scope) }
    DisposableEffect(Unit) {
        player.connect()
        onDispose { player.release() }
    }

    var hasPermission by remember { mutableStateOf(MusicLibrary.hasPermission(context)) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val permissions = buildList {
        add(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermission = MusicLibrary.hasPermission(context)
        MusicLibrary.invalidate()
        reloadKey++
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(permissions)
    }

    var screen by remember { mutableStateOf(Screen.Library) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Pt.background)
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            when (screen) {
                Screen.Library -> LibraryScreen(
                    player = player,
                    hasPermission = hasPermission,
                    onRequestPermission = { launcher.launch(permissions) },
                    reloadKey = reloadKey,
                )
                Screen.Playing -> NowPlayingScreen(player, onOpenEq = { screen = Screen.Eq })
                Screen.Eq -> EqualizerScreen()
                Screen.Car -> CarScreen()
            }
        }

        // Bottom: mini player + navigation
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (player.hasItem && screen != Screen.Playing) {
                MiniPlayer(player) { screen = Screen.Playing }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .glass(radius = 28.dp)
                    .background(Color(0x99101633))
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Screen.entries.forEach { s ->
                    val selected = s == screen
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { screen = s }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(s.icon, s.label, tint = if (selected) Pt.Teal else Pt.TextDim)
                        Text(s.label, color = if (selected) Pt.Teal else Pt.TextDim, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayer(player: PlayerConnection, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .glass(radius = 22.dp)
            .background(Color(0x99101633))
            .clickable(onClick = onOpen)
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(10.dp).clip(CircleShape).background(if (player.isPlaying) Pt.Teal else Pt.TextDim)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(player.title, color = Pt.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(player.artist, player.quality).filter { it.isNotBlank() }.joinToString(" · "),
                    color = Pt.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { player.togglePlay() }) {
                Icon(if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/Pause", tint = Pt.Text)
            }
            IconButton(onClick = { player.next() }) {
                Icon(Icons.Filled.SkipNext, "Next", tint = Pt.Text)
            }
        }
        val d = player.durationMs.coerceAtLeast(1L).toFloat()
        LinearProgressIndicator(
            progress = { (player.positionMs / d).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = Pt.Teal,
            trackColor = Color.Transparent,
        )
    }
}
