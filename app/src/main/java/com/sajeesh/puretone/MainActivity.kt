package com.sajeesh.puretone

import android.Manifest
import android.os.Build
import android.content.Intent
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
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
import com.sajeesh.puretone.carsound.AutoTune
import com.sajeesh.puretone.carsound.CarSoundScreen
import com.sajeesh.puretone.carsound.CarSoundService
import com.sajeesh.puretone.carsound.Engine
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.outlined.Speaker
import com.sajeesh.puretone.library.MusicLibrary
import com.sajeesh.puretone.ui.CarScreen
import com.sajeesh.puretone.ui.EqualizerScreen
import com.sajeesh.puretone.ui.LibraryScreen
import com.sajeesh.puretone.ui.NowPlayingScreen
import com.sajeesh.puretone.ui.PlayerConnection
import com.sajeesh.puretone.ui.Pt
import com.sajeesh.puretone.ui.PureToneTheme
import com.sajeesh.puretone.ui.HomeScreen
import com.sajeesh.puretone.ui.LibraryLevel
import com.sajeesh.puretone.ui.LibraryMode
import com.sajeesh.puretone.ui.TrackArtById

class MainActivity : ComponentActivity() {
    companion object {
        const val OPEN = "open"
        const val CAR_SOUND = "car_sound"
    }

    /** Set when the Car Sound notification (or a test) asks for that tab. */
    private val openCarSound = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        EqStore.init(this)
        if (intent?.getStringExtra(OPEN) == CAR_SOUND) openCarSound.intValue++
        setContent {
            PureToneTheme { AppShell(openCarSound.intValue) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getStringExtra(OPEN) == CAR_SOUND) openCarSound.intValue++
    }

    override fun onStart() {
        super.onStart()
        CarSoundService.start(this)
    }

    override fun onStop() {
        Engine.setBypass(false)
        AutoTune.leftScreen()
        super.onStop()
    }
}

private enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home("Home", Icons.Outlined.Home, Icons.Filled.Home),
    Search("Search", Icons.Outlined.Search, Icons.Filled.Search),
    Library("Your Library", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic),
    CarSound("Car Sound", Icons.Outlined.Speaker, Icons.Filled.Speaker),
}

/** Full-screen settings pages, opened from Home. */
private enum class Page(val title: String) { None(""), Eq("PureTone equalizer"), Dua("Dua in the car") }

@Composable
private fun AppShell(openCarSound: Int = 0) {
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

    var tab by remember { mutableStateOf(Tab.Home) }
    var page by remember { mutableStateOf(Page.None) }
    var showPlayer by remember { mutableStateOf(false) }
    var openRequest by remember { mutableStateOf<LibraryLevel?>(null) }
    LaunchedEffect(openCarSound) { if (openCarSound > 0) { tab = Tab.CarSound; page = Page.None; showPlayer = false } }

    BackHandler(enabled = page != Page.None) { page = Page.None }
    BackHandler(enabled = showPlayer && page == Page.None) { showPlayer = false }
    BackHandler(enabled = !showPlayer && page == Page.None && tab != Tab.Home) { tab = Tab.Home }

    Box(
        Modifier
            .fillMaxSize()
            .background(Pt.background)
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            when (tab) {
                Tab.Home -> HomeScreen(
                    player = player,
                    hasPermission = hasPermission,
                    onRequestPermission = { launcher.launch(permissions) },
                    reloadKey = reloadKey,
                    onOpen = { level -> openRequest = level; tab = Tab.Library },
                    onOpenEq = { page = Page.Eq },
                    onOpenDua = { page = Page.Dua },
                )
                Tab.Search -> LibraryScreen(
                    player = player,
                    hasPermission = hasPermission,
                    onRequestPermission = { launcher.launch(permissions) },
                    reloadKey = reloadKey,
                    mode = LibraryMode.Search,
                )
                Tab.Library -> LibraryScreen(
                    player = player,
                    hasPermission = hasPermission,
                    onRequestPermission = { launcher.launch(permissions) },
                    reloadKey = reloadKey,
                    mode = LibraryMode.Library,
                    openRequest = openRequest,
                    onOpenHandled = { openRequest = null },
                )
                Tab.CarSound -> CarSoundScreen()
            }
        }

        // Bottom: mini player + tab bar, over a fade to black
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000), Color.Black)))
                .navigationBarsPadding()
        ) {
            if (player.hasItem) {
                MiniPlayer(player) { showPlayer = true }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Tab.entries.forEach { t ->
                    val selected = t == tab
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable { tab = t }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            if (selected) t.selectedIcon else t.icon, t.label,
                            tint = if (selected) Pt.Text else Pt.TextDim,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            t.label, color = if (selected) Pt.Text else Pt.TextDim, fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        // Full-screen player slides up over everything
        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            NowPlayingScreen(
                player,
                onOpenEq = { page = Page.Eq },
                onClose = { showPlayer = false },
            )
        }

        // Settings pages (Equalizer, Dua) on top
        if (page != Page.None) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Pt.Bg1)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { page = Page.None }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Pt.Text)
                    }
                    Text(page.title, color = Pt.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                when (page) {
                    Page.Eq -> EqualizerScreen()
                    Page.Dua -> CarScreen()
                    Page.None -> {}
                }
            }
        }
    }
}

@Composable
private fun MiniPlayer(player: PlayerConnection, onOpen: () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Pt.Elevated)
            .clickable(onClick = onOpen)
    ) {
        Row(
            Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtById(player.currentTrackId, 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(player.title, color = Pt.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(player.artist, player.quality).filter { it.isNotBlank() }.joinToString(" · "),
                    color = Pt.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { player.togglePlay() }) {
                Icon(if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/Pause", tint = Pt.Text, modifier = Modifier.size(30.dp))
            }
        }
        val d = player.durationMs.coerceAtLeast(1L).toFloat()
        LinearProgressIndicator(
            progress = { (player.positionMs / d).coerceIn(0f, 1f) },
            modifier = Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(2.dp),
            color = Pt.Text,
            trackColor = Color(0x33FFFFFF),
        )
        Spacer(Modifier.height(2.dp))
    }
}
