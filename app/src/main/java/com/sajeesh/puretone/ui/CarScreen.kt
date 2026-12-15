package com.sajeesh.puretone.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.sajeesh.puretone.welcome.Announcer
import com.sajeesh.puretone.welcome.Weather
import com.sajeesh.puretone.welcome.WelcomePlayer
import com.sajeesh.puretone.welcome.WelcomeService
import com.sajeesh.puretone.welcome.WelcomeStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CarScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val welcome by WelcomeStore.state.collectAsState()
    val timing by WelcomeStore.timing.collectAsState()
    val events by WelcomeStore.log.collectAsState()

    var bluetoothOk by remember { mutableStateOf(hasBluetoothPermission(context)) }
    var backgroundOk by remember { mutableStateOf(isIgnoringBatteryOptimisation(context)) }
    var testing by remember { mutableStateOf(false) }
    var voices by remember { mutableStateOf<List<WelcomePlayer.VoiceOption>?>(null) }
    var englishVoices by remember { mutableStateOf<List<WelcomePlayer.VoiceOption>?>(null) }
    LaunchedEffect(Unit) { WelcomePlayer.loadEnglishVoiceOptions(context) { englishVoices = it } }
    var weatherNow by remember { mutableStateOf(Weather.fresh) }
    var locationOk by remember { mutableStateOf(Weather.hasLocationPermission(context)) }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    fun refreshWeather() = Weather.prefetch(context) { w -> mainHandler.post { if (w != null) weatherNow = w } }
    LaunchedEffect(Unit) { refreshWeather() }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        locationOk = Weather.hasLocationPermission(context)
        refreshWeather()
    }
    val hasRecordings = remember { Announcer.hasRecordings(context, Announcer.pieces(null, false)) }
    var carChoices by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    LaunchedEffect(Unit) { WelcomePlayer.loadVoiceOptions(context) { voices = it } }

    fun previewNote() {
        testing = true
        WelcomePlayer.playMessageOnly(context) { error ->
            testing = false
            if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
        }
    }

    fun preview() {
        testing = true
        WelcomePlayer.play(context) { error ->
            testing = false
            if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
        }
    }

    DisposableEffect(Unit) {
        onDispose { if (testing) WelcomePlayer.stop() }
    }

    val bluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { bluetoothOk = hasBluetoothPermission(context) }

    val backgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { backgroundOk = isIgnoringBatteryOptimisation(context) }

    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
            }
            WelcomeStore.setAudio(uri.toString(), displayName(context, uri))
        }
    }

    fun askBluetooth() {
        if (Build.VERSION.SDK_INT >= 31) {
            bluetoothLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
        }
    }

    fun askBackground() {
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        try {
            backgroundLauncher.launch(direct)
        } catch (_: ActivityNotFoundException) {
            backgroundLauncher.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    carChoices?.let { choices ->
        AlertDialog(
            onDismissRequest = { carChoices = null },
            containerColor = Pt.Bg1,
            title = { Text("Which one is your Acadia?", color = Pt.Text) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (choices.isEmpty()) {
                        Text(
                            "No paired Bluetooth devices found. Pair your phone with the Acadia first " +
                                "(Settings → Connections → Bluetooth), then come back.",
                            color = Pt.TextDim, fontSize = 13.sp
                        )
                    }
                    choices.forEach { (address, name) ->
                        Text(
                            name,
                            color = if (address == welcome.carAddress) Pt.Teal else Pt.Text,
                            fontSize = 15.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Pt.Glass)
                                .clickable {
                                    WelcomeStore.setCar(address, name)
                                    carChoices = null
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { carChoices = null }) { Text("Cancel", color = Pt.Teal) }
            },
        )
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header + main switch
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Car", color = Pt.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (welcome.enabled) "Welcome dua plays when Android Auto connects"
                    else "Welcome dua is off",
                    color = if (welcome.enabled) Pt.Teal else Pt.TextDim, fontSize = 14.sp
                )
            }
            Switch(
                checked = welcome.enabled,
                onCheckedChange = { on ->
                    WelcomeStore.setEnabled(on)
                    if (on && !bluetoothOk) askBluetooth()
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Pt.Bg1,
                    checkedTrackColor = Pt.Teal,
                    uncheckedThumbColor = Pt.TextDim,
                    uncheckedTrackColor = Color(0x22FFFFFF),
                ),
            )
        }

        // The dua
        Column(
            Modifier.fillMaxWidth().glass().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                WelcomePlayer.DUA_ARABIC,
                color = Pt.Text, fontSize = 22.sp, lineHeight = 38.sp, textAlign = TextAlign.Center,
            )
            Text(
                WelcomePlayer.DUA_LATIN,
                color = Pt.Teal, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
            Text(
                WelcomePlayer.DUA_MEANING,
                color = Pt.TextDim, fontSize = 13.sp, textAlign = TextAlign.Center,
            )
        }

        // Sound source
        Column(
            Modifier.fillMaxWidth().glass().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Sound", color = Pt.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                when (welcome.source) {
                    WelcomeStore.SOURCE_VOICE -> "Phone's Arabic voice, airline style"
                    WelcomeStore.SOURCE_FILE -> "Your file: ${welcome.audioName ?: "chosen audio"}"
                    else -> "Saudi airline travel dua recording (built in)"
                },
                color = Pt.TextDim, fontSize = 13.sp
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton("✈  Airline recording", primary = welcome.source == WelcomeStore.SOURCE_AIRLINE) {
                    WelcomeStore.setSource(WelcomeStore.SOURCE_AIRLINE); preview()
                }
                PillButton("Phone voice", primary = welcome.source == WelcomeStore.SOURCE_VOICE) {
                    WelcomeStore.setSource(WelcomeStore.SOURCE_VOICE)
                }
                PillButton(
                    if (welcome.audioUri == null) "Choose a file…" else "Your file",
                    primary = welcome.source == WelcomeStore.SOURCE_FILE,
                ) {
                    if (welcome.audioUri == null) pickLauncher.launch(arrayOf("audio/*"))
                    else WelcomeStore.setSource(WelcomeStore.SOURCE_FILE)
                }
                if (welcome.source == WelcomeStore.SOURCE_FILE) {
                    PillButton("Change file") { pickLauncher.launch(arrayOf("audio/*")) }
                }
            }

            if (welcome.source == WelcomeStore.SOURCE_VOICE) {
                Spacer(Modifier.height(4.dp))
                Text("Phone voice — airline style", color = Pt.Text, fontSize = 14.sp)
                Text(
                    "Recited slowly with a pause after each phrase, like the announcement on Saudia / flynas. " +
                        "Tap a voice to hear it and pick the one closest to the plane (a male voice sounds most similar).",
                    color = Pt.TextDim, fontSize = 12.sp
                )
                val list = voices
                when {
                    list == null -> Text("Loading voices…", color = Pt.TextDim, fontSize = 12.sp)
                    list.isEmpty() -> Text(
                        "No Arabic voice found. Install one: Settings → General management → Text-to-speech → " +
                            "Preferred engine ⚙ → Install voice data → Arabic.",
                        color = Pt.Pink, fontSize = 12.sp
                    )
                    else -> FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val selected = welcome.voiceName ?: ""
                        PillButton("Auto", primary = selected.isEmpty()) {
                            WelcomeStore.setVoice(null); preview()
                        }
                        list.forEach { v ->
                            PillButton(v.label, primary = v.name == selected) {
                                WelcomeStore.setVoice(v.name); preview()
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Airline announcement first", color = Pt.Text, fontSize = 14.sp)
                        Text("\"سيداتي وسادتي، نستمع الآن إلى دعاء السفر\"", color = Pt.TextDim, fontSize = 12.sp)
                    }
                    Switch(
                        checked = welcome.airlineIntro,
                        onCheckedChange = { WelcomeStore.setAirlineIntro(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Pt.Bg1,
                            checkedTrackColor = Pt.Teal,
                            uncheckedThumbColor = Pt.TextDim,
                            uncheckedTrackColor = Color(0x22FFFFFF),
                        ),
                    )
                }
            }
        }

        // Volume + welcome message
        Column(
            Modifier.fillMaxWidth().glass().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Volume", color = Pt.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("${welcome.volumePercent}%", color = Pt.Teal, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
            Text(
                "Set to this level while the dua and announcement play, then back to where it was.",
                color = Pt.TextDim, fontSize = 12.sp
            )
            var sliderValue by remember(welcome.volumePercent) { mutableStateOf(welcome.volumePercent.toFloat()) }
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { WelcomeStore.setVolumePercent(sliderValue.toInt()) },
                valueRange = 5f..100f,
                steps = 18,
                colors = SliderDefaults.colors(
                    thumbColor = Pt.Teal,
                    activeTrackColor = Pt.Teal,
                    inactiveTrackColor = Color(0x22FFFFFF),
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
            )

            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Start-up announcement", color = Pt.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("After the dua, like a flight announcement", color = Pt.TextDim, fontSize = 12.sp)
                }
                Switch(
                    checked = welcome.messageEnabled,
                    onCheckedChange = { WelcomeStore.setMessageEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Pt.Bg1,
                        checkedTrackColor = Pt.Teal,
                        uncheckedThumbColor = Pt.TextDim,
                        uncheckedTrackColor = Color(0x22FFFFFF),
                    ),
                )
            }
            if (welcome.messageEnabled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Start-up sound", color = Pt.Text, fontSize = 14.sp)
                        Text("Tech power-on, scan tone and chime, then a soft hum under the voice", color = Pt.TextDim, fontSize = 12.sp)
                    }
                    Switch(
                        checked = welcome.cinematic,
                        onCheckedChange = { WelcomeStore.setCinematic(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Pt.Bg1,
                            checkedTrackColor = Pt.Teal,
                            uncheckedThumbColor = Pt.TextDim,
                            uncheckedTrackColor = Color(0x22FFFFFF),
                        ),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Outside weather", color = Pt.Text, fontSize = 14.sp)
                        Text(
                            weatherNow?.let { "Now: ${it.tempC}°C" } ?: "Temperature and conditions where you are",
                            color = Pt.TextDim, fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = welcome.weatherEnabled,
                        onCheckedChange = { WelcomeStore.setWeatherEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Pt.Bg1,
                            checkedTrackColor = Pt.Teal,
                            uncheckedThumbColor = Pt.TextDim,
                            uncheckedTrackColor = Color(0x22FFFFFF),
                        ),
                    )
                }

                // What will be said next time
                Text(
                    "\u201C" + Announcer.sentence(Announcer.pieces(weatherNow, welcome.weatherEnabled)) + "\u201D",
                    color = Pt.Text, fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Pt.Glass)
                        .border(1.dp, Pt.GlassBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                )

                if (!hasRecordings) {
                    Text(
                        "Announcer recordings not added yet: the phone's voice is used for now.",
                        color = Pt.Pink, fontSize = 12.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Voice speed", color = Pt.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("${welcome.voiceSpeed}%", color = Pt.Teal, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    var speedValue by remember(welcome.voiceSpeed) { mutableStateOf(welcome.voiceSpeed.toFloat()) }
                    Slider(
                        value = speedValue,
                        onValueChange = { speedValue = it },
                        onValueChangeFinished = { WelcomeStore.setVoiceSpeed(Math.round(speedValue / 2f) * 2) },
                        valueRange = 80f..150f,
                        steps = 34,
                        colors = SliderDefaults.colors(
                            thumbColor = Pt.Teal,
                            activeTrackColor = Pt.Teal,
                            inactiveTrackColor = Color(0x22FFFFFF),
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent,
                        ),
                    )
                    Text("Phone voice", color = Pt.Text, fontSize = 14.sp)
                    val ev = englishVoices
                    when {
                        ev == null -> Text("Loading voices…", color = Pt.TextDim, fontSize = 12.sp)
                        ev.isEmpty() -> Text("Using the phone's default English voice.", color = Pt.TextDim, fontSize = 12.sp)
                        else -> FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val sel = welcome.englishVoiceName ?: ""
                            PillButton("Auto (male)", primary = sel.isEmpty()) {
                                WelcomeStore.setEnglishVoice(null); previewNote()
                            }
                            ev.forEach { v ->
                                PillButton(v.label, primary = v.name == sel) {
                                    WelcomeStore.setEnglishVoice(v.name); previewNote()
                                }
                            }
                        }
                    }
                }
                PillButton(if (testing) "■  Stop" else "▶  Hear announcement only", primary = !testing) {
                    if (testing) { WelcomePlayer.stop(); testing = false } else previewNote()
                }
            }
        }

        // One-time setup checklist
        Column(
            Modifier.fillMaxWidth().glass().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("One-time setup", color = Pt.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            SetupRow(
                done = welcome.carAddress != null,
                title = welcome.carName?.let { "Your car: $it" } ?: "Your car: not chosen",
                detail = if (welcome.carAddress != null)
                    "The welcome works only in this car — never in any other car, even with Android Auto."
                else "Choose your GMC Acadia, so the welcome never plays in any other car.",
                fixLabel = if (welcome.carAddress != null) "Change" else "Choose",
                alwaysShowFix = true,
                onFix = {
                    if (!bluetoothOk) {
                        askBluetooth()
                    } else {
                        carChoices = pairedDevices(context)
                    }
                },
            )
            SetupRow(
                done = bluetoothOk,
                title = "Nearby devices (Bluetooth)",
                detail = "So PureTone knows when your phone connects to the car.",
                onFix = { askBluetooth() },
            )
            SetupRow(
                done = locationOk,
                title = "Location (for weather)",
                detail = if (locationOk) "Weather is for where you are."
                else "Optional. Without it, the weather is for Al Jubail.",
                onFix = { locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
            )
            SetupRow(
                done = backgroundOk,
                title = "Battery: Unrestricted",
                detail = "Lets PureTone wake up by itself when you start the car.",
                onFix = { askBackground() },
            )
        }

        // Test
        Column(
            Modifier.fillMaxWidth().glass().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Test", color = Pt.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)

            Text("1 · Hear the dua on the phone", color = Pt.Text, fontSize = 14.sp)
            PillButton(if (testing) "■  Stop" else "▶  Play on phone", primary = !testing) {
                if (testing) {
                    WelcomePlayer.stop()
                    testing = false
                } else {
                    preview()
                }
            }

            Text("2 · Test in the car", color = Pt.Text, fontSize = 14.sp)
            Text(
                "Sitting in the car with Android Auto on? Tap this: the dua plays through the car speakers " +
                    "in about 3 seconds. Not connected yet? Tap it, then connect within 2 minutes.",
                color = Pt.TextDim, fontSize = 12.sp
            )
            PillButton("🚗  Test in car now") {
                val ok = WelcomeService.start(context, test = true)
                WelcomeStore.log(if (ok) "Test started — waiting for Android Auto…" else "Test couldn't start")
                Toast.makeText(
                    context,
                    if (ok) "Waiting for Android Auto… the dua plays when it's connected" else "Couldn't start the test",
                    Toast.LENGTH_LONG
                ).show()
            }

            Text("3 · Test the real start-up", color = Pt.Text, fontSize = 14.sp)
            Text(
                "Tap this, then switch the car off and on (or reconnect the phone). " +
                    "It should play by itself, exactly like a normal trip.",
                color = Pt.TextDim, fontSize = 12.sp
            )
            PillButton("↺  Play at next car start") { WelcomeStore.resetTimer() }

            Spacer(Modifier.height(2.dp))
            StatusLine("Next car start", nextPlayText(timing.nextPlayAt))
            StatusLine("Last played", timing.lastPlayed.takeIf { it > 0 }?.let(::formatWhen) ?: "Never")
            StatusLine("Car last switched off", timing.lastDisconnected.takeIf { it > 0 }?.let(::formatWhen) ?: "—")
        }

        // Activity log
        Column(
            Modifier.fillMaxWidth().glass().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("What happened", color = Pt.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                if (events.isNotEmpty()) {
                    Text(
                        "Clear", color = Pt.TextDim, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { WelcomeStore.clearLog() }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            if (events.isEmpty()) {
                Text(
                    "Nothing yet. After your next drive, check here to see each step: car connected, " +
                        "Android Auto connected, dua played.",
                    color = Pt.TextDim, fontSize = 13.sp
                )
            }
            events.forEach { e ->
                Row {
                    Text(formatWhen(e.time), color = Pt.Teal, fontSize = 12.sp, modifier = Modifier.width(96.dp))
                    Text(e.text, color = Pt.TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                }
            }
        }

        // Info
        Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("How it works", color = Pt.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                "Only in the car you chose. When your phone connects to it, PureTone waits for Android Auto to start, " +
                    "then plays the dua through the car speakers. Any music pauses for a moment and then continues.",
                color = Pt.TextDim, fontSize = 13.sp
            )
            Text(
                "It plays at the start of a trip. After that, it plays again only when the car has been off for more than 3 hours, so short stops stay quiet.",
                color = Pt.TextDim, fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(90.dp))
    }
}

@Composable
private fun SetupRow(
    done: Boolean,
    title: String,
    detail: String,
    fixLabel: String = "Allow",
    alwaysShowFix: Boolean = false,
    onFix: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (done) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = if (done) Pt.Teal else Pt.Pink,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Pt.Text, fontSize = 14.sp)
            Text(detail, color = Pt.TextDim, fontSize = 12.sp)
        }
        if (!done || alwaysShowFix) {
            Spacer(Modifier.width(8.dp))
            PillButton(fixLabel, primary = !done, onClick = onFix)
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row {
        Text(label, color = Pt.TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = Pt.Text, fontSize = 13.sp)
    }
}

private fun formatWhen(time: Long): String =
    SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(time))

private fun nextPlayText(nextPlayAt: Long): String =
    if (nextPlayAt <= System.currentTimeMillis()) "Will play ✓" else "Quiet until ${formatWhen(nextPlayAt)}"

@Composable
private fun PillButton(text: String, primary: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        text,
        color = if (primary) Pt.Bg1 else Pt.Text,
        fontSize = 14.sp,
        fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .clip(shape)
            .then(
                if (primary) Modifier.background(Pt.accent)
                else Modifier.background(Pt.Glass).border(1.dp, Pt.GlassBorder, shape)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    )
}

/** Paired Bluetooth devices (address to name), likely car names first. */
@SuppressLint("MissingPermission")
private fun pairedDevices(context: Context): List<Pair<String, String>> = try {
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    val carWords = listOf("gmc", "acadia", "chevrolet", "mylink", "car", "auto")
    adapter?.bondedDevices.orEmpty()
        .map { it.address to (it.name ?: it.address) }
        .sortedWith(compareBy<Pair<String, String>>({ p -> carWords.none { p.second.lowercase().contains(it) } }, { it.second.lowercase() }))
} catch (e: SecurityException) {
    emptyList()
}

private fun hasBluetoothPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED

private fun isIgnoringBatteryOptimisation(context: Context): Boolean {
    val pm = context.getSystemService(PowerManager::class.java) ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun displayName(context: Context, uri: Uri): String =
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (_: Exception) {
        null
    } ?: "Chosen audio"
