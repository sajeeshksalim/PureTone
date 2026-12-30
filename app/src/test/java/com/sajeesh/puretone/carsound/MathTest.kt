package com.sajeesh.puretone.carsound

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class MathTest {
    @Test fun curvePassesThroughEverySlider() {
        for (p in Store.PRESETS) for (i in 0..9)
            assertEquals(p.gains[i], EqMath.gainAt(EqMath.FREQS[i], p.gains), 0.02f)
    }

    @Test fun curveNeverOvershoots() {
        val g = listOf(12f, -12f, 12f, 12f, 0f, 0f, -12f, 5f, 5f, 12f)
        for (f in 20..20000 step 7) assertTrue(EqMath.gainAt(f.toFloat(), g) in -12.01f..12.01f)
        for (x in EqMath.fineGains(g)) assertTrue(x in -12.01f..12.01f)
    }

    @Test fun edgesRise() {
        for (i in 1 until EqMath.BANDS) assertTrue(EqMath.edge(i) > EqMath.edge(i - 1))
        assertEquals(20000f, EqMath.edge(EqMath.BANDS - 1), 5f)
    }

    @Test fun balanceOnlyTurnsDown() {
        assertEquals(0f to 0f, EqMath.balance(0f))
        assertEquals(-60f, EqMath.balance(1f).first, 0.1f); assertEquals(0f, EqMath.balance(1f).second, 0f)
        assertEquals(0f, EqMath.balance(-1f).first, 0f); assertEquals(-60f, EqMath.balance(-1f).second, 0.1f)
        assertEquals(-6.02f, EqMath.balance(0.5f).first, 0.05f)
    }

    @Test fun headroomNeverBoosts() {
        for (p in Store.PRESETS) assertTrue(EqMath.headroom(p.gains) <= 0f)
        assertEquals(-5f, EqMath.headroom(Store.PRESETS[1].gains), 0f)
    }

    @Test fun streamingLiftIsGentleAndOptional() {
        val s = Settings(gains = List(10) { 0f })
        assertEquals(2.5f, s.curve[9], 0f); assertEquals(0f, s.curve[5], 0f)
        assertEquals(s.gains, s.copy(streaming = false).curve)
        assertEquals(12f, Settings(gains = List(10) { 12f }).curve.max(), 0f)
    }

    @Test fun checkTuneIsLoudButNeverClips() {
        val p = CarCheck.tune()
        val peak = p.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("peak $peak", peak in 8000..26000)
    }

    @Test fun everyProfileIsSane() {
        assertEquals(Presets.ALL.size, Presets.ALL.map { it.name }.toSet().size)
        for (p in Presets.ALL) {
            assertEquals(p.name, 10, p.gains.size)
            assertTrue(p.name, p.richness in 0f..1f && p.gains.all { it in -12f..12f })
        }
        assertEquals("Flat", Presets.ALL.last().name)
        assertEquals("PureTone Green", Looks.ALL[0].name)
    }

    @Test fun richnessLeavesNormalLevelAlone() {
        for (b in 0..3) {
            assertEquals(1f to 0f, EqMath.richness(b, 0f))
            val (ratio, makeup) = EqMath.richness(b, 1f)
            assertTrue(ratio in 1.3f..1.7f && makeup in 4f..9f)
            assertEquals(-16f, -36f + 20f / ratio + makeup, 0.01f)
        }
    }

    @Test fun everyThemeIsReadable() {
        fun lum(c: Color) = c.luminance() + 0.05f
        fun contrast(a: Color, b: Color) = maxOf(lum(a), lum(b)) / minOf(lum(a), lum(b))
        for (k in Looks.ALL) for (bg in listOf(k.top, k.bottom)) {
            val panel = k.panel.compositeOver(bg)
            for (on in listOf(bg, panel)) for (text in listOf(k.ink, k.dim, k.accent))
                assertTrue("${k.name}: ${contrast(text, on)}", contrast(text, on) >= 4.5f)
            assertTrue(k.name, contrast(k.onAccent, k.accent) >= 4.5f)
        }
    }

    @Test fun knowsTheCarByItsBluetooth() {
        val car = Out(8, "GMC Acadia", "AA:BB:CC:DD:EE:FF"); val buds = Out(8, "Galaxy Buds3 Pro", "11:22:33:44:55:66")
        val calls = Out(7, "GMC Acadia", "AA:BB:CC:DD:EE:FF")
        val mine = Settings(btMode = CarLink.MY_CAR, btCarName = "GMC Acadia", btCarAddress = "AA:BB:CC:DD:EE:FF")
        assertEquals(car, CarLink.music(listOf(buds, car), mine))
        assertNull(CarLink.music(listOf(buds), mine))
        assertNull(CarLink.music(listOf(calls), mine))                       // a phone call alone isn't music
        assertNull(CarLink.music(listOf(car), mine.copy(btMode = CarLink.AA_ONLY)))
        assertEquals(buds, CarLink.music(listOf(buds), mine.copy(btMode = CarLink.ANY_BT)))
        // A hidden address still matches by name
        assertEquals(car.copy(address = ""), CarLink.music(listOf(car.copy(address = "")), mine))
        assertEquals(calls, CarLink.learn(listOf(calls), Settings(btCarName = "")))
        assertNull(CarLink.learn(listOf(buds), mine))                        // never overwrites a known car
    }

    @Test fun speedSoundGrowsWithSpeed() {
        assertEquals(0f, SpeedSound.amount(25f, SpeedSound.HIGH), 0f)
        assertEquals(0f, SpeedSound.amount(null, SpeedSound.HIGH), 0f)
        assertEquals(0f, SpeedSound.amount(140f, SpeedSound.OFF), 0f)
        assertEquals(.4f, SpeedSound.amount(120f, SpeedSound.LOW) * 2 - .6f, .01f)
        assertTrue(SpeedSound.amount(80f, SpeedSound.MEDIUM) < SpeedSound.amount(120f, SpeedSound.MEDIUM))
        val s = SpeedSound.apply(Settings(gains = List(10) { 11f }, richness = .9f), 1.1f)
        assertTrue(s.gains.all { it <= 12f } && s.richness <= 1f)
        assertEquals(3.3f, s.level, .01f)
    }

    @Test fun findsOnlyMusicSessions() {
        fun l(uid: Int, st: String, u: String, id: Int) =
            "  AudioPlaybackConfiguration piid:15 deviceIds:[3] type:android.media.AudioTrack u/pid:$uid/99 state:$st " +
                "attr:AudioAttributes: usage=$u content=CONTENT_TYPE_MUSIC flags=0x800 tags= bundle=null sessionId:$id mutedState:none\n"
        val d = l(10200, "started", "USAGE_MEDIA", 81) + l(10201, "started", "USAGE_ASSISTANCE_NAVIGATION_GUIDANCE", 89) +
            l(10202, "idle", "USAGE_MEDIA", 97) + l(10203, "paused", "USAGE_MEDIA", 105)
        assertEquals(mapOf(81 to 10200, 105 to 10203), SessionScan.parse(d))
    }
}
