package com.sajeesh.puretone.carsound

/**
 * Speed Sound: road and wind noise rise with speed and cover voices and fine detail first.
 * Like the noise-sensing systems in luxury cars, this lifts voices, deep bass and quiet detail
 * a little more the faster you drive, using the phone's GPS speed.
 */
object SpeedSound {
    const val OFF = 0
    const val LOW = 1
    const val MEDIUM = 2
    const val HIGH = 3
    val NAMES = listOf("Off", "Low", "Medium", "High")

    private const val FROM = 30f     // km/h: below this there is nothing to fight
    private const val FULL = 120f    // km/h: full effect from here on

    //                    31  62  125 250 500  1k  2k  4k  8k  16k
    private val SHAPE = listOf(2f, 2f, 1f, 0f, 0f, .5f, 2.5f, 3f, 2f, 1f)

    fun strength(mode: Int) = when (mode) { LOW -> .5f; MEDIUM -> .8f; HIGH -> 1.1f; else -> 0f }

    /** 0..1: how much road noise there is to fight at this speed. */
    fun amount(kmh: Float?, mode: Int): Float =
        if (kmh == null) 0f else ((kmh - FROM) / (FULL - FROM)).coerceIn(0f, 1f) * strength(mode)

    /** The settings with the lift for this much road noise added. */
    fun apply(s: Settings, a: Float): Settings = if (a <= 0f) s else s.copy(
        gains = s.gains.mapIndexed { i, g -> (g + SHAPE[i] * a).coerceIn(-EqMath.MAX_GAIN, EqMath.MAX_GAIN) },
        richness = (s.richness + .35f * a).coerceAtMost(1f),
        level = s.level + 3f * a,
    )

    /** Voice lift in dB at 2 to 4 kHz, for showing on the screen. */
    fun voiceLift(a: Float) = 2.75f * a
}
