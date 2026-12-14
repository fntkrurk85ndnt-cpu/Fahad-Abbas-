package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = MetaDarkBluePrimary,
    onPrimary = MetaDarkOnBluePrimary,
    primaryContainer = MetaDarkBluePrimaryContainer,
    onPrimaryContainer = MetaDarkOnBluePrimaryContainer,
    secondary = MetaDarkCyanSecondary,
    onSecondary = MetaDarkOnCyanSecondary,
    secondaryContainer = MetaDarkCyanSecondaryContainer,
    onSecondaryContainer = MetaDarkOnCyanSecondaryContainer,
    tertiary = MetaDarkIndigoTertiary,
    onTertiary = MetaDarkOnIndigoTertiary,
    tertiaryContainer = MetaDarkIndigoTertiaryContainer,
    onTertiaryContainer = MetaDarkOnIndigoTertiaryContainer,
    background = MetaDarkBackground,
    onBackground = MetaDarkOnSurface,
    surface = MetaDarkSurface,
    onSurface = MetaDarkOnSurface,
    surfaceVariant = MetaDarkSurfaceVariant,
    onSurfaceVariant = MetaDarkOnSurfaceVariant,
    outline = MetaDarkOutline,
    error = MetaErrorRed
)

private val LightColorScheme = lightColorScheme(
    primary = MetaBluePrimary,
    onPrimary = MetaOnBluePrimary,
    primaryContainer = MetaBluePrimaryContainer,
    onPrimaryContainer = MetaOnBluePrimaryContainer,
    secondary = MetaCyanSecondary,
    onSecondary = MetaOnCyanSecondary,
    secondaryContainer = MetaCyanSecondaryContainer,
    onSecondaryContainer = MetaOnCyanSecondaryContainer,
    tertiary = MetaIndigoTertiary,
    onTertiary = MetaOnIndigoTertiary,
    tertiaryContainer = MetaIndigoTertiaryContainer,
    onTertiaryContainer = MetaOnIndigoTertiaryContainer,
    background = MetaLightBackground,
    onBackground = MetaLightOnSurface,
    surface = MetaLightSurface,
    onSurface = MetaLightOnSurface,
    surfaceVariant = MetaLightSurfaceVariant,
    onSurfaceVariant = MetaLightOnSurfaceVariant,
    outline = MetaLightOutline,
    error = MetaErrorRed
)

val MetaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MetaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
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
        typography = MetaTypography,
        shapes = MetaShapes,
        content = content
    )
}
