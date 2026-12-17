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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Dark streaming-app look: near-black background, flat dark cards, one green accent.
 * (Names like Teal/Glass are kept so every screen picks up the new palette.)
 */
object Pt {
    val Green = Color(0xFF1DB954)
    val GreenBright = Color(0xFF1ED760)

    val Bg1 = Color(0xFF121212)      // app background
    val Bg2 = Color(0xFF181818)      // cards
    val Bg3 = Color(0xFF121212)
    val Elevated = Color(0xFF282828) // chips, pressed rows, sheets
    val Black = Color(0xFF000000)

    val Teal = Green                 // the accent everywhere
    val Cyan = GreenBright
    val Violet = Color(0xFFB3B3B3)   // secondary icons
    val Pink = Color(0xFFF15E6C)     // warnings

    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFFB3B3B3)
    val TextFaint = Color(0xFF6A6A6A)

    val Glass = Color(0xFF2A2A2A)    // chip / pill background
    val GlassBorder = Color(0x00FFFFFF)

    val background = Brush.verticalGradient(listOf(Color(0xFF1F1F1F), Bg1, Bg1))
    val accent = Brush.horizontalGradient(listOf(Green, Green))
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
            onPrimary = Pt.Black,
            onBackground = Pt.Text,
            onSurface = Pt.Text,
        ),
        content = content,
    )
}
