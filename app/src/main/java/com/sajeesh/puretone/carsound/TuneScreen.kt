package com.sajeesh.puretone.carsound

import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.roundToInt

private const val MIC = android.Manifest.permission.RECORD_AUDIO

/** The two microphone tools, as they sit on the Car tab. */
@Composable
fun TuneCards(s: Settings) {
    val c = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var refused by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        refused = !ok
        if (ok) pending?.invoke()
        pending = null
    }
    fun withMic(go: () -> Unit) {
        if (c.checkSelfPermission(MIC) == PackageManager.PERMISSION_GRANTED) go()
        else { pending = go; permission.launch(MIC) }
    }

    Card("Auto Tune") {
        Body(
            "Plays test noise through the car, listens with the phone's microphone and evens out what your " +
                "cabin does to the sound. Your sound profile then works on top of it."
        )
        if (s.tuneL != null) {
            Toggle("Use car tuning", s.tuneNote, s.tuneOn) { v -> Store.update { it.copy(tuneOn = v) } }
            SliderRow("Strength", "${(s.tuneStrength * 100).roundToInt()}%", s.tuneStrength, 0f..1f, fromZero = true) { v ->
                Store.update { it.copy(tuneStrength = v) }
            }
        }
        Body("Park first. Engine, air conditioning and fan off, windows closed, Android Auto connected.")
        Button(onClick = { withMic { AutoTune.tune(c, wholeCar = false) } }, Modifier.fillMaxWidth()) { Text("Tune for the driver") }
        OutlinedButton(onClick = { withMic { AutoTune.tune(c, wholeCar = true) } }, Modifier.fillMaxWidth()) { Text("Tune for everyone (3 seats)") }
        if (refused) Body("The microphone is needed for this. Allow it in the phone's Settings under Apps, PureTone, Permissions.")
        Text("Sound is only measured, never saved or sent.", color = Looks.now.dim, fontSize = 12.sp)
    }
    Card("Speaker check") {
        Body("Tests front left, front right, rear left and rear right one by one, and suggests where to set the car's fader.")
        OutlinedButton(onClick = { withMic { AutoTune.checkSpeakers(c) } }, Modifier.fillMaxWidth()) { Text("Check the speakers") }
    }
    Card("Subwoofer finder") {
        Body("Plays a deep hum and turns the phone into a bass meter, to find where the subwoofer sits.")
        if (s.subNote.isNotEmpty()) Body("Last result: ${s.subNote}")
        OutlinedButton(onClick = { withMic { AutoTune.findSubwoofer(c) } }, Modifier.fillMaxWidth()) { Text("Find the subwoofer") }
    }
}

/** Takes over the Car tab while a measurement is running or showing its result. */
@Composable
fun TuneFlow(stage: Stage) {
    BackHandler { AutoTune.cancel() }
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    when (stage) {
        is Stage.Idle -> {}
        is Stage.Ask -> Card(stage.title) {
            Body(stage.text)
            Buttons(stage.button, { AutoTune.next() }, "Cancel") { AutoTune.cancel() }
        }
        is Stage.Listening -> Card(stage.title) {
            Text(stage.text, color = Looks.now.accent, fontSize = 20.sp)
            LinearProgressIndicator({ stage.progress }, Modifier.fillMaxWidth(), color = Looks.now.accent, trackColor = Looks.now.line)
            Meter()
            TextButton(onClick = { AutoTune.cancel() }) { Text("Stop") }
        }
        is Stage.Problem -> Card("That didn't work") {
            Body(stage.text)
            Button(onClick = { AutoTune.cancel() }) { Text("OK") }
        }
        is Stage.Finding -> FindingCard(stage)
        is Stage.Found -> FoundCard(stage)
        is Stage.Tuned -> TunedCard(stage)
        is Stage.Checked -> CheckedCard(stage)
    }
}

@Composable
private fun Body(t: String) = Text(t, color = Looks.now.dim, fontSize = 14.sp, lineHeight = 20.sp)

@Composable
private fun Buttons(main: String, go: () -> Unit, other: String, no: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = go) { Text(main) }
        TextButton(onClick = no) { Text(other) }
    }
}

@Composable
private fun Meter() {
    val m by AutoTune.meter.collectAsStateWithLifecycle()
    val db = if (m <= 0f) -60f else (20 * log10(m)).coerceIn(-60f, 0f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Microphone", color = Looks.now.dim, fontSize = 13.sp, modifier = Modifier.width(88.dp))
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Looks.now.line)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((db + 60f) / 60f).background(Looks.now.accent))
        }
    }
}

@Composable
private fun TunedCard(t: Stage.Tuned) {
    Card(if (t.helped) "Your car sounds more even now" else "No real improvement found") {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Number("Before", t.was, Looks.now.dim); Number("After", t.now, Looks.now.accent)
        }
        Body("Average distance from the ideal in-car sound, measured at the ${if (t.note.startsWith("Whole")) "driver's" else "same"} seat. Lower is better.")
        Plot(t.before, t.after)
        if (t.helped) Buttons("Use this tuning", { AutoTune.keep(t) }, "Discard") { AutoTune.cancel() }
        else {
            Body("The tuning was not saved. Either the car is already close to ideal, or something moved or made noise while measuring.")
            Button(onClick = { AutoTune.cancel() }) { Text("OK") }
        }
    }
}

@Composable
private fun Bar(v: Float, top: Float, on: Boolean, height: Int = 8) {
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(4.dp)).background(Looks.now.line)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth((v / top).coerceIn(0f, 1f)).background(if (on) Looks.now.accent else Looks.now.dim))
    }
}

@Composable
private fun FindingCard(f: Stage.Finding) {
    val live by AutoTune.bass.collectAsStateWithLifecycle()
    var peak by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(live) { if (live > peak) peak = live }
    val best = f.marks.maxByOrNull { it.value }?.key
    Card("Move the phone around the cabin") {
        Text(
            when {
                f.measuring != null -> "Hold still"
                live < 10f -> "Hardly any bass here"
                live > peak - 1.5f -> "Loudest spot so far"
                else -> "%.0f dB below the loudest spot".format(peak - live)
            },
            color = Looks.now.accent, fontSize = 20.sp,
        )
        Bar(live, peak, true, 14)
        Body("Hold the phone within a hand's width of each place, then tap Measure and keep still for two seconds. Try at least ${AutoTune.MIN_SPOTS}.")
        AutoTune.SPOTS.forEach { spot ->
            val v = f.marks[spot]
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(spot, fontSize = 14.sp, color = if (spot == best) Looks.now.accent else Looks.now.ink)
                    if (v != null) Bar(v, f.marks.values.max(), spot == best)
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { AutoTune.measureSpot(spot) }, enabled = f.measuring == null,
                    modifier = Modifier.semantics { contentDescription = "Measure $spot" },
                ) { Text(if (f.measuring == spot) "..." else if (v == null) "Measure" else "Again") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { AutoTune.finishFinding() }, enabled = f.marks.size >= AutoTune.MIN_SPOTS && f.measuring == null) { Text("Show the result") }
            TextButton(onClick = { AutoTune.cancel() }) { Text("Stop") }
        }
    }
}

@Composable
private fun FoundCard(r: Stage.Found) {
    Card(if (r.place.spot == null) "Subwoofer not heard" else "Strongest bass") {
        r.place.spot?.let { Text(it, color = Looks.now.accent, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
        Body(r.place.text)
        val top = r.marks.values.maxOrNull() ?: 1f
        r.marks.entries.sortedByDescending { it.value }.forEach { (spot, v) ->
            Row { Text(spot, Modifier.weight(1f), fontSize = 14.sp); Text(if (v == top) "Loudest" else "%.0f dB".format(v - top), color = Looks.now.dim, fontSize = 14.sp) }
            Bar(v, top, v == top)
        }
        if (r.place.spot != null) {
            Body(
                r.depth?.let { "Deep bass is coming through, down to about ${it.roundToInt()} Hz as the phone's microphone hears it. The real figure may be lower." }
                    ?: "The depth of the bass couldn't be measured over the background."
            )
            Body("Bass also gathers in corners and comes from the door speakers, so treat this as the most likely place, not proof.")
        }
        Button(onClick = { AutoTune.cancel() }) { Text("Done") }
    }
}

@Composable
private fun Number(label: String, v: Float, c: Color) = Column {
    Text("%.1f dB".format(v), color = c, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
    Text(label, color = Looks.now.dim, fontSize = 13.sp)
}

/** Measured sound before (dashed) and after (solid) around the ideal line. */
@Composable
private fun Plot(before: List<Float>, after: List<Float>) {
    val k = Looks.now
    Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = "Sound before and after tuning" }) {
        val lo = 60f; val hi = 10000f
        fun x(f: Float) = ln(f / lo) / ln(hi / lo) * size.width
        fun y(db: Float) = size.height * (.5f - db.coerceIn(-12f, 12f) / 25f)
        drawLine(k.line, Offset(0f, y(0f)), Offset(size.width, y(0f)), 2.dp.toPx())
        fun path(v: List<Float>) = Path().apply {
            var first = true
            for (i in v.indices) if (CarMath.BANDS[i] in lo..hi) {
                if (first) moveTo(x(CarMath.BANDS[i]), y(v[i])) else lineTo(x(CarMath.BANDS[i]), y(v[i]))
                first = false
            }
        }
        drawPath(path(before), k.dim, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
        drawPath(path(after), k.accent, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("Bass", "Voice", "Treble").forEach { Text(it, color = k.dim, fontSize = 12.sp) }
    }
}

@Composable
private fun CheckedCard(r: Stage.Checked) {
    val bad = r.corners.count { it.state != CarMath.State.OK }
    Card(if (bad == 0) "All four corners are working" else if (bad == 1) "One corner needs attention" else "$bad corners need attention") {
        r.corners.chunked(2).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { q ->
                    val ok = q.state == CarMath.State.OK
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(Looks.now.line.copy(alpha = .45f)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(q.name, color = Looks.now.ink, fontSize = 13.sp)
                        Text(q.state.text, color = if (ok) Looks.now.ink else Looks.now.accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(q.detail, color = Looks.now.ink.copy(alpha = .8f), fontSize = 12.sp, lineHeight = 16.sp)
                    }
                }
            }
        }
        Text("Fader", fontSize = 15.sp)
        Body(r.fader)
        r.wiring?.let { Text("Wiring", fontSize = 15.sp); Body(it) }
        Body("Remember to move the car's fader back from the rear now.")
        Button(onClick = { AutoTune.cancel() }) { Text("Done") }
    }
}
