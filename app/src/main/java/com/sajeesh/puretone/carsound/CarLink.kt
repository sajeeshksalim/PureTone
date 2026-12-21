package com.sajeesh.puretone.carsound

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** One audio device the phone is connected to. */
data class Out(val type: Int, val name: String, val address: String)

/** Decides whether the phone is "in the car": Android Auto, or Bluetooth audio to the car. */
object CarLink {
    const val AA_ONLY = 0
    const val MY_CAR = 1
    const val ANY_BT = 2

    /** Bluetooth types that carry music. SCO is calls only, so it never counts as "in the car". */
    private val MUSIC = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* BLE headset */, 27 /* BLE speaker */,
    )
    private val ANY = MUSIC + AudioDeviceInfo.TYPE_BLUETOOTH_SCO

    /** The tests put pretend devices here; the emulator has no Bluetooth. */
    @Volatile var fake: List<Out>? = null

    fun devices(c: Context): List<Out> = fake ?: try {
        c.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type in ANY }
            .map { Out(it.type, it.productName?.toString().orEmpty(), it.address.orEmpty()) }
    } catch (_: Exception) { emptyList() }

    fun same(o: Out, name: String, address: String): Boolean {
        // Some phones hide most of a Bluetooth address from apps, so the name counts too
        val a = address.isNotBlank() && o.address.isNotBlank() && o.address.equals(address, ignoreCase = true)
        val n = name.isNotBlank() && o.name.trim().equals(name.trim(), ignoreCase = true)
        return a || n
    }

    /** The Bluetooth device that makes this count as "in the car", if any. */
    fun music(outs: List<Out>, s: Settings): Out? = outs.filter { it.type in MUSIC }.firstOrNull {
        when (s.btMode) {
            ANY_BT -> true
            MY_CAR -> same(it, s.btCarName, s.btCarAddress)
            else -> false
        }
    }

    /** While Android Auto is on, the car's own Bluetooth is the one connected. Remember it, once. */
    fun learn(outs: List<Out>, s: Settings): Out? =
        if (s.btCarName.isNotBlank()) null else outs.firstOrNull { it.name.isNotBlank() }

    /** Music-capable Bluetooth devices connected now, for choosing the car by hand. */
    fun choices(outs: List<Out>) = outs.filter { it.type in MUSIC && it.name.isNotBlank() }.distinctBy { it.name }
}
