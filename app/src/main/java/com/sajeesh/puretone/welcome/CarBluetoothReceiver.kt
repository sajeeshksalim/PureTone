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
        val connected = intent.action == BluetoothDevice.ACTION_ACL_CONNECTED
        if (!connected && intent.action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
        if (!WelcomeStore.state.value.enabled) return

        if (device != null && !couldBeCar(device)) {
            if (connected) WelcomeStore.log("Ignored a Bluetooth device that isn't a car (earbuds, watch…)")
            return
        }
        val address = device?.let { addressOf(it) }

        if (!connected) {
            if (WelcomeStore.markDisconnected(address)) WelcomeStore.log("Car switched off (Bluetooth disconnected)")
            return
        }
        if (!WelcomeStore.idleLongEnough()) {
            WelcomeStore.log("Car connected — it was off less than 5 hours, so staying quiet")
            return
        }
        WelcomeStore.log("Car connected — waiting for Android Auto…")
        if (!WelcomeService.start(context, address)) {
            WelcomeStore.log("Couldn't start in the background — set PureTone's Battery to Unrestricted")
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
