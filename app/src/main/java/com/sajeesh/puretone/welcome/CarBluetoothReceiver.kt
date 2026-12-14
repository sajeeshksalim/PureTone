package com.sajeesh.puretone.welcome

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat

/**
 * Wakes PureTone when a Bluetooth device connects. If it could be a car and the car
 * has been off for 5+ hours, WelcomeService waits for Android Auto and plays the dua.
 * Disconnects are recorded as the car's "engine off" time.
 */
class CarBluetoothReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        WelcomeStore.init(context)
        val device = IntentCompat.getParcelableExtra(
            intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java
        )
        if (device != null && !couldBeCar(device)) return
        val address = device?.let { addressOf(it) }

        when (intent.action) {
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> WelcomeStore.markDisconnected(address)
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                if (!WelcomeStore.state.value.enabled || !WelcomeStore.idleLongEnough()) return
                WelcomeService.start(context, address)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun addressOf(device: BluetoothDevice): String? =
        try { device.address } catch (e: SecurityException) { null }

    /** Skip devices that are clearly not a car: earbuds, watches, speakers, laptops… */
    @SuppressLint("MissingPermission")
    private fun couldBeCar(device: BluetoothDevice): Boolean {
        val cls = try {
            device.bluetoothClass
        } catch (e: SecurityException) {
            null
        } ?: return true
        if (cls.majorDeviceClass in NOT_CAR_MAJOR) return false
        if (cls.deviceClass in NOT_CAR_DEVICE) return false
        return true
    }

    private companion object {
        val NOT_CAR_MAJOR = setOf(
            BluetoothClass.Device.Major.COMPUTER,
            BluetoothClass.Device.Major.PHONE,
            BluetoothClass.Device.Major.WEARABLE,
            BluetoothClass.Device.Major.HEALTH,
            BluetoothClass.Device.Major.PERIPHERAL,
            BluetoothClass.Device.Major.IMAGING,
            BluetoothClass.Device.Major.TOY,
        )
        val NOT_CAR_DEVICE = setOf(
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        )
    }
}
