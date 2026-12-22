package com.sajeesh.puretone.carsound

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    val on: Boolean = true,
    val preset: String = Store.PRESETS[0].name,
    val gains: List<Float> = Store.PRESETS[0].gains,
    val balance: Float = 0f,
    val level: Float = 0f,
    /** Also work without the car, to try it with headphones. */
    val everywhere: Boolean = false,
    /** Fallback: one equalizer on the phone's whole output instead of on each music app. */
    val wholePhone: Boolean = false,
    /** When true, PureTone's own songs keep PureTone's equalizer; Car Sound adds only the car tuning. */
    val pureToneOwnEq: Boolean = false,
    val mySound: List<Float>? = null,
    /** Gentle lift for compressed streaming music. */
    val streaming: Boolean = true,
    /** 0..1: lifts quiet detail in four separate bands, so music sounds fuller without getting louder. */
    val richness: Float = Store.PRESETS[0].richness,
    val myRichness: Float = 0f,
    val theme: String = Looks.ALL[0].name,
    /** Auto Tune's correction for this car, one value per CarMath band and side. */
    val tuneL: List<Float>? = null,
    val tuneR: List<Float>? = null,
    val tuneOn: Boolean = false,
    val tuneStrength: Float = 1f,
    val tuneNote: String = "",
    /** Also count as "in the car" over Bluetooth: CarLink.AA_ONLY, MY_CAR or ANY_BT. */
    val btMode: Int = CarLink.MY_CAR,
    /** The car's Bluetooth, learned while Android Auto is on or chosen by hand. */
    val btCarName: String = "",
    val btCarAddress: String = "",
    /** Where the subwoofer was found last time. */
    val subNote: String = "",
    /** Drive Mode: speed, traffic and time of day shape the sound. */
    val drive: Boolean = false,
    val driveStrength: Float = 1f,
) {
    /** The curve that is really applied: sliders plus the streaming lift. */
    val curve: List<Float>
        get() = if (!streaming) gains
        else gains.mapIndexed { i, g -> (g + Store.STREAMING[i]).coerceIn(-EqMath.MAX_GAIN, EqMath.MAX_GAIN) }
}

object Store {
    const val MINE = "My Sound"

    val PRESETS = Presets.ALL

    /** Compressed music is softest at the very top and, less so, at the very bottom. */
    val STREAMING = listOf(1f, 0.5f, 0f, 0f, 0f, 0f, 0.5f, 1f, 1.5f, 2.5f)

    private lateinit var prefs: SharedPreferences
    private val _s = MutableStateFlow(Settings())
    val settings = _s.asStateFlow()

    fun init(c: Context) {
        prefs = c.getSharedPreferences("equalizer", Context.MODE_PRIVATE)
        val d = Settings()
        _s.value = Settings(
            on = prefs.getBoolean("on", d.on),
            preset = prefs.getString("preset", d.preset)!!,
            gains = read("gains") ?: d.gains,
            balance = prefs.getFloat("balance", 0f),
            level = prefs.getFloat("level", 0f),
            everywhere = prefs.getBoolean("everywhere", false),
            wholePhone = prefs.getBoolean("wholePhone", false),
            pureToneOwnEq = prefs.getBoolean("pureToneOwnEq", false),
            mySound = read("mySound"),
            streaming = prefs.getBoolean("streaming", true),
            richness = prefs.getFloat("richness", PRESETS.firstOrNull { it.name == prefs.getString("preset", d.preset) }?.richness ?: 0f),
            myRichness = prefs.getFloat("myRichness", 0f),
            theme = prefs.getString("theme", d.theme)!!,
            tuneL = read("tuneL", CarMath.BANDS.size),
            tuneR = read("tuneR", CarMath.BANDS.size),
            tuneOn = prefs.getBoolean("tuneOn", false),
            tuneStrength = prefs.getFloat("tuneStrength", 1f),
            tuneNote = prefs.getString("tuneNote", "")!!,
            subNote = prefs.getString("subNote", "")!!,
            drive = prefs.getBoolean("drive", false),
            driveStrength = prefs.getFloat("driveStrength", 1f),
            btMode = prefs.getInt("btMode", CarLink.MY_CAR),
            // Start from the car PureTone's welcome already knows, if any
            btCarName = prefs.getString("btCarName", null) ?: com.sajeesh.puretone.welcome.WelcomeStore.state.value.carName.orEmpty(),
            btCarAddress = prefs.getString("btCarAddress", null) ?: com.sajeesh.puretone.welcome.WelcomeStore.state.value.carAddress.orEmpty(),
        )
    }

    private fun read(key: String, n: Int = 10): List<Float>? =
        prefs.getString(key, null)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == n }

    @Synchronized
    fun update(f: (Settings) -> Settings) {
        val n = f(_s.value)
        _s.value = n
        prefs.edit()
            .putBoolean("on", n.on)
            .putString("preset", n.preset)
            .putString("gains", n.gains.joinToString(","))
            .putFloat("balance", n.balance)
            .putFloat("level", n.level)
            .putBoolean("everywhere", n.everywhere)
            .putBoolean("wholePhone", n.wholePhone)
            .putBoolean("pureToneOwnEq", n.pureToneOwnEq)
            .putBoolean("streaming", n.streaming)
            .putFloat("richness", n.richness)
            .putFloat("myRichness", n.myRichness)
            .putString("theme", n.theme)
            .putString("tuneL", n.tuneL?.joinToString(","))
            .putString("tuneR", n.tuneR?.joinToString(","))
            .putBoolean("tuneOn", n.tuneOn)
            .putFloat("tuneStrength", n.tuneStrength)
            .putString("tuneNote", n.tuneNote)
            .putString("subNote", n.subNote)
            .putBoolean("drive", n.drive)
            .putFloat("driveStrength", n.driveStrength)
            .putInt("btMode", n.btMode)
            .putString("btCarName", n.btCarName)
            .putString("btCarAddress", n.btCarAddress)
            .putString("mySound", n.mySound?.joinToString(","))
            .apply()
    }

    fun choose(p: Preset) = update { it.copy(preset = p.name, gains = p.gains, richness = p.richness) }
    fun setBand(i: Int, v: Float) = update {
        it.copy(preset = "Custom", gains = it.gains.toMutableList().also { g -> g[i] = v })
    }
    fun setRichness(v: Float) = update { it.copy(preset = "Custom", richness = v) }
    fun saveMine() = update { it.copy(preset = MINE, mySound = it.gains, myRichness = it.richness) }
}
