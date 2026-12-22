package com.sajeesh.puretone.carsound

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.database.Cursor
import android.media.AudioAttributes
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
        // Drive Mode reads the speed only while it is on and the car is connected
        scope.launch {
            combine(Store.settings, Engine.live) { s, l -> s.on && s.drive && l.car }.distinctUntilChanged().collectLatest { go ->
                if (!go) return@collectLatest
                try { DriveMode.run(this@CarSoundService) { driving = true; foreground() } }
                finally { if (driving) { driving = false; foreground() } }
            }
        }
        // A change of Bluetooth choice can change whether we're in the car
        scope.launch { Store.settings.map { it.btMode to it.btCarName }.distinctUntilChanged().collect { askCar() } }
        scope.launch {
            combine(Store.settings, Engine.live, DriveMode.live) { s, l, d -> listOf(s.on, s.preset, l.active, l.car, d.label) }
                .distinctUntilChanged()
                .collect { getSystemService(NotificationManager::class.java).notify(1, note()) }
        }
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        foreground()
        if (i?.action == TOGGLE) Store.update { it.copy(on = !it.on) }
        askCar()
        return START_STICKY
    }

    private var driving = false

    private fun foreground() {
        val base = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        // Android refuses the location type when the app is closed and location isn't allowed all the time
        if (driving) try { return startForeground(1, note(), base or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) } catch (_: Exception) {}
        if (base != 0) startForeground(1, note(), base) else startForeground(1, note())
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
            .setContentText(listOf(s.preset, DriveMode.live.value.label).filter { it.isNotEmpty() }.joinToString(" · "))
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
