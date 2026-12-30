package com.sajeesh.puretone.carsound

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as Sys
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sajeesh.puretone.R
import kotlin.math.abs
import kotlin.math.roundToInt

// Read from the current theme, so every screen and drawing follows a theme change at once.
private val Bg get() = Looks.now.bottom
private val Panel get() = Looks.now.panel
private val Line get() = Looks.now.line
private val Ink get() = Looks.now.ink
private val Dim get() = Looks.now.dim
private val Amber get() = Looks.now.accent

/** The Car Sound tab: sound profiles for every music app, the car tools, and app-wide options. */
@Composable
fun CarSoundScreen() {
    val s by Store.settings.collectAsStateWithLifecycle()
    val live by Engine.live.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // One scroll position per section
    val scroll = List(3) { rememberScrollState() }
    // PureTone draws no Material surface behind its tabs, so set the text colour here
    CompositionLocalProvider(LocalContentColor provides Ink) { Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Car Sound", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            listOf("Sound" to R.drawable.cs_stat, "Car" to R.drawable.cs_car, "Options" to R.drawable.cs_gear).forEachIndexed { i, (t, icon) ->
                SegmentedButton(
                    selected = tab == i, onClick = { tab = i },
                    shape = SegmentedButtonDefaults.itemShape(i, 3),
                    icon = { Icon(painterResource(icon), null, Modifier.size(18.dp)) },
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = Amber, activeContentColor = Looks.now.onAccent,
                        inactiveContainerColor = Color.Transparent, inactiveContentColor = Dim,
                        activeBorderColor = Amber, inactiveBorderColor = Line,
                    ),
                ) { Text(t) }
            }
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll[tab])
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (tab) {
                0 -> SoundTab(s, live)
                1 -> CarTab(s)
                else -> SettingsTab(s)
            }
            // Room for PureTone's mini player and tab bar
            Spacer(Modifier.height(150.dp))
        }
    }} }


@Composable
private fun SoundTab(s: Settings, live: Live) {
    Status(s, live)
    Missed(s, live)
    Setup()
    Profiles(s)
    Card(if (s.preset == "Custom") "Your own tuning" else s.preset) {
        Bands(s.gains)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Drag a handle up or down", color = Dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { Store.saveMine() }, enabled = s.preset == "Custom") { Text("Save as My Sound") }
        }
        SliderRow("Richness", "${(s.richness * 100).roundToInt()}%", s.richness, 0f..1f, fromZero = true) { Store.setRichness(it) }
        Text(
            "Brings out quiet detail and keeps music full at low volume. Set it to 0% for untouched dynamics.",
            color = Dim, fontSize = 13.sp, lineHeight = 18.sp,
        )
        if (live.active) Compare()
        HorizontalDivider(color = Line)
        Toggle("Streaming Enhance", "Lifts the fine treble and deep bass that Spotify and YouTube Music soften. It can't bring back detail that is gone.", s.streaming) { v ->
            Store.update { it.copy(streaming = v) }
        }
    }
}

/** Families on top, the profiles of the chosen family below, each with a drawing of its curve. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Profiles(s: Settings) {
    val mine = s.mySound?.let { listOf(Group(Store.MINE, listOf(Preset(Store.MINE, "Your saved tuning", s.myRichness, it)))) }.orEmpty()
    val groups = mine + Presets.GROUPS
    var open by rememberSaveable {
        mutableStateOf(groups.firstOrNull { g -> g.presets.any { it.name == s.preset } }?.name ?: Presets.GROUPS[0].name)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { g ->
                FilterChip(selected = g.name == open, onClick = { open = g.name }, label = { Text(g.name) })
            }
        }
        val shown = (groups.firstOrNull { it.name == open } ?: groups[0]).presets
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(shown, key = { it.name }) { p -> ProfileCard(p, p.name == s.preset) }
        }
    }
}

@Composable
private fun ProfileCard(p: Preset, on: Boolean) {
    Column(
        Modifier
            .width(200.dp).height(164.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .border(if (on) 2.dp else 1.dp, if (on) Amber else Line, RoundedCornerShape(16.dp))
            .selectable(on) { Store.choose(p) }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(44.dp)) {
            fun y(g: Float) = size.height * (.5f - g / 18f)
            drawLine(Line, Offset(0f, y(0f)), Offset(size.width, y(0f)), 1.dp.toPx())
            drawPath(curve(p.gains, { it * size.width }, ::y), if (on) Amber else Dim, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        Text(p.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (on) Amber else Ink)
        Text(p.note, fontSize = 12.sp, lineHeight = 16.sp, color = Dim, maxLines = 3)
    }
}

/** The smooth curve as a path; x gets 0..1 from the lowest to the highest band. */
private fun curve(g: List<Float>, x: (Float) -> Float, y: (Float) -> Float) = Path().apply {
    for (k in 0..120) {
        val pos = k / 120f * 9f
        val lo = pos.toInt().coerceAtMost(8)
        val f = EqMath.FREQS[lo] * Math.pow((EqMath.FREQS[lo + 1] / EqMath.FREQS[lo]).toDouble(), (pos - lo).toDouble()).toFloat()
        if (k == 0) moveTo(x(0f), y(EqMath.gainAt(f, g))) else lineTo(x(k / 120f), y(EqMath.gainAt(f, g)))
    }
}

@Composable
private fun CarTab(s: Settings) {
    val stage by AutoTune.stage.collectAsStateWithLifecycle()
    if (stage != Stage.Idle) { TuneFlow(stage); return }
    SpeedCard(s)
    SoundCheck()
    TuneCards(s)
    Card("Balance and fader") {
        SliderRow("Left / right", balanceText(s.balance), s.balance, -1f..1f) { v ->
            Store.update { it.copy(balance = if (abs(v) < 0.06f) 0f else v) }
        }
        HorizontalDivider(color = Line)
        Text("Front / rear", fontSize = 15.sp)
        Text(
            "Android Auto sends only left and right to the car, so front / rear is set on the Acadia's " +
                "own screen: on the radio's Now Playing screen tap the settings icon, then Sound, " +
                "then Fade/Balance.",
            color = Dim, fontSize = 14.sp, lineHeight = 20.sp,
        )
    }
    Card("Volume trim") {
        SliderRow("Level", "%+d dB".format(s.level.roundToInt()).replace("+0", "0"), s.level, -6f..6f) { v ->
            Store.update { it.copy(level = v.roundToInt().toFloat()) }
        }
    }
}

@Composable
private fun SettingsTab(s: Settings) {
    Card("App theme") {
        Looks.ALL.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { k -> ThemeTile(k, k.name == s.theme, Modifier.weight(1f)) }
            }
        }
    }
    BluetoothCard(s)
    Card("Options") {
        Toggle("Use without the car", "Try it with headphones or the phone speaker", s.everywhere) { v ->
            Store.update { it.copy(everywhere = v) }
        }
        Toggle(
            "PureTone songs keep their own equalizer",
            if (s.pureToneOwnEq) "In the car only your car tuning and balance are added to PureTone songs"
            else "In the car, PureTone songs use the Car Sound profile too. Streaming Enhance is never used on them.",
            s.pureToneOwnEq,
        ) { v -> Store.update { it.copy(pureToneOwnEq = v) } }
        Toggle("Whole-phone mode", "Backup for a music app that is not picked up. It may not reach the car.", s.wholePhone) { v ->
            Store.update { it.copy(wholePhone = v) }
        }
    }
    AllApps()
    Card("Best quality from your music apps") {
        Tip("Spotify", "Profile picture, Settings, Media Quality. Choose Lossless if your plan has it, otherwise Very High, for mobile data too.")
        Tip("YouTube Music", "Profile picture, Settings, Data saving. Set mobile network and Wi-Fi to Always High.")
        Tip("Avoid doubling", "Keep Spotify's own equalizer and any other equalizer app off.")
    }
}

/** Shows the theme in its own colours. */
@Composable
private fun ThemeTile(k: Look, on: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(k.top, k.bottom)))
            .border(if (on) 2.dp else 1.dp, if (on) Amber else Line, shape)
            .selectable(on) { Looks.now = k; Store.update { it.copy(theme = k.name) } }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(k.panel).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom,
        ) {
            listOf(18, 24, 14, 9, 12, 17, 21).forEach { Box(Modifier.weight(1f).height(it.dp).clip(RoundedCornerShape(2.dp)).background(k.accent)) }
        }
        Text(k.name, color = k.ink, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun BluetoothCard(s: Settings) {
    val c = LocalContext.current
    var outs by remember { mutableStateOf(CarLink.devices(c)) }
    LifecycleResumeEffect(Unit) { outs = CarLink.devices(c); onPauseOrDispose { } }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(3000); outs = CarLink.devices(c) } }
    Card("Turn on with") {
        listOf(
            Triple(CarLink.AA_ONLY, "Android Auto only", "Plain Bluetooth never turns Car Sound on"),
            Triple(CarLink.MY_CAR, "Android Auto or my car's Bluetooth", "Earbuds and other speakers are left alone"),
            Triple(CarLink.ANY_BT, "Android Auto or any Bluetooth", "Also earbuds and speakers. Car tuning will be used on them too"),
        ).forEach { (mode, title, sub) ->
            Row(
                Modifier.fillMaxWidth().selectable(s.btMode == mode) { Store.update { it.copy(btMode = mode) } },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(s.btMode == mode, onClick = null)
                Spacer(Modifier.width(8.dp))
                Column { Text(title, fontSize = 15.sp); Text(sub, color = Dim, fontSize = 13.sp) }
            }
        }
        if (s.btMode == CarLink.MY_CAR) {
            HorizontalDivider(color = Line)
            Text("Your car's Bluetooth", fontSize = 15.sp)
            Text(
                s.btCarName.ifBlank { "Not known yet. It is learned the next time Android Auto connects, or choose it below while the phone is connected to the car's Bluetooth." },
                color = if (s.btCarName.isBlank()) Dim else Amber, fontSize = 14.sp, lineHeight = 20.sp,
            )
            CarLink.choices(outs).filter { !CarLink.same(it, s.btCarName, s.btCarAddress) }.forEach { o ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Connected now: ${o.name}", Modifier.weight(1f), color = Dim, fontSize = 13.sp)
                    TextButton(onClick = { Store.update { it.copy(btCarName = o.name, btCarAddress = o.address) } }) { Text("This is my car") }
                }
            }
        }
    }
}

@Composable
private fun SpeedCard(s: Settings) {
    val c = LocalContext.current
    val live by Engine.live.collectAsStateWithLifecycle()
    var fine by remember { mutableStateOf(SpeedPermission.fine(c)) }
    var always by remember { mutableStateOf(SpeedPermission.always(c)) }
    LifecycleResumeEffect(Unit) { fine = SpeedPermission.fine(c); always = SpeedPermission.always(c); onPauseOrDispose { } }
    val askAlways = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { always = it }
    val askFine = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        fine = r[android.Manifest.permission.ACCESS_FINE_LOCATION] == true
        CarSoundService.start(c)
    }
    Card("Speed Sound") {
        Text(
            "At high speed, road and wind noise hide voices and detail. Speed Sound lifts voices, deep bass and " +
                "richness a little more the faster you drive, using the phone's GPS speed. The speed is never saved.",
            color = Dim, fontSize = 14.sp, lineHeight = 20.sp,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SpeedSound.NAMES.forEachIndexed { i, t ->
                SegmentedButton(
                    selected = s.speedMode == i, onClick = { Store.update { it.copy(speedMode = i) } },
                    shape = SegmentedButtonDefaults.itemShape(i, SpeedSound.NAMES.size),
                ) { Text(t) }
            }
        }
        if (s.speedMode != SpeedSound.OFF) when {
            !fine -> {
                Text("Speed Sound needs your location to know your speed.", color = Amber, fontSize = 14.sp)
                Button(onClick = {
                    askFine.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text("Allow location") }
            }
            !always && android.os.Build.VERSION.SDK_INT >= 29 -> {
                Text(
                    "To start by itself in the car without opening PureTone, choose \"Allow all the time\" on the next screen.",
                    color = Dim, fontSize = 13.sp, lineHeight = 18.sp,
                )
                OutlinedButton(onClick = { askAlways.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) }) { Text("Allow all the time") }
            }
        }
        val text = when {
            s.speedMode == SpeedSound.OFF -> null
            !live.car -> "Works while you drive with Android Auto or the car's Bluetooth."
            live.speed == null -> "Waiting for GPS speed."
            else -> "%.0f km/h now: voices +%.1f dB".format(live.speed, SpeedSound.voiceLift(live.road))
        }
        if (text != null) Text(text, color = if (live.road > 0f) Amber else Dim, fontSize = 14.sp)
    }
}

@Composable
private fun Tip(title: String, text: String) {
    Column {
        Text(title, fontSize = 15.sp)
        Text(text, color = Dim, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

/** Says so plainly when music plays but no app has been picked up. */
@Composable
private fun Missed(s: Settings, live: Live) {
    val now = live.active && live.otherPlaying && live.apps.none { it != Engine.PLAYER } && !s.wholePhone && live.error == null
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(now) { show = false; if (now) { kotlinx.coroutines.delay(4000); show = true } }
    if (!show) return
    Card("This song isn't being shaped yet") {
        Text(
            "Pause it and play it again. If this message stays, use whole-phone mode.",
            color = Dim, fontSize = 14.sp, lineHeight = 20.sp,
        )
        Button(onClick = { Store.update { it.copy(wholePhone = true) } }) { Text("Use whole-phone mode") }
    }
}

@Composable
private fun SoundCheck() {
    val c = LocalContext.current
    val step by CarCheck.step.collectAsStateWithLifecycle()
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(step) { if (step != null) done = true }
    Card("Car sound check") {
        Text(
            step ?: if (done) "Did the sound change clearly at each step? Then the equalizer is reaching your speakers."
            else "Plays a short tune that switches between original and a strong equalizer effect, then left and right. Run it parked, with Android Auto connected.",
            color = if (step != null) Amber else Dim,
            fontSize = if (step != null) 20.sp else 14.sp, lineHeight = if (step != null) 26.sp else 20.sp,
        )
        Button(onClick = { if (step == null) CarCheck.start(c) else CarCheck.stop() }) {
            Text(if (step == null) "Play sound check" else "Stop")
        }
    }
}

private fun balanceText(b: Float): String {
    val p = (abs(b) * 100).roundToInt()
    return when { p == 0 -> "Centre"; b < 0 -> "Left $p%"; else -> "Right $p%" }
}

@Composable
private fun Status(s: Settings, live: Live) {
    val c = LocalContext.current
    val names = live.apps.map { pkg ->
        try {
            c.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() }
        } catch (_: Exception) { pkg }
    }.distinct()
    val title = when {
        !s.on -> "Equalizer off"
        live.active && live.car -> if (live.via == "Android Auto" || live.via.isEmpty()) "On in the car" else "On in the car (Bluetooth)"
        live.active -> "On"
        else -> "Waiting for the car"
    }
    val detail = live.error ?: when {
        !s.on -> "Music plays without any change"
        live.active && s.wholePhone -> "Shaping the phone's whole output"
        live.active && names.isNotEmpty() -> "Shaping " + names.joinToString()
        live.active -> "Play a song. If it is already playing, pause and play it once."
        else -> "Turns on by itself when the car connects"
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = if (live.active) Amber else Ink)
            Text(detail, color = Dim, fontSize = 14.sp, lineHeight = 20.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = s.on,
            onCheckedChange = { v -> Store.update { it.copy(on = v) } },
            modifier = Modifier.semantics { contentDescription = "Equalizer" },
        )
    }
}

@Composable
fun Card(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
fun SliderRow(
    label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>,
    fromZero: Boolean = false, set: (Float) -> Unit,
) {
    Row {
        Text(label, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(value, color = Amber, fontSize = 15.sp)
    }
    Slider(
        v, set, valueRange = range,
        modifier = Modifier.semantics { contentDescription = label },
        // For balance and level the middle means "no change", so neither side is highlighted
        colors = SliderDefaults.colors(activeTrackColor = if (fromZero) Amber else Line, inactiveTrackColor = Line),
    )
}

@Composable
fun Toggle(title: String, sub: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { set(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            Text(sub, color = Dim, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(on, set)
    }
}

/** Ten handles over the smooth curve that is really applied. Only a touch on a handle moves it, so the page still scrolls. */
@Composable
private fun Bands(gains: List<Float>) {
    val now by rememberUpdatedState(gains)
    var held by remember { mutableIntStateOf(-1) }
    val labels = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    val max = EqMath.MAX_GAIN
    Column {
        Row {
            gains.forEachIndexed { i, g ->
                val r = (g * 10).roundToInt() / 10f
                Text(
                    if (r == 0f) "0" else if (r % 1f == 0f) "%+d".format(r.toInt()) else "%+.1f".format(r),
                    Modifier.weight(1f), fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1,
                    softWrap = false, color = if (i == held) Amber else Dim,
                )
            }
        }
        Canvas(
            Modifier
                .fillMaxWidth().height(200.dp)
                .semantics { contentDescription = "Ten-band equalizer" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val col = size.width / 10f
                        val pad = 14.dp.toPx()
                        val span = size.height - 2 * pad
                        val i = (down.position.x / col).toInt().coerceIn(0, 9)
                        val y = pad + (max - now[i]) / (2 * max) * span
                        if (abs(down.position.y - y) < 30.dp.toPx()) {
                            down.consume()
                            held = i
                            var g = now[i]
                            drag(down.id) { p ->
                                g = (g - p.positionChange().y / span * 2 * max).coerceIn(-max, max)
                                p.consume()
                                Store.setBand(i, (g * 2).roundToInt() / 2f)
                            }
                            held = -1
                        }
                    }
                }
        ) {
            val col = size.width / 10f
            val pad = 14.dp.toPx()
            val span = size.height - 2 * pad
            fun y(g: Float) = pad + (max - g) / (2 * max) * span
            drawLine(Line, Offset(0f, y(0f)), Offset(size.width, y(0f)), 1.dp.toPx())
            for (i in 0..9) {
                val x = col * (i + .5f)
                drawLine(Line, Offset(x, pad), Offset(x, size.height - pad), 2.dp.toPx(), StrokeCap.Round)
            }
            val path = curve(gains, { col * (it * 9f + .5f) }, ::y)
            drawPath(path, Amber.copy(alpha = .55f), style = Stroke(2.dp.toPx()))
            for (i in 0..9) {
                val w = 24.dp.toPx(); val hgt = 12.dp.toPx()
                drawRoundRect(
                    if (i == held) Ink else Amber,
                    Offset(col * (i + .5f) - w / 2, y(gains[i]) - hgt / 2), Size(w, hgt), CornerRadius(4.dp.toPx()),
                )
            }
        }
        Row {
            labels.forEach {
                Text(it, Modifier.weight(1f), fontSize = 11.sp, color = Dim, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun Compare() {
    var original by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { Engine.setBypass(false) } }
    LifecycleResumeEffect(Unit) { onPauseOrDispose { original = false } }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("Original", "Equalizer").forEachIndexed { i, t ->
            SegmentedButton(
                selected = original == (i == 0),
                onClick = { original = i == 0; Engine.setBypass(original) },
                shape = SegmentedButtonDefaults.itemShape(i, 2),
            ) { Text(t) }
        }
    }
}

/** Two one-time permissions. The card disappears once both are done. */
@SuppressLint("BatteryLife")
@Composable
private fun Setup() {
    val c = LocalContext.current
    fun notes() = Build.VERSION.SDK_INT < 33 ||
        c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == 0
    fun battery() = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
    var n by remember { mutableStateOf(notes()) }
    var b by remember { mutableStateOf(battery()) }
    LifecycleResumeEffect(Unit) { n = notes(); b = battery(); onPauseOrDispose { } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { n = it }
    if (n && b) return
    Card("Finish setting up") {
        if (!b) Step("Keep it ready in the background", "So it can turn on by itself in the car") {
            c.startActivity(Intent(Sys.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + c.packageName)))
        }
        if (!n) Step("Show status", "A small notification with an on/off button") {
            ask.launch("android.permission.POST_NOTIFICATIONS")
        }
    }
}

@Composable
private fun Step(title: String, sub: String, go: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            Text(sub, color = Dim, fontSize = 13.sp)
        }
        Button(onClick = go) { Text("Allow") }
    }
}

@Composable
private fun AllApps() {
    val c = LocalContext.current
    var ok by remember { mutableStateOf(SessionScan.allowed(c)) }
    LifecycleResumeEffect(Unit) { ok = SessionScan.allowed(c); onPauseOrDispose { } }
    val cmd = "adb shell pm grant com.sajeesh.puretone android.permission.DUMP"
    Card("Music app not picked up?") {
        if (ok) Text("Full detection is on: every music app is found by itself.", color = Dim, fontSize = 14.sp)
        else {
            Text(
                "Some apps don't tell Android they are playing. To find those too, connect the phone to a " +
                    "computer once with USB debugging and run this command, then restart the app:",
                color = Dim, fontSize = 14.sp, lineHeight = 20.sp,
            )
            Text(
                cmd, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Bg).padding(12.dp),
            )
            TextButton(onClick = {
                (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("command", cmd))
            }) { Text("Copy command") }
        }
    }
}
