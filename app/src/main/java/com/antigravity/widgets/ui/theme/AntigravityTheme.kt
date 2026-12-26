package com.antigravity.widgets.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val AntigravityDarkScheme = darkColorScheme(
    primary = Color(0xFF7CAEFF),
    onPrimary = Color(0xFF061B3A),
    primaryContainer = Color(0xFF1A3158),
    onPrimaryContainer = Color(0xFFD9E8FF),
    secondary = Color(0xFFA7B8D6),
    onSecondary = Color(0xFF142134),
    secondaryContainer = Color(0xFF202837),
    onSecondaryContainer = Color(0xFFDCE5F5),
    tertiary = Color(0xFF6EE7B7),
    background = Color(0xFF0B0E14),
    onBackground = Color(0xFFF2F5FA),
    surface = Color(0xFF121620),
    onSurface = Color(0xFFF2F5FA),
    surfaceVariant = Color(0xFF1B2130),
    onSurfaceVariant = Color(0xFF98A3B8),
    outline = Color(0xFF2B3447),
    outlineVariant = Color(0xFF1E2534),
    error = Color(0xFFFF7B7B)
)

private val AntigravityLightScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF0D2A63),
    secondary = Color(0xFF475569),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8EEF7),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF059669),
    background = Color(0xFFF5F7FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEDF1F8),
    onSurfaceVariant = Color(0xFF5A657A),
    outline = Color(0xFFD8E0EE),
    outlineVariant = Color(0xFFE8EDF6),
    error = Color(0xFFDC2626)
)

private val AntigravityTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    )
)

@Composable
fun AntigravityTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> AntigravityDarkScheme
        else -> AntigravityLightScheme
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = AntigravityTypography,
        content = content
    )
}
