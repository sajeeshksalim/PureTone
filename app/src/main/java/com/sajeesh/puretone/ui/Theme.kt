package com.sajeesh.puretone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

object Pt {
    val Bg1 = Color(0xFF0B0F1E)
    val Bg2 = Color(0xFF141A3A)
    val Bg3 = Color(0xFF221238)
    val Teal = Color(0xFF5EEAD4)
    val Cyan = Color(0xFF67E8F9)
    val Violet = Color(0xFFA78BFA)
    val Pink = Color(0xFFF0ABFC)
    val Text = Color(0xFFF1F5F9)
    val TextDim = Color(0xFF94A3B8)
    val Glass = Color(0x14FFFFFF)
    val GlassBorder = Color(0x26FFFFFF)

    val background = Brush.verticalGradient(listOf(Bg1, Bg2, Bg3))
    val accent = Brush.horizontalGradient(listOf(Teal, Violet))
}

/** Frosted "liquid glass" panel. */
fun Modifier.glass(radius: Dp = 22.dp, shape: Shape = RoundedCornerShape(radius)): Modifier =
    this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0x1FFFFFFF), Color(0x0AFFFFFF))))
        .border(1.dp, Pt.GlassBorder, shape)

@Composable
fun PureToneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pt.Teal,
            secondary = Pt.Violet,
            background = Pt.Bg1,
            surface = Pt.Bg2,
            onPrimary = Pt.Bg1,
            onBackground = Pt.Text,
            onSurface = Pt.Text,
        ),
        content = content,
    )
}
