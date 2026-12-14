package com.sajeesh.puretone.ui

import android.Manifest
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.sajeesh.puretone.welcome.WelcomePlayer
import com.sajeesh.puretone.welcome.WelcomeStore

@Composable
fun CarScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val welcome by WelcomeStore.state.collectAsState()

    var bluetoothOk by remember { mutableStateOf(hasBluetoothPermission(context)) }
    var backgroundOk by remember { mutableStateOf(isIgnoringBatteryOptimisation(context)) }
    var testing by remember { mutableStateOf(false) }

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
                welcome.audioName?.let { "Your recording: $it" }
                    ?: "Phone's Arabic voice (choose a recitation file for a nicer sound)",
                color = Pt.TextDim, fontSize = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Choose audio file", primary = welcome.audioUri == null) {
                    pickLauncher.launch(arrayOf("audio/*"))
                }
                if (welcome.audioUri != null) {
                    PillButton("Use phone voice") { WelcomeStore.setAudio(null, null) }
                }
            }
            PillButton(if (testing) "Stop" else "▶  Play now (test)", primary = !testing) {
                if (testing) {
                    WelcomePlayer.stop()
                    testing = false
                } else {
                    testing = true
                    WelcomePlayer.play(context) { error ->
                        testing = false
                        if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                    }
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
                done = bluetoothOk,
                title = "Nearby devices (Bluetooth)",
                detail = "So PureTone knows when your phone connects to the car.",
                onFix = { askBluetooth() },
            )
            SetupRow(
                done = backgroundOk,
                title = "Battery: Unrestricted",
                detail = "Lets PureTone wake up by itself when you start the car.",
                onFix = { askBackground() },
            )
        }

        // Info
        Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("How it works", color = Pt.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                "When your phone connects to the Acadia, PureTone waits for Android Auto to start, " +
                    "then plays the dua through the car speakers. Any music pauses for a moment and then continues.",
                color = Pt.TextDim, fontSize = 13.sp
            )
            Text(
                "It plays at the start of a trip. After that, it plays again only when the car has been off for more than 5 hours, so short stops stay quiet.",
                color = Pt.TextDim, fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(90.dp))
    }
}

@Composable
private fun SetupRow(done: Boolean, title: String, detail: String, onFix: () -> Unit) {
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
        if (!done) {
            Spacer(Modifier.width(8.dp))
            PillButton("Allow", primary = true, onClick = onFix)
        }
    }
}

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
