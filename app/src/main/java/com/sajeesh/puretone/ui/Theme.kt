package com.sajeesh.puretone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import com.sajeesh.puretone.carsound.Looks
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Dark streaming-app look: near-black background, flat dark cards, one green accent.
 * Colours come from the theme chosen in Car Sound, Options; "PureTone Green" is the original look.
 */
object Pt {
    private val k get() = Looks.now

    val Green: Color get() = k.accent
    val GreenBright: Color get() = k.accent

    val Bg1: Color get() = k.bottom                                   // app background
    val Bg2: Color get() = k.panel.compositeOver(k.bottom)            // cards
    val Bg3: Color get() = k.bottom
    val Elevated: Color get() = k.line.compositeOver(k.bottom)        // chips, pressed rows, sheets
    val Black = Color(0xFF000000)                                     // text on the accent; every accent is light

    val Teal: Color get() = Green                                      // the accent everywhere
    val Cyan: Color get() = GreenBright
    val Violet: Color get() = k.dim                                    // secondary icons
    val Pink = Color(0xFFF15E6C)                                       // warnings

    val Text: Color get() = k.ink
    val TextDim: Color get() = k.dim
    val TextFaint: Color get() = k.dim.copy(alpha = .6f).compositeOver(k.bottom)

    val Glass: Color get() = Elevated                                  // chip / pill background
    val GlassBorder = Color(0x00FFFFFF)

    val background: Brush get() = Brush.verticalGradient(listOf(k.top, k.bottom, k.bottom))
    val accent: Brush get() = Brush.horizontalGradient(listOf(Green, Green))
}

/** Flat dark card. */
fun Modifier.glass(radius: Dp = 10.dp, shape: Shape = RoundedCornerShape(radius)): Modifier =
    this
        .clip(shape)
        .background(Pt.Bg2)

@Composable
fun PureToneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pt.Green,
            secondary = Pt.GreenBright,
            background = Pt.Bg1,
            surface = Pt.Bg2,
            surfaceVariant = Pt.Elevated,
            onPrimary = Looks.now.onAccent,
            onBackground = Pt.Text,
            onSurface = Pt.Text,
            onSurfaceVariant = Pt.TextDim,
            outline = Looks.now.line,
            outlineVariant = Looks.now.line,
            secondaryContainer = Pt.Green,
            onSecondaryContainer = Looks.now.onAccent,
            surfaceContainerHighest = Looks.now.line,
        ),
        content = content,
    )
}
