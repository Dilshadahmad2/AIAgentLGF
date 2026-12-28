package com.aiagent.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF17594A),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD3E8DF),
        onPrimaryContainer = Color(0xFF0B2E26),
        secondary = Color(0xFF4F635B),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE1EAE5),
        onSecondaryContainer = Color(0xFF1B2A24),
        background = Color(0xFFFAFBF9),
        onBackground = Color(0xFF17201C),
        surface = Color(0xFFFAFBF9),
        onSurface = Color(0xFF17201C),
        surfaceVariant = Color(0xFFE7ECE8),
        onSurfaceVariant = Color(0xFF4A5650),
        surfaceContainerLow = Color(0xFFF3F6F3),
        surfaceContainer = Color(0xFFEEF2EF),
        surfaceContainerHigh = Color(0xFFE8EDE9),
        outline = Color(0xFF76827C),
        outlineVariant = Color(0xFFCFD7D2),
        error = Color(0xFFB3261E),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF8FD0BB),
        onPrimary = Color(0xFF07382D),
        primaryContainer = Color(0xFF1C4A3E),
        onPrimaryContainer = Color(0xFFCDEBE0),
        secondary = Color(0xFFB4CCC1),
        onSecondary = Color(0xFF20352D),
        secondaryContainer = Color(0xFF2A3933),
        onSecondaryContainer = Color(0xFFD5E5DD),
        background = Color(0xFF101513),
        onBackground = Color(0xFFE1E7E3),
        surface = Color(0xFF101513),
        onSurface = Color(0xFFE1E7E3),
        surfaceVariant = Color(0xFF2A322E),
        onSurfaceVariant = Color(0xFFB4BFB9),
        surfaceContainerLow = Color(0xFF161C19),
        surfaceContainer = Color(0xFF1B221E),
        surfaceContainerHigh = Color(0xFF232B27),
        outline = Color(0xFF87938D),
        outlineVariant = Color(0xFF38423D),
        error = Color(0xFFF2B8B5),
    )

/** Marks values that are hidden from the AI. Used for nothing else. */
@Immutable
data class ProtectedColors(
    val background: Color,
    val text: Color,
)

private val LocalProtectedColors =
    staticCompositionLocalOf { ProtectedColors(Color(0xFFFFE3A6), Color(0xFF4A3300)) }

object AppTheme {
    val protected: ProtectedColors
        @Composable get() = LocalProtectedColors.current
}

@Composable
fun AIAgentTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val protected =
        if (darkTheme) {
            ProtectedColors(Color(0xFF5A4310), Color(0xFFFFE3A6))
        } else {
            ProtectedColors(Color(0xFFFFE3A6), Color(0xFF4A3300))
        }
    CompositionLocalProvider(LocalProtectedColors provides protected) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            shapes = Shapes(medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(20.dp)),
            content = content,
        )
    }
}
