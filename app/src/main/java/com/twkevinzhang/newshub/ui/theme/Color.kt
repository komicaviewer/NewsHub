package com.twkevinzhang.newshub.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * "Futaba at night": the imageboard palette Komica inherited (paper #F0E0D6, name green
 * #117743, subject red #CC1105, quote green #789922) moved onto a dark kraft-paper ground.
 */
object Futaba {
    val Ground = Color(0xFF1C1714)
    val GroundLowest = Color(0xFF16120F)
    val Raised = Color(0xFF231C18)
    val Panel = Color(0xFF2A221D)
    val Rule = Color(0xFF2E2621)
    val Edge = Color(0xFF3A302A)
    val Paper = Color(0xFFEFE3D3)
    val Ink = Color(0xFF9C8B7A)
    val Faded = Color(0xFF7D6F62)
    val Subject = Color(0xFFE5484D)
    val SubjectWash = Color(0xFF4A2023)
    val Name = Color(0xFF6FBF8E)
    val Greentext = Color(0xFFA8B85A)
    val Heat = Color(0xFFD9A441)

    /** Hues that tell sources apart on the timeline edge; the first matches the subject red. */
    val SourceHues = listOf(
        Subject,
        Color(0xFF4C8EDA),
        Name,
        Heat,
        Color(0xFFA58BD8),
        Color(0xFF4FB3A9),
    )
}

fun sourceHue(sourceId: String): Color =
    Futaba.SourceHues[Math.floorMod(sourceId.hashCode(), Futaba.SourceHues.size)]

val ColorPalette = darkColorScheme(
    primary = Futaba.Subject,
    onPrimary = Futaba.Ground,
    primaryContainer = Futaba.SubjectWash,
    onPrimaryContainer = Color(0xFFFFD9D6),
    secondary = Futaba.Name,
    onSecondary = Futaba.Ground,
    secondaryContainer = Futaba.Edge,
    onSecondaryContainer = Futaba.Paper,
    tertiary = Futaba.Greentext,
    onTertiary = Futaba.Ground,
    background = Futaba.Ground,
    onBackground = Futaba.Paper,
    surface = Futaba.Ground,
    onSurface = Futaba.Paper,
    surfaceVariant = Futaba.Rule,
    onSurfaceVariant = Futaba.Ink,
    surfaceDim = Futaba.GroundLowest,
    surfaceBright = Futaba.Edge,
    surfaceContainerLowest = Futaba.GroundLowest,
    surfaceContainerLow = Futaba.Raised,
    surfaceContainer = Futaba.Panel,
    surfaceContainerHigh = Futaba.Rule,
    surfaceContainerHighest = Futaba.Edge,
    inverseSurface = Futaba.Paper,
    inverseOnSurface = Futaba.Ground,
    inversePrimary = Color(0xFFA3262B),
    errorContainer = Futaba.SubjectWash,
    onErrorContainer = Color(0xFFFFD9D6),
    outline = Color(0xFF6B5D51),
    outlineVariant = Futaba.Edge,
    scrim = Color(0xFF000000),
)
