package com.sajeesh.puretone.carsound

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime

data class DriveLive(
    val running: Boolean = false,
    val label: String = "",
    val speed: Int? = null,
    /** What is wrong, in plain words, when the speed can't be read. */
    val problem: String? = null,
    val shape: List<Float> = List(10) { 0f },
    val demo: Boolean = false,
)

/**
 * Lets the drive shape the sound, in every music app Car Sound is attached to. The speed is read from
 * the phone's GPS only while the car is connected, used at once and never stored.
 */
object DriveMode {
    private val _live = MutableStateFlow(DriveLive())
    val live = _live.asStateFlow()

    private val mind = DriveMind()                 // outlives a short stop, so a long drive stays a long drive
    private val glide = Glide()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var demo: Job? = null

    /** The tests hurry the clock and fix the time of day. */
    @Volatile var pace = 1f
    @Volatile var minute: () -> Int = { LocalTime.now().run { hour * 60 + this.minute } }

    fun precise(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun always(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    private class Speedometer(private val lm: LocationManager) : LocationListener {
        private var prev: Location? = null
        private var kmh = 0f
        private var at = 0L
        override fun onLocationChanged(l: Location) {
            val p = prev
            val s = when {
                l.hasSpeed() -> l.speed
                p != null -> {
                    val sec = (l.elapsedRealtimeNanos - p.elapsedRealtimeNanos) / 1e9f
                    if (sec > .5f) p.distanceTo(l) / sec else null
                }
                else -> null
            }
            prev = l
            if (s != null && s < 90f) { kmh = s * 3.6f; at = SystemClock.elapsedRealtime() }
        }
        // Older Android versions call these and crash if they are missing
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
        @Deprecated("Needed below Android 11") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}

        fun read(): Float? = kmh.takeIf { at > 0 && SystemClock.elapsedRealtime() - at < 10_000 }

        @SuppressLint("MissingPermission")
        fun start(c: Context): Boolean = try {
            if (Build.VERSION.SDK_INT >= 31 && lm.hasProvider(LocationManager.FUSED_PROVIDER)) lm.requestLocationUpdates(
                LocationManager.FUSED_PROVIDER,
                LocationRequest.Builder(1000).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build(),
                c.mainExecutor, this,
            ) else lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
            true
        } catch (x: Exception) { Log.w("CarSound", "no location", x); false }
    }

    /** Runs until cancelled. [allowed] is called once the location may be used, before it is. */
    suspend fun run(c: Context, allowed: () -> Unit) {
        val lm = c.getSystemService(LocationManager::class.java)
        var meter: Speedometer? = null
        var last = SystemClock.elapsedRealtime()
        var clock = last
        try {
            while (true) {
                val ok = precise(c)
                if (ok && meter == null) { allowed(); meter = Speedometer(lm).takeIf { it.start(c) } }
                val now = SystemClock.elapsedRealtime()
                val dt = ((now - last) * pace).toLong()
                last = now; clock += dt
                val v = meter?.read()
                val mood = mind.tick(clock, v, minute())
                if (demo?.isActive != true) {
                    val strength = Store.settings.value.driveStrength
                    val g = glide.step(DriveMath.shape(mood, strength), dt / 1000f)
                    Engine.setDrive(g, DriveMath.reserve(strength))
                    _live.value = DriveLive(true, mood.label, v?.toInt(), when {
                        !ok -> "Allow location so it can follow your speed"
                        !lm.isLocationEnabled -> "Turn on Location in the phone's quick settings"
                        v == null -> "Waiting for GPS"
                        else -> null
                    }, g.toList())
                }
                delay(1000)
            }
        } finally {
            meter?.let { lm.removeUpdates(it) }
            glide.now.fill(0f)
            if (demo?.isActive != true) { Engine.setDrive(null, 0f); _live.value = DriveLive() }
        }
    }

    /** A pretend drive in under a minute, on whatever is playing, without leaving the sofa. */
    private val STEPS = listOf(
        "1 of 5: City driving" to Mood(),
        "2 of 5: Slow traffic" to Mood(traffic = 1f),
        "3 of 5: Open highway" to Mood(highway = 1f),
        "4 of 5: Highway at night" to Mood(highway = 1f, night = 1f),
        "5 of 5: Highway after two hours" to Mood(highway = 1f, long = 1f),
    )

    fun startDemo() {
        if (demo?.isActive == true) return
        demo = scope.launch {
            val g = Glide()
            try {
                Engine.setDemo(true)
                for ((name, mood) in STEPS) repeat(36) {
                    val strength = Store.settings.value.driveStrength
                    val x = g.step(DriveMath.shape(mood, strength), .25f, 1f)
                    Engine.setDrive(x, DriveMath.reserve(strength))
                    _live.value = DriveLive(true, name, shape = x.toList(), demo = true)
                    delay(250)
                }
            } finally {
                Engine.setDrive(null, 0f)
                Engine.setDemo(false)
                _live.value = DriveLive()          // a real drive fills this in again within a second
            }
        }
    }
    fun stopDemo() { demo?.cancel() }
}
