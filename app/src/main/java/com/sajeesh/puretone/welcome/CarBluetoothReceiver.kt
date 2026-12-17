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
 * hasn't played it yet in this slot (day / evening from 5:30 PM), WelcomeService waits for
 * Android Auto and plays the dua.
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

        val address = device?.let { addressOf(it) }
        val st = WelcomeStore.state.value

        // Only ever in the chosen car (the Acadia), never in any other car or device.
        if (st.carAddress == null) {
            if (connected && device != null && couldBeCar(device)) {
                WelcomeStore.log("A car connected, but no car is chosen yet — open Car tab → Your car")
            }
            return
        }
        if (!WelcomeStore.isMyCar(address)) {
            if (connected && device != null && couldBeCar(device)) {
                WelcomeStore.log("Connected to a different car/device — staying quiet (only ${st.carName ?: "your car"})")
            }
            return
        }

        if (!connected) {
            if (WelcomeStore.markDisconnected(address)) WelcomeStore.log("${st.carName ?: "Car"} switched off (Bluetooth disconnected)")
            return
        }
        if (!WelcomeStore.idleLongEnough()) {
            WelcomeStore.log("${st.carName ?: "Car"} connected — already played ${WelcomeStore.slotName()}, so staying quiet")
            return
        }
        WelcomeStore.log("${st.carName ?: "Car"} connected — waiting for Android Auto…")
        if (!WelcomeService.start(context, address)) {
            WelcomeStore.log("Couldn't start in the background — set PureTone's Battery to Unrestricted")
        }
    }

    @SuppressLint("MissingPermission")
    private fun addressOf(device: BluetoothDevice): String? =
        try { device.address } catch (e: SecurityException) { null }

    /** Skip devices that are clearly not a car: earbuds, watches, speakers, laptops… */
    @SuppressLint("MissingPermission")
    internal fun couldBeCar(device: BluetoothDevice): Boolean {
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
