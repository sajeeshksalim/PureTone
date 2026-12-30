package com.sajeesh.puretone.carsound

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.database.Cursor
import android.media.AudioAttributes
import android.annotation.SuppressLint
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.util.Log
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.sajeesh.puretone.MainActivity
import com.sajeesh.puretone.R
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Sits quietly in the background. It does nothing until Android Auto reports a connection, then the
 * equalizer goes on; when the car disconnects it goes off again.
 */
class CarSoundService : Service() {
    companion object {
        const val TOGGLE = "com.sajeesh.puretone.carsound.TOGGLE"
        private const val CAR_UPDATED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"
        private val CAR_URI: Uri = Uri.parse("content://androidx.car.app.connection")
        private const val PROJECTION = 2   // Android Auto from the phone
        private const val CHANNEL = "car_sound"

        fun start(c: Context): Boolean = try {
            ContextCompat.startForegroundService(c, Intent(c, CarSoundService::class.java)); true
        } catch (_: Exception) { false }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val scanThread = HandlerThread("scan").apply { start() }
    private val scanner by lazy { Handler(scanThread.looper) }
    private val scan = Runnable { Engine.scanned(SessionScan.run(this)) }

    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(c: MutableList<AudioPlaybackConfiguration>?) {
            report(c)
            rescan()
        }
    }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = askCar()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = askCar()
    }
    private val events = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == CAR_UPDATED) askCar() else SessionReceiver.handle(i)
        }
    }

    private fun report(c: List<AudioPlaybackConfiguration>?) =
        Engine.setPlaying(c.orEmpty().any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA })

    private fun rescan() {
        scanner.removeCallbacks(scan)
        scanner.postDelayed(scan, 300)
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Car Sound status", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
        ContextCompat.registerReceiver(this, events, IntentFilter().apply {
            addAction(CAR_UPDATED)
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }, ContextCompat.RECEIVER_EXPORTED)
        getSystemService(AudioManager::class.java).registerAudioPlaybackCallback(playback, null)
        // Bluetooth connecting or disconnecting changes whether we're in the car
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(devices, null)
        report(getSystemService(AudioManager::class.java).activePlaybackConfigurations)
        Engine.setRunning(true)
        askCar()
        rescan()
        // Don't depend on the connection signal alone: it can come late, or not at all, on a busy phone.
        scope.launch {
            Engine.live.map { it.playing || it.car }.distinctUntilChanged().collectLatest { busy ->
                while (busy) { askCar(); delay(5000) }
            }
        }
        scope.launch { Store.settings.collect { Engine.settingsChanged() } }
        scope.launch {
            combine(Engine.live.map { it.car }, Store.settings.map { it.speedMode }) { a, b -> a to b }
                .distinctUntilChanged().collect { updateGps() }
        }
        // No fix for a while (tunnel, car park): stop lifting until GPS is back
        scope.launch {
            while (true) {
                delay(5000)
                if (gps && android.os.SystemClock.elapsedRealtime() - lastFix > 10000) Engine.setSpeed(null)
            }
        }
        // A change of Bluetooth choice can change whether we're in the car
        scope.launch { Store.settings.map { it.btMode to it.btCarName }.distinctUntilChanged().collect { askCar() } }
        scope.launch {
            combine(Store.settings, Engine.live) { s, l -> Triple(s.on, s.preset, l.active to l.car) }
                .distinctUntilChanged()
                .collect { getSystemService(NotificationManager::class.java).notify(1, note()) }
        }
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        foreground(false)
        if (i?.action == TOGGLE) Store.update { it.copy(on = !it.on) }
        askCar()
        return START_STICKY
    }

    private var gps = false
    private val located = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            Engine.setSpeed(if (l.hasSpeed()) l.speed * 3.6f else null)
            lastFix = android.os.SystemClock.elapsedRealtime()
        }
        override fun onProviderDisabled(provider: String) { Engine.setSpeed(null) }
        override fun onProviderEnabled(provider: String) {}
        @Deprecated("Old Android only") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
    }
    private var lastFix = 0L

    /** Location joins the service's types only while GPS speed is wanted; Android refuses it otherwise. */
    private fun foreground(location: Boolean) {
        if (Build.VERSION.SDK_INT < 34) { startForeground(1, note()); return }
        val base = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        try {
            startForeground(1, note(), if (location) base or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else base)
        } catch (_: Exception) {
            startForeground(1, note(), base)
            throw SecurityException("location not allowed now")
        }
    }

    /** GPS runs only in the car with Speed Sound on, once a second. */
    private fun updateGps() {
        val want = Engine.live.value.car && Store.settings.value.speedMode != SpeedSound.OFF && SpeedPermission.granted(this)
        if (want == gps) return
        val lm = getSystemService(LocationManager::class.java)
        try {
            if (want) {
                foreground(true)
                @SuppressLint("MissingPermission")
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, located, mainLooper)
                gps = true
            } else {
                lm.removeUpdates(located)
                gps = false
                Engine.setSpeed(null)
                foreground(false)
            }
        } catch (x: Exception) {
            Log.w("CarSound", "GPS not available: ${x.message}")
            gps = false
        }
    }

    private fun askCar() {
        scope.launch {
            val type = withContext(Dispatchers.IO) {
                try {
                    contentResolver.query(CAR_URI, arrayOf("CarConnectionState"), null, null, null)
                        ?.use { c: Cursor ->
                            val col = c.getColumnIndex("CarConnectionState")
                            if (col >= 0 && c.moveToNext()) c.getInt(col) else 0
                        } ?: 0
                } catch (_: Exception) { 0 }
            }
            val aa = type == PROJECTION
            val outs = CarLink.devices(this@CarSoundService)
            if (aa) CarLink.learn(outs, Store.settings.value)?.let { o ->
                Store.update { it.copy(btCarName = o.name, btCarAddress = o.address) }
            }
            val bt = CarLink.music(outs, Store.settings.value)
            Engine.setCar(aa || bt != null, if (aa) "Android Auto" else bt?.name ?: "")
        }
    }

    private fun note(): Notification {
        val s = Store.settings.value
        val l = Engine.live.value
        val title = when {
            !s.on -> "Car Sound is off"
            l.active && l.car -> "Car Sound on in the car"
            l.active -> "Car Sound on"
            else -> "Waiting for the car"
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra(MainActivity.OPEN, MainActivity.CAR_SOUND), PendingIntent.FLAG_IMMUTABLE
        )
        val toggle = PendingIntent.getService(
            this, 1, Intent(this, CarSoundService::class.java).setAction(TOGGLE), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.cs_stat)
            .setContentTitle(title)
            .setContentText(s.preset)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .addAction(0, if (s.on) "Turn off" else "Turn on", toggle)
            .build()
    }

    override fun onDestroy() {
        unregisterReceiver(events)
        getSystemService(AudioManager::class.java).unregisterAudioPlaybackCallback(playback)
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(devices)
        Engine.setRunning(false)
        scanThread.quitSafely()
        if (gps) getSystemService(LocationManager::class.java).removeUpdates(located)
        scope.cancel()
        super.onDestroy()
    }
}

/** Starts the waiting service after the phone restarts or the app is updated. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) CarSoundService.start(c)
    }
}

/** Music apps announce "I'm playing on session N" — that's where the equalizer attaches. */
class SessionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = handle(i)

    companion object {
        fun handle(i: Intent) {
            val id = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
            when (i.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION ->
                    Engine.open(id, i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: "Music app")
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> Engine.close(id)
            }
        }
    }
}
