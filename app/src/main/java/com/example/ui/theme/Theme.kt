package com.example.ui.theme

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
    primary = Color(0xFFFFB4AB),
    onPrimary = Color(0xFF690005),
    primaryContainer = KarnatakaRedPrimaryDark,
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFFFFB951),
    onSecondary = Color(0xFF452B00),
    secondaryContainer = Color(0xFF633F00),
    onSecondaryContainer = Color(0xFFFFDDB3),
    tertiary = Color(0xFF6CDB87),
    onTertiary = Color(0xFF003915),
    tertiaryContainer = Color(0xFF005322),
    onTertiaryContainer = Color(0xFF88F8A1),
    background = DarkBackground,
    onBackground = Color(0xFFEDE0DE),
    surface = DarkSurface,
    onSurface = Color(0xFFEDE0DE),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFD8C2BF),
    outline = DarkOutline
)

private val LightColorScheme = lightColorScheme(
    primary = KarnatakaRedPrimary,
    onPrimary = Color.White,
    primaryContainer = KarnatakaRedPrimaryContainer,
    onPrimaryContainer = KarnatakaRedOnPrimaryContainer,
    secondary = KarnatakaGoldSecondary,
    onSecondary = Color.White,
    secondaryContainer = KarnatakaGoldContainer,
    onSecondaryContainer = KarnatakaGoldOnContainer,
    tertiary = TransitGreenTertiary,
    onTertiary = Color.White,
    tertiaryContainer = TransitGreenContainer,
    onTertiaryContainer = TransitGreenOnContainer,
    background = LightBackground,
    onBackground = TextPrimary,
    surface = LightSurface,
    onSurface = TextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = LightOutline
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Set to false by default to preserve iconic Karnataka red/gold brand identity
    content: @Composable () -> Unit,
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
