// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Brand palette (from the FBAu logo)
val BrandNavy = Color(0xFF0B2D6B)
val BrandYellow = Color(0xFFFFC20E)
val BrandOrange = Color(0xFFF28C00)
val AlarmRed = Color(0xFFD32F2F)

private val LightColors = lightColorScheme(
    primary = BrandNavy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E2FF),
    onPrimaryContainer = BrandNavy,
    secondary = BrandYellow,
    onSecondary = BrandNavy,
    secondaryContainer = Color(0xFFFFE8A3),
    onSecondaryContainer = Color(0xFF3A2C00),
    tertiary = BrandOrange,
    onTertiary = Color.White,
    error = AlarmRed,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = BrandYellow,
    onPrimary = BrandNavy,
    primaryContainer = Color(0xFF1E3F82),
    onPrimaryContainer = Color(0xFFD6E2FF),
    secondary = Color(0xFFAFC6FF),
    onSecondary = BrandNavy,
    tertiary = Color(0xFFFFB866),
    onTertiary = Color(0xFF3A2000),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF5A0000),
    background = Color(0xFF0E1726),
    onBackground = Color(0xFFE3E8F2),
    surface = Color(0xFF0E1726),
    onSurface = Color(0xFFE3E8F2),
    surfaceVariant = Color(0xFF26324A),
    onSurfaceVariant = Color(0xFFC3CAD9)
)

@Composable
fun FBAuditorTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
