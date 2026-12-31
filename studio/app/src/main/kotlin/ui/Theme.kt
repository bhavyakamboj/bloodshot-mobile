package studio.bloodshot.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Warm near-black, like a cutting room, so that the picture is the brightest thing on screen.
private val Dark = darkColorScheme(
    primary = Color(0xFFFF9592), onPrimary = Color(0xFF3B0B0D), primaryContainer = Color(0xFF611623), onPrimaryContainer = Color(0xFFFFD1D9),
    secondary = Color(0xFFD8C3B4), onSecondary = Color(0xFF3A2D22), secondaryContainer = Color(0xFF3F332B), onSecondaryContainer = Color(0xFFF3DFD0),
    background = Color(0xFF14110F), onBackground = Color(0xFFEDE6E1), surface = Color(0xFF14110F), onSurface = Color(0xFFEDE6E1),
    surfaceVariant = Color(0xFF2A2521), onSurfaceVariant = Color(0xFFCFC4BB), outline = Color(0xFF978C83), outlineVariant = Color(0xFF453D37),
    surfaceContainerLowest = Color(0xFF0E0C0A), surfaceContainerLow = Color(0xFF1A1613), surfaceContainer = Color(0xFF1F1B18), surfaceContainerHigh = Color(0xFF2A2521), surfaceContainerHighest = Color(0xFF352F2A),
)
private val Light = lightColorScheme(
    primary = Color(0xFFB4232B), onPrimary = Color.White, primaryContainer = Color(0xFFFFDAD8), onPrimaryContainer = Color(0xFF41000A),
    secondary = Color(0xFF6B5A4E), onSecondary = Color.White, secondaryContainer = Color(0xFFF1E1D5), onSecondaryContainer = Color(0xFF251A11),
    background = Color(0xFFFCF9F6), onBackground = Color(0xFF1E1A17), surface = Color(0xFFFCF9F6), onSurface = Color(0xFF1E1A17),
    surfaceVariant = Color(0xFFEFE7E0), onSurfaceVariant = Color(0xFF544B44), outline = Color(0xFF7D736B), outlineVariant = Color(0xFFD6CCC4),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8F3EF), surfaceContainer = Color(0xFFF3EDE8), surfaceContainerHigh = Color(0xFFEDE6E0), surfaceContainerHighest = Color(0xFFE7E0DA),
)

@Composable
fun StudioTheme(content: @Composable () -> Unit) = MaterialTheme(if (isSystemInDarkTheme()) Dark else Light, content = content)
