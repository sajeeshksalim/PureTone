package com.sajeesh.puretone.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sajeesh.puretone.eq.EqMath
import com.sajeesh.puretone.eq.EqStore
import com.sajeesh.puretone.carsound.Engine
import com.sajeesh.puretone.carsound.Store
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(modifier: Modifier = Modifier) {
    val eq by EqStore.state.collectAsState()
    val headroom = eq.gains.maxOrNull()?.coerceAtLeast(0f) ?: 0f

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val carLive by Engine.live.collectAsState()
        val carSet by Store.settings.collectAsState()
        if (carLive.active && !carSet.pureToneOwnEq) Text(
            "In the car, Car Sound is shaping PureTone songs, so this equalizer is paused. " +
                "To use it in the car too, turn on \"PureTone songs keep their own equalizer\" in Car Sound, Options.",
            color = Pt.Teal, fontSize = 13.sp,
        )
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PureTone equalizer", color = Pt.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (eq.enabled) "Preset: ${eq.presetName}" else "Off — pure, untouched audio",
                    color = if (eq.enabled) Pt.Teal else Pt.TextDim, fontSize = 14.sp
                )
            }
            Switch(
                checked = eq.enabled,
                onCheckedChange = { EqStore.setEnabled(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Pt.Bg1,
                    checkedTrackColor = Pt.Teal,
                    uncheckedThumbColor = Pt.TextDim,
                    uncheckedTrackColor = Color(0x22FFFFFF),
                ),
            )
        }

        // Frequency response curve
        Box(
            Modifier
                .fillMaxWidth()
                .height(170.dp)
                .glass()
                .padding(12.dp)
        ) {
            ResponseCurve(eq.gains, eq.enabled, Modifier.fillMaxSize())
        }

        // Presets
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(EqStore.PRESETS) { preset ->
                val selected = eq.enabled && preset.name == eq.presetName
                Text(
                    preset.name,
                    color = if (selected) Pt.Bg1 else Pt.Text,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .then(
                            if (selected) Modifier.background(Pt.accent)
                            else Modifier.background(Pt.Glass).border(1.dp, Pt.GlassBorder, RoundedCornerShape(50))
                        )
                        .clickable { EqStore.applyPreset(preset) }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }

        // Sliders
        Column(
            Modifier
                .fillMaxWidth()
                .glass()
                .padding(vertical = 14.dp, horizontal = 6.dp)
                .alpha(if (eq.enabled) 1f else 0.55f)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                eq.gains.forEachIndexed { i, g ->
                    Text(
                        (if (g > 0) "+" else "") + formatDb(g),
                        color = if (g == 0f) Pt.TextDim else Pt.Text,
                        fontSize = 10.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.width(30.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                eq.gains.forEachIndexed { i, g ->
                    VerticalEqSlider(value = g, onChange = { EqStore.setBand(i, it) })
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                EqMath.BAND_LABELS.forEach {
                    Text(it, color = Pt.TextDim, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.width(30.dp))
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Reset to flat",
                color = Pt.Text, fontSize = 14.sp,
                modifier = Modifier
                    .glass(radius = 50.dp)
                    .clickable { EqStore.reset() }
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }

        // Info
        Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("How it works", color = Pt.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                if (!eq.enabled)
                    "EQ is off: every sample of your song is sent to the car exactly as it is in the file."
                else
                    "EQ is on: 64-bit precision filters. Volume is lowered automatically by ${formatDb(headroom)} dB so boosts never distort — just turn the car volume up a little.",
                color = Pt.TextDim, fontSize = 13.sp
            )
            Text(
                "Tip: when you use this EQ, set the car's Bass / Mid / Treble to 0, so the two equalizers don't stack.",
                color = Pt.TextDim, fontSize = 13.sp
            )
            Text(
                "Drag a slider to change a band · double-tap a slider to reset it. In Android Auto, use the EQ buttons on the player screen.",
                color = Pt.TextDim, fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(90.dp))
    }
}

private fun formatDb(v: Float): String =
    if (v == v.roundToInt().toFloat()) v.roundToInt().toString() else String.format("%.1f", v)

@Composable
private fun VerticalEqSlider(value: Float, onChange: (Float) -> Unit) {
    val currentOnChange by rememberUpdatedState(onChange)
    var heightPx by remember { mutableFloatStateOf(1f) }
    val range = EqMath.MAX_DB - EqMath.MIN_DB

    fun valueAt(y: Float): Float {
        val raw = EqMath.MAX_DB - (y / heightPx) * range
        return ((raw.coerceIn(EqMath.MIN_DB, EqMath.MAX_DB) * 2f).roundToInt()) / 2f
    }

    Box(
        Modifier
            .width(30.dp)
            .height(210.dp)
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { currentOnChange(0f) },
                    onTap = { currentOnChange(valueAt(it.y)) },
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { currentOnChange(valueAt(it.y)) },
                ) { change, _ ->
                    change.consume()
                    currentOnChange(valueAt(change.position.y))
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2
            val trackW = 6.dp.toPx()
            val zeroY = size.height / 2
            val y = ((EqMath.MAX_DB - value) / range) * size.height
            // track
            drawRoundRect(
                color = Color(0x22FFFFFF),
                topLeft = Offset(cx - trackW / 2, 0f),
                size = Size(trackW, size.height),
                cornerRadius = CornerRadius(trackW / 2),
            )
            // zero tick
            drawLine(Color(0x55FFFFFF), Offset(cx - 9.dp.toPx(), zeroY), Offset(cx + 9.dp.toPx(), zeroY), 1.dp.toPx())
            // active fill from 0 dB to value
            val top = minOf(y, zeroY)
            val bottom = maxOf(y, zeroY)
            if (bottom - top > 0.5f) {
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Pt.Teal, Pt.Violet), startY = 0f, endY = size.height),
                    topLeft = Offset(cx - trackW / 2, top),
                    size = Size(trackW, bottom - top),
                    cornerRadius = CornerRadius(trackW / 2),
                )
            }
            // thumb with glow
            drawCircle(Pt.Teal.copy(alpha = 0.25f), radius = 14.dp.toPx(), center = Offset(cx, y))
            drawCircle(Color.White, radius = 9.dp.toPx(), center = Offset(cx, y))
            drawCircle(Pt.Teal, radius = 4.dp.toPx(), center = Offset(cx, y))
        }
    }
}

@Composable
private fun ResponseCurve(gains: List<Float>, enabled: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val maxDb = 15f
        fun yOf(db: Float) = h / 2 - (db / maxDb) * (h / 2)
        val minF = 20.0
        val maxF = 20000.0
        fun xOf(f: Double) = (ln(f / minF) / ln(maxF / minF)).toFloat() * w

        // grid
        listOf(-12f, -6f, 0f, 6f, 12f).forEach { db ->
            drawLine(
                if (db == 0f) Color(0x44FFFFFF) else Color(0x14FFFFFF),
                Offset(0f, yOf(db)), Offset(w, yOf(db)), 1.dp.toPx()
            )
        }
        listOf(31.0, 125.0, 500.0, 2000.0, 8000.0).forEach { f ->
            drawLine(Color(0x10FFFFFF), Offset(xOf(f), 0f), Offset(xOf(f), h), 1.dp.toPx())
        }

        // curve (shown without headroom so 0 dB = no change)
        val points = 140
        val curve = Path()
        val fill = Path()
        for (i in 0..points) {
            val f = minF * (maxF / minF).pow(i / points.toDouble())
            val db = if (enabled) EqMath.responseDb(gains, f).toFloat() else 0f
            val x = xOf(f)
            val y = yOf(db.coerceIn(-maxDb, maxDb))
            if (i == 0) {
                curve.moveTo(x, y); fill.moveTo(x, yOf(0f)); fill.lineTo(x, y)
            } else {
                curve.lineTo(x, y); fill.lineTo(x, y)
            }
        }
        fill.lineTo(w, yOf(0f))
        fill.close()

        drawPath(
            fill,
            Brush.verticalGradient(
                listOf(Pt.Teal.copy(alpha = 0.30f), Pt.Violet.copy(alpha = 0.05f), Pt.Violet.copy(alpha = 0.25f)),
                startY = 0f, endY = h
            )
        )
        drawPath(curve, Pt.Teal.copy(alpha = 0.35f), style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round))
        drawPath(
            curve,
            Brush.horizontalGradient(listOf(Pt.Teal, Pt.Cyan, Pt.Violet, Pt.Pink)),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
