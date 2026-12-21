package com.sajeesh.puretone.carsound

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** A colour theme. The background runs from [top] to [bottom]. */
data class Look(
    val name: String, val top: Color, val bottom: Color, val panel: Color, val line: Color,
    val ink: Color, val dim: Color, val accent: Color, val onAccent: Color, val light: Boolean = false,
)

object Looks {
    private fun look(name: String, top: Long, bottom: Long, panel: Long, line: Long, ink: Long, dim: Long, accent: Long, onAccent: Long, light: Boolean = false) =
        Look(name, Color(top), Color(bottom), Color(panel), Color(line), Color(ink), Color(dim), Color(accent), Color(onAccent), light)

    val ALL = listOf(
        look("PureTone Green", 0xFF1F1F1F, 0xFF121212, 0xFF181818, 0xFF2A2A2A, 0xFFFFFFFF, 0xFFB3B3B3, 0xFF1DB954, 0xFF000000),
        look("Midnight Amber", 0xFF101214, 0xFF101214, 0xFF1A1D21, 0xFF353B42, 0xFFF2F0EC, 0xFFA3A9B0, 0xFFE8A15C, 0xFF241506),
        look("Silver Star", 0xFF1B2129, 0xFF090C10, 0xFF1D242D, 0xFF3D4855, 0xFFF1F5F9, 0xFFA9B6C4, 0xFF8FC7FF, 0xFF04203A),
        look("Electric Copper", 0xFF2A1410, 0xFF0D0A0A, 0xFF241916, 0xFF4B342D, 0xFFFBF1EC, 0xFFC2ABA2, 0xFFFF8358, 0xFF2E0D02),
        look("Liquid Glass", 0xFF1C3A6B, 0xFF3A1B52, 0x1FFFFFFF, 0x40FFFFFF, 0xFFFFFFFF, 0xFFCBD6EA, 0xFF9BE7FF, 0xFF05283A),
        look("Emerald Night", 0xFF0C221B, 0xFF050D0A, 0xFF12251E, 0xFF2C473C, 0xFFECF7F1, 0xFF9DB8AC, 0xFF4FD1A0, 0xFF032417),
        look("Royal Violet", 0xFF1E1633, 0xFF0B0814, 0xFF211A34, 0xFF423760, 0xFFF4F0FC, 0xFFB5AACB, 0xFFB9A0FF, 0xFF1D0D45),
        look("Black Gold", 0xFF000000, 0xFF000000, 0xFF111111, 0xFF383430, 0xFFF7F3E8, 0xFFACA596, 0xFFE3BF62, 0xFF261B00),
    )

    fun byName(n: String) = ALL.firstOrNull { it.name == n } ?: ALL[0]

    var now by mutableStateOf(ALL[0])
}
