package com.sajeesh.puretone.welcome

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.car.app.connection.CarConnection
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.sajeesh.puretone.R

/**
 * Started when the phone connects to the car over Bluetooth. Waits (up to 2 minutes)
 * for Android Auto to start, then plays the welcome dua once and stops.
 * If Android Auto never starts (e.g. it was just earbuds), it stops quietly.
 */
class WelcomeService : Service() {

    companion object {
        private const val TAG = "PureToneWelcome"
        private const val CHANNEL_ID = "car_welcome"
        private const val NOTIFICATION_ID = 7861
        private const val WAIT_FOR_ANDROID_AUTO_MS = 2 * 60 * 1000L
        /** Give Android Auto a moment to take over the car speakers. */
        private const val SETTLE_DELAY_MS = 3_000L
        private const val MAX_PLAY_MS = 4 * 60_000L // room for the full airline-style travel dua

        private const val EXTRA_ADDRESS = "device_address"
        private const val EXTRA_TEST = "test"

        /**
         * [test] = started from the Test button: plays even if it already played in this slot and
         * doesn't count as a trip. Returns false if Android refused to start it.
         */
        fun start(context: Context, deviceAddress: String? = null, test: Boolean = false): Boolean =
            try {
                val intent = Intent(context, WelcomeService::class.java)
                    .putExtra(EXTRA_ADDRESS, deviceAddress)
                    .putExtra(EXTRA_TEST, test)
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                // Usually: battery optimisation is still on for PureTone.
                Log.w(TAG, "Could not start welcome service", e)
                false
            }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var carType: LiveData<Int>? = null
    private var started = false
    private var triggered = false
    private var deviceAddress: String? = null
    private var test = false

    private val carObserver = Observer<Int> { type ->
        if (type == CarConnection.CONNECTION_TYPE_PROJECTION && !triggered) {
            triggered = true
            WelcomeStore.log("Android Auto connected")
            handler.removeCallbacksAndMessages(null)
            handler.postDelayed({ playWelcome() }, SETTLE_DELAY_MS)
            handler.postDelayed({ stopSelf() }, SETTLE_DELAY_MS + MAX_PLAY_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        WelcomeStore.init(this)
        Weather.prefetch(this) // ready long before the dua ends
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Car welcome", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle("PureTone")
            .setContentText("Waiting for Android Auto…")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .build()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_ADDRESS)?.let { deviceAddress = it }
        if (intent?.getBooleanExtra(EXTRA_TEST, false) == true) test = true
        if (!started) {
            started = true
            val live = CarConnection(this).type
            carType = live
            live.observeForever(carObserver)
            handler.postDelayed({
                WelcomeStore.log("Android Auto didn't open within 2 minutes — stopped waiting")
                stopSelf()
            }, WAIT_FOR_ANDROID_AUTO_MS)
        }
        return START_NOT_STICKY
    }

    private fun playWelcome() {
        if (!test && (!WelcomeStore.state.value.enabled || !WelcomeStore.idleLongEnough() ||
                !WelcomeStore.isMyCar(deviceAddress))
        ) {
            stopSelf()
            return
        }
        if (!test) WelcomeStore.markPlayed(deviceAddress)
        WelcomeStore.log(if (test) "Test: playing the dua in the car" else "Playing the dua")
        WelcomePlayer.play(this) { error ->
            WelcomeStore.log(error?.let { "Problem: $it" } ?: "Dua finished ✓")
            stopSelf()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        carType?.removeObserver(carObserver)
        WelcomePlayer.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
