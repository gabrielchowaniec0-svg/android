package com.kinetic.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import com.kinetic.launcher.FocusModes
import com.kinetic.launcher.ui.icons.KineticIcons

/** Icons for Focus modes, from Kinetic's own icon set (crisp at any size, tinted in the mode's colour). */
@Composable
fun FocusGlyph(glyph: FocusModes.Glyph, color: Color, modifier: Modifier) {
    val name = when (glyph) {
        FocusModes.Glyph.Moon -> "moon"
        FocusModes.Glyph.Bed -> "bed"
        FocusModes.Glyph.Book -> "book"
        FocusModes.Glyph.Gamepad -> "gamepad"
        FocusModes.Glyph.Person -> "person"
        FocusModes.Glyph.Briefcase -> "briefcase"
        FocusModes.Glyph.Car -> "car"
        FocusModes.Glyph.Leaf -> "leaf"
    }
    val icon = KineticIcons.get(name) ?: return
    Image(rememberVectorPainter(icon), contentDescription = null, colorFilter = ColorFilter.tint(color), modifier = modifier)
}
