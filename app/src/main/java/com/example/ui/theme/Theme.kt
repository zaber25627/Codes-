package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val ObsidianDarkColorScheme = darkColorScheme(
    primary = ElectricOrange,
    onPrimary = Color(0xFF080B10),
    primaryContainer = ElectricOrangeSoft,
    onPrimaryContainer = ElectricOrange,
    secondary = TitaniumSilver,
    onSecondary = Color(0xFF0B0F17),
    secondaryContainer = ElevatedSurface,
    onSecondaryContainer = PrimaryText,
    tertiary = EmeraldSuccess,
    onTertiary = Color(0xFF061A14),
    background = ObsidianBackground,
    onBackground = PrimaryText,
    surface = GraphiteSurface,
    onSurface = PrimaryText,
    surfaceVariant = CardSurface,
    onSurfaceVariant = SecondaryText,
    surfaceContainer = CardSurface,
    surfaceContainerHigh = ElevatedSurface,
    outline = MetallicBorder,
    outlineVariant = Color(0xFF1E2736),
    error = CrimsonDanger,
    onError = Color.White
)

private val StudioLightColorScheme = lightColorScheme(
    primary = ElectricOrangeDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5D0),
    onPrimaryContainer = Color(0xFF5A2300),
    secondary = Color(0xFF475569),
    onSecondary = Color.White,
    secondaryContainer = LightElevatedSurface,
    onSecondaryContainer = LightPrimaryText,
    tertiary = Color(0xFF0F9F75),
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightPrimaryText,
    surface = LightSurface,
    onSurface = LightPrimaryText,
    surfaceVariant = LightCardSurface,
    onSurfaceVariant = LightSecondaryText,
    surfaceContainer = LightCardSurface,
    surfaceContainerHigh = LightElevatedSurface,
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = CrimsonDanger,
    onError = Color.White
)

val NexaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun NexaCodeStudioTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ObsidianDarkColorScheme else StudioLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NexaTypography,
        shapes = NexaShapes,
        content = content
    )
}
