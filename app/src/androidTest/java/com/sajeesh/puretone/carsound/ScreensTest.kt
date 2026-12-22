package com.sajeesh.puretone.carsound

import android.content.Intent
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Walks through the app by tapping what a person would tap, and photographs each screen and theme. */
@RunWith(AndroidJUnit4::class)
class ScreensTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ui = ins.uiAutomation
    private val c = ins.targetContext

    /** Compose doesn't answer the system's search-by-text, so walk the tree. */
    private fun find(n: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (n.text?.toString() == text || n.contentDescription?.toString() == text) return n
        for (i in 0 until n.childCount) n.getChild(i)?.let { find(it, text) }?.let { return it }
        return null
    }

    private fun tap(text: String) {
        val end = System.currentTimeMillis() + 20000
        var misses = 0
        while (System.currentTimeMillis() < end) {
            if (android.os.Build.VERSION.SDK_INT >= 34) ui.clearCache()
            var n = ui.rootInActiveWindow?.let { find(it, text) }
            while (n != null && !n.isClickable) n = n.parent
            if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { Thread.sleep(900); return }
            Thread.sleep(200)
            // Not on the screen: scroll on, the way a person would
            if (++misses % 6 == 0) ui.executeShellCommand("input swipe 1040 1700 1040 1000 300").close()
        }
        shot("failed")
        fun dump(n: AccessibilityNodeInfo, d: Int) {
            android.util.Log.i("EQTEST", " ".repeat(d) + "${n.text} | ${n.contentDescription} | click=${n.isClickable}")
            for (i in 0 until n.childCount) n.getChild(i)?.let { dump(it, d + 1) }
        }
        ui.rootInActiveWindow?.let { dump(it, 0) }
        fail("Could not find '$text'")
    }

    private fun shot(name: String) {
        val f = File(c.getExternalFilesDir(null), "$name.png")
        f.outputStream().use { ui.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Records in the simulated car whatever Auto Tune is really playing, including the tuning it is checking. */
    private class FakeMic : Mic {
        override fun open() {}
        override fun close() {}
        override suspend fun listen(seconds: Float): FloatArray {
            kotlinx.coroutines.delay((seconds * 1000).toLong())
            val p = AutoTune.playing
            if (p?.first == AutoTune.Play.BASS) {
                // The simulated subwoofer sits behind the right-hand cargo panel
                val near = when ((AutoTune.stage.value as? Stage.Finding)?.measuring) {
                    AutoTune.SPOTS[1] -> .2f; AutoTune.SPOTS[2] -> .1f; AutoTune.SPOTS[0] -> .07f; else -> .04f
                }
                val b = CarMath.bass()
                val r = kotlin.random.Random(System.nanoTime())
                return FloatArray(CarMath.BASS_WINDOW) { b[it] * near + (r.nextFloat() - .5f) * .002f }
            }
            val side = when (p?.first) { null -> null; AutoTune.Play.RIGHT -> false; else -> true }
            val tune = p?.second?.let { if (side == true) it.left else it.right }
            val weak = (AutoTune.stage.value as? Stage.Listening)?.title == "Rear right"
            return SimCar.record(side, tune, .0005f, 5, seconds) { f -> if (weak && f > 2500) -20.0 else 0.0 }
        }
    }

    private fun await(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 90000
        while (System.currentTimeMillis() < end) { if (ok()) { Thread.sleep(900); return }; Thread.sleep(50) }
        shot("failed"); fail("$what; ${AutoTune.stage.value}")
    }

    private fun car(type: Int) {
        c.contentResolver.call(android.net.Uri.parse("content://androidx.car.app.connection"), "set", "$type", null)
        c.sendBroadcast(Intent("androidx.car.app.connection.action.CAR_CONNECTION_UPDATED").addFlags(Intent.FLAG_RECEIVER_FOREGROUND))
    }

    @Test fun autoTuneAndSpeakerCheck() {
        Store.update { Settings() }
        ins.runOnMainSync { Looks.now = Looks.ALL[0] }
        AutoTune.micFor = { FakeMic() }; AutoTune.settle = .5f; AutoTune.listenFor = 1.5f
        c.startActivity(Intent(c, com.sajeesh.puretone.MainActivity::class.java).putExtra("open", "car_sound").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        Thread.sleep(2500)
        try {
            car(0); await("car off") { !Engine.live.value.car }
            tap("Car"); tap("Tune for the driver")
            assertTrue(AutoTune.stage.value is Stage.Problem)          // no car, no test noise from the phone speaker
            tap("OK")
            car(2); await("car on") { Engine.live.value.car }
            shot("tune-1-start")
            tap("Tune for the driver"); shot("tune-2-seat")
            tap("Start"); await("listening") { (AutoTune.stage.value as? Stage.Listening)?.text?.startsWith("Right") == true }; shot("tune-3-listening")
            await("result") { AutoTune.stage.value is Stage.Tuned }; shot("tune-4-result")
            val r = AutoTune.stage.value as Stage.Tuned
            android.util.Log.i("EQTEST", "auto tune in the simulated car: ${r.was} -> ${r.now}")
            assertTrue(r.helped && r.now < r.was * .7f)
            tap("Use this tuning")
            assertTrue(Store.settings.value.tuneOn && Store.settings.value.tuneL!!.size == CarMath.BANDS.size)
            Store.init(c)                                              // as after a restart of the app
            assertTrue(Store.settings.value.tuneOn && Store.settings.value.tuneL!!.size == CarMath.BANDS.size)
            shot("tune-5-saved")
            tap("Check the speakers"); shot("check-1-front"); tap("Front is set")
            await("rear") { (AutoTune.stage.value as? Stage.Ask)?.button == "Rear is set" }; tap("Rear is set")
            await("check") { AutoTune.stage.value is Stage.Checked }; shot("check-2-result")
            val k = AutoTune.stage.value as Stage.Checked
            assertEquals(listOf("OK", "OK", "OK", "WEAK"), k.corners.map { it.state.name })
            tap("Done")
            assertTrue(Engine.TEST !in Engine.attached)
            tap("Find the subwoofer"); tap("Start")
            await("meter") { AutoTune.stage.value is Stage.Finding }
            for (i in listOf(0, 1, 2, 3)) {
                tap("Measure " + AutoTune.SPOTS[i])
                await("spot $i") { (AutoTune.stage.value as? Stage.Finding)?.run { marks.size == i + 1 && measuring == null } == true }
            }
            shot("sub-1-meter")
            tap("Show the result"); tap("Ready")
            await("found") { AutoTune.stage.value is Stage.Found }; shot("sub-2-result")
            val found = AutoTune.stage.value as Stage.Found
            android.util.Log.i("EQTEST", "subwoofer in the simulated car: ${found.marks} ${found.place.text} ${found.depth}")
            assertEquals(AutoTune.SPOTS[1], found.place.spot); assertTrue(found.place.text.startsWith("Clearly"))
            assertNotNull(found.depth); assertTrue(Store.settings.value.subNote.startsWith(AutoTune.SPOTS[1]))
            tap("Done")
        } finally { car(0); AutoTune.micFor = { AutoTune.PhoneMic(it) } }
    }

    @Test fun walkThrough() {
        Store.update { Settings() }
        ins.runOnMainSync { Looks.now = Looks.ALL[0] }
        c.startActivity(Intent(c, com.sajeesh.puretone.MainActivity::class.java).putExtra("open", "car_sound").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        Thread.sleep(2500)
        tap("BE 6 inspired")
        tap("BE 6 Signature")
        assertEquals("BE 6 Signature", Store.settings.value.preset)
        assertEquals(.45f, Store.settings.value.richness, 0f)
        for ((i, k) in Looks.ALL.withIndex()) {
            tap("Options")
            tap(k.name)
            assertEquals(k.name, Store.settings.value.theme)
            if (i == 0 || k.light) shot("settings-$i")
            if (i == 0) { tap("Car"); shot("car-$i") }
            tap("Sound")
            shot("sound-$i")
        }
        for (g in listOf("World Class", "Reference", "Music")) { tap(g); shot("group-$g") }
        tap("World Class"); tap("Burmester High-End"); assertEquals("Burmester High-End", Store.settings.value.preset)
        repeat(3) { ui.executeShellCommand("input swipe 1040 800 1040 1900 300").close(); Thread.sleep(900) }   // back to the top
        tap("Sound follows your drive"); assertTrue(Store.settings.value.drive); shot("drive-1-on")
        tap("Strong"); assertEquals(1.5f, Store.settings.value.driveStrength, 0f)
        tap("Try a drive"); Thread.sleep(20000); shot("drive-2-trying"); tap("Stop the drive")
        assertFalse(DriveMode.live.value.demo)
        tap("Sound follows your drive"); assertFalse(Store.settings.value.drive)
        // The theme reaches all of PureTone, not only Car Sound
        tap("Options"); tap("Royal Violet"); tap("Home"); shot("home-violet"); tap("Your Library"); shot("library-violet")
        tap("Car Sound"); tap("Options"); tap("PureTone Green"); tap("Home"); shot("home-green")
    }
}
