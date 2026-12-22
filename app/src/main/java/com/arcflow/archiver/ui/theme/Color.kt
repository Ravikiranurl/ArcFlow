package com.arcflow.archiver.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Google-style Material 3 fallback palette (used when Dynamic Color is unavailable or disabled)
private val GoogleBluePrimary = Color(0xFF1A73E8)
private val GoogleBlueOnPrimary = Color(0xFFFFFFFF)
private val GoogleBluePrimaryContainer = Color(0xFFD3E3FD)
private val GoogleBlueOnPrimaryContainer = Color(0xFF041E49)

private val SlateSecondary = Color(0xFF4F5D75)
private val SlateOnSecondary = Color(0xFFFFFFFF)
private val SlateSecondaryContainer = Color(0xFFDCE4F5)
private val SlateOnSecondaryContainer = Color(0xFF0E1D33)

private val TealTertiary = Color(0xFF146C5B)
private val TealOnTertiary = Color(0xFFFFFFFF)
private val TealTertiaryContainer = Color(0xFFC2EFE4)
private val TealOnTertiaryContainer = Color(0xFF00211A)

private val SurfaceLight = Color(0xFFF8F9FD)
private val SurfaceVariantLight = Color(0xFFE7EAF2)
private val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
private val SurfaceContainerLowLight = Color(0xFFF2F5FB)
private val SurfaceContainerLight = Color(0xFFECEFF7)
private val SurfaceContainerHighLight = Color(0xFFE5EAF4)
private val SurfaceContainerHighestLight = Color(0xFFDFE4EF)

val ArcFlowLightColorScheme = lightColorScheme(
    primary = GoogleBluePrimary,
    onPrimary = GoogleBlueOnPrimary,
    primaryContainer = GoogleBluePrimaryContainer,
    onPrimaryContainer = GoogleBlueOnPrimaryContainer,
    secondary = SlateSecondary,
    onSecondary = SlateOnSecondary,
    secondaryContainer = SlateSecondaryContainer,
    onSecondaryContainer = SlateOnSecondaryContainer,
    tertiary = TealTertiary,
    onTertiary = TealOnTertiary,
    tertiaryContainer = TealTertiaryContainer,
    onTertiaryContainer = TealOnTertiaryContainer,
    background = SurfaceLight,
    onBackground = Color(0xFF181C22),
    surface = SurfaceLight,
    onSurface = Color(0xFF181C22),
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = Color(0xFF434955),
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
    outline = Color(0xFF737986),
    outlineVariant = Color(0xFFC3C9D6),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

val ArcFlowDarkColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFFBAC7E0),
    onSecondary = Color(0xFF233046),
    secondaryContainer = Color(0xFF39465D),
    onSecondaryContainer = Color(0xFFDCE4F5),
    tertiary = Color(0xFF8CD3C1),
    onTertiary = Color(0xFF00382D),
    tertiaryContainer = Color(0xFF005142),
    onTertiaryContainer = Color(0xFFC2EFE4),
    background = Color(0xFF101318),
    onBackground = Color(0xFFE2E5EC),
    surface = Color(0xFF101318),
    onSurface = Color(0xFFE2E5EC),
    surfaceVariant = Color(0xFF434955),
    onSurfaceVariant = Color(0xFFC3C9D6),
    surfaceContainerLowest = Color(0xFF0B0E13),
    surfaceContainerLow = Color(0xFF181C22),
    surfaceContainer = Color(0xFF1C2027),
    surfaceContainerHigh = Color(0xFF262B33),
    surfaceContainerHighest = Color(0xFF31363F),
    outline = Color(0xFF8D93A1),
    outlineVariant = Color(0xFF434955),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)
