package fr.plbls.arpente

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val clair = lightColorScheme(
    primary = Color(0xFFB93A16),
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFDCE5DF),
    onSecondaryContainer = Color(0xFF16302B),
    background = Color(0xFFF3F5F2),
    onBackground = Color(0xFF122420),
    surface = Color(0xFFF3F5F2),
    onSurface = Color(0xFF122420),
    onSurfaceVariant = Color(0xFF51635D),
    surfaceContainerHigh = Color.White,
    outlineVariant = Color(0xFFCBD5CF),
    errorContainer = Color(0xFFFBE3B5),
    onErrorContainer = Color(0xFF4A3300),
    error = Color(0xFF9E2A12),
)

private val sombre = darkColorScheme(
    primary = Color(0xFFFF8A61),
    onPrimary = Color(0xFF3A0E00),
    secondaryContainer = Color(0xFF23403A),
    onSecondaryContainer = Color(0xFFE0ECE6),
    background = Color(0xFF0E1916),
    onBackground = Color(0xFFE8EFEB),
    surface = Color(0xFF0E1916),
    onSurface = Color(0xFFE8EFEB),
    onSurfaceVariant = Color(0xFF9DB0A8),
    surfaceContainerHigh = Color(0xFF1B2B27),
    outlineVariant = Color(0xFF2E423C),
    errorContainer = Color(0xFF4F3A08),
    onErrorContainer = Color(0xFFFFE2A6),
    error = Color(0xFFFF9C80),
)

private const val CHIFFRES_FIXES = "tnum"

private val textes = Typography(
    displayLarge = TextStyle(fontSize = 76.sp, lineHeight = 80.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-2).sp, fontFeatureSettings = CHIFFRES_FIXES),
    headlineLarge = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 29.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, fontFeatureSettings = CHIFFRES_FIXES),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = CHIFFRES_FIXES),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = CHIFFRES_FIXES),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontFeatureSettings = CHIFFRES_FIXES),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontFeatureSettings = CHIFFRES_FIXES),
    labelLarge = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun ThemeArpente(contenu: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) sombre else clair,
    typography = textes,
    shapes = Shapes(medium = RoundedCornerShape(10.dp), extraLarge = RoundedCornerShape(16.dp)),
    content = contenu,
)
