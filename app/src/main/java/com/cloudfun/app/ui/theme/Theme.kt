package com.cloudfun.app.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.cloudfun.app.R

val Deepslate = Color(0xFF0E1312)
val CardDark = Color(0xFF17201E)
val CardLight = Color(0xFF1D2926)
val Emerald = Color(0xFF00E5A3)
val Diamond = Color(0xFF29D3FF)
val Redstone = Color(0xFFFF4D5A)
val Gold = Color(0xFFFFC83D)
val Outline = Color(0xFF3A4B46)
val TextMain = Color(0xFFE6F2EE)
val TextMuted = Color(0xFF94AAA3)

private val Colors = darkColorScheme(
    primary = Emerald,
    onPrimary = Deepslate,
    primaryContainer = Color(0xFF0C4A38),
    onPrimaryContainer = Emerald,
    secondary = Diamond,
    onSecondary = Deepslate,
    secondaryContainer = CardLight,
    onSecondaryContainer = TextMain,
    tertiary = Gold,
    error = Redstone,
    background = Deepslate,
    onBackground = TextMain,
    surface = CardDark,
    onSurface = TextMain,
    surfaceVariant = CardLight,
    onSurfaceVariant = TextMuted,
    surfaceContainer = CardDark,
    surfaceContainerHigh = CardLight,
    outline = Outline
)

@OptIn(ExperimentalTextApi::class)
private fun pixelFont(weight: FontWeight) = Font(
    R.font.pixelify,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
)

@Composable
fun CloudFunTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val family = remember {
        val available = runCatching { ResourcesCompat.getFont(context, R.font.pixelify) }.getOrNull() != null
        if (available) {
            FontFamily(pixelFont(FontWeight.Normal), pixelFont(FontWeight.Medium), pixelFont(FontWeight.Bold))
        } else {
            FontFamily.SansSerif
        }
    }
    val base = Typography()
    val typography = Typography(
        displaySmall = base.displaySmall.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        headlineSmall = base.headlineSmall.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family)
    )
    val shapes = Shapes(
        extraSmall = CutCornerShape(0.dp),
        small = CutCornerShape(0.dp),
        medium = CutCornerShape(0.dp),
        large = CutCornerShape(0.dp),
        extraLarge = CutCornerShape(0.dp)
    )
    MaterialTheme(colorScheme = Colors, typography = typography, shapes = shapes, content = content)
}
