package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ClickPodDarkScheme = darkColorScheme(
    primary = ClickPodColors.HighlightTop,
    onPrimary = ClickPodColors.LcdTextPrimary,
    secondary = ClickPodColors.SpotifyEmerald,
    onSecondary = ClickPodColors.LcdBezel,
    background = ClickPodColors.LcdBezel,
    onBackground = ClickPodColors.LcdTextPrimary,
    surface = ClickPodColors.LcdSurface,
    onSurface = ClickPodColors.LcdTextPrimary,
    surfaceVariant = ClickPodColors.LcdSurfaceElevated,
    onSurfaceVariant = ClickPodColors.LcdTextSecondary,
    outline = ClickPodColors.LcdDivider,
    error = ClickPodColors.ErrorRose
)

@Composable
fun ClickPodTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ClickPodDarkScheme,
        typography = ClickPodTypography,
        content = content
    )
}
