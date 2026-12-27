package com.vigorstep.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = MintGreen,
    onPrimary = DarkBackground,
    secondary = Color(0xFFB9D9C7),
    tertiary = Color(0xFFE4B96F),
    background = DarkBackground,
    surface = DarkSurface,
    onSurface = Color(0xFFE5EEE8),
    onSurfaceVariant = Color(0xFFAAB8AF),
    primaryContainer = Color(0xFF234735),
    onPrimaryContainer = Color(0xFFDDF3E5),
    secondaryContainer = Color(0xFF25352C),
    onSecondaryContainer = Color(0xFFD9E9DE)
)

private val LightColorScheme = lightColorScheme(
    primary = ForestGreen,
    onPrimary = Color.White,
    secondary = Color(0xFF4D6657),
    tertiary = Color(0xFF9A671C),
    background = WarmBackground,
    surface = Color.White,
    onSurface = Ink,
    onSurfaceVariant = MutedInk,
    primaryContainer = PaleGreen,
    onPrimaryContainer = Color(0xFF123B29),
    secondaryContainer = Color(0xFFE8EFE9),
    onSecondaryContainer = Color(0xFF25372C)
)

@Composable
fun VigorstepTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}