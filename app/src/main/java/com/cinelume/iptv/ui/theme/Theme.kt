package com.cinelume.iptv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.Shapes as TvShapes
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme

private val CineLumeDarkColorScheme = darkColorScheme(
    primary = LumeAmber,
    onPrimary = OnLumeAmber,
    primaryContainer = LumeAmberDark,
    onPrimaryContainer = TextPrimary,
    secondary = LumeTeal,
    onSecondary = ObsidianBase,
    secondaryContainer = CinemaSurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = LumeSky,
    onTertiary = ObsidianBase,
    background = ObsidianBase,
    onBackground = TextPrimary,
    surface = CinemaSurface,
    onSurface = TextPrimary,
    surfaceVariant = CinemaSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBase,
    surfaceContainerLow = CinemaSurface,
    surfaceContainer = CinemaSurfaceElevated,
    surfaceContainerHigh = CinemaCardSurface,
    surfaceContainerHighest = CinemaOutline,
    outline = CinemaOutline,
    outlineVariant = ColorOverlaySubtle,
    error = LiveCrimson,
    onError = TextPrimary,
    errorContainer = LiveCrimsonContainer,
    onErrorContainer = TextPrimary
)

private val ColorOverlaySubtle
    get() = CinemaOutline.copy(alpha = 0.5f)

private val CineLumeTvColorScheme = tvDarkColorScheme(
    primary = LumeAmber,
    onPrimary = OnLumeAmber,
    primaryContainer = LumeAmberDark,
    onPrimaryContainer = TextPrimary,
    secondary = LumeTeal,
    onSecondary = ObsidianBase,
    secondaryContainer = CinemaSurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = LumeSky,
    onTertiary = ObsidianBase,
    background = ObsidianBase,
    onBackground = TextPrimary,
    surface = CinemaSurface,
    onSurface = TextPrimary,
    surfaceVariant = CinemaSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    border = CinemaOutline,
    borderVariant = CinemaOutline.copy(alpha = 0.45f),
    error = LiveCrimson,
    onError = TextPrimary,
    errorContainer = LiveCrimsonContainer,
    onErrorContainer = TextPrimary
)

val CineLumeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

val CineLumeTvShapes = TvShapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun CineLumeTheme(
    isTv: Boolean,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CineLumeDarkColorScheme,
        typography = CineLumeTypography,
        shapes = CineLumeShapes
    ) {
        if (isTv) {
            TvMaterialTheme(
                colorScheme = CineLumeTvColorScheme,
                typography = CineLumeTvTypography,
                shapes = CineLumeTvShapes,
                content = content
            )
        } else {
            content()
        }
    }
}
