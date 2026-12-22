package com.sajeesh.puretone.carsound

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings as Sys
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Drive Mode's switch, permissions, strength, live state and the pretend drive. */
@Composable
fun DriveCard(s: Settings, live: Live) {
    val d by DriveMode.live.collectAsStateWithLifecycle()
    val look = Looks.now
    Card("Drive Mode") {
        Toggle(
            "Sound follows your drive", "Full on the highway, relaxed in traffic, softer at night. Works in every music app shown above.",
            s.drive,
        ) { v -> if (!v) DriveMode.stopDemo(); Store.update { it.copy(drive = v) } }
        if (!s.drive) return@Card
        LocationSteps()
        HorizontalDivider(color = look.line)
        val title = when { !s.on -> "Turn the equalizer on first"; d.running -> d.label; else -> "Starts with the car" }
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (d.running) look.accent else look.ink)
        val detail = d.problem ?: d.speed?.let { "$it km/h" }
            ?: if (d.demo && live.apps.isEmpty()) "Play a song in any music app to hear it" else null
        if (detail != null) Text(detail, fontSize = 14.sp, color = look.dim)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Gentle" to .6f, "Normal" to 1f, "Strong" to 1.5f).forEach { (t, v) ->
                FilterChip(s.driveStrength == v, { Store.update { it.copy(driveStrength = v) } }, { Text(t) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Play a song, then hear a pretend drive in 45 seconds.",
                Modifier.weight(1f), fontSize = 13.sp, lineHeight = 18.sp, color = look.dim,
            )
            Spacer(Modifier.width(12.dp))
            Button(onClick = { if (d.demo) DriveMode.stopDemo() else DriveMode.startDemo() }, enabled = s.on) {
                Text(if (d.demo) "Stop the drive" else "Try a drive")
            }
        }
        Text(
            "Music plays slightly quieter overall, to leave room for the highway bass. Turn off the car's own speed-based volume.",
            fontSize = 13.sp, lineHeight = 18.sp, color = look.dim,
        )
    }
}

/** Android gives "all the time" only in a second step, after the first is allowed. */
@Composable
private fun LocationSteps() {
    val c = LocalContext.current
    var fine by remember { mutableStateOf(DriveMode.precise(c)) }
    var always by remember { mutableStateOf(DriveMode.always(c)) }
    fun look() { fine = DriveMode.precise(c); always = DriveMode.always(c) }
    LifecycleResumeEffect(Unit) { look(); onPauseOrDispose { } }
    /** After two refusals Android stops asking, and only its settings page is left. */
    fun after(p: String, ok: Boolean) {
        look()
        if (!ok && (c as? Activity)?.shouldShowRequestPermissionRationale(p) == false)
            c.startActivity(Intent(Sys.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName)))
    }
    val askFine = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        after(Manifest.permission.ACCESS_FINE_LOCATION, it[Manifest.permission.ACCESS_FINE_LOCATION] == true)
    }
    val askAlways = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        after(Manifest.permission.ACCESS_BACKGROUND_LOCATION, it)
    }
    if (!fine) Step("Your speed, from GPS", "Choose Precise. It is used at once and never stored.") {
        askFine.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    } else if (!always) Step("Work with the app closed", "Choose \"Allow all the time\". It only reads the speed in the car.") {
        askAlways.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }
}
