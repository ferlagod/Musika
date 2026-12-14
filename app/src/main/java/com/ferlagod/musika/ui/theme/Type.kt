package com.ferlagod.musika.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ferlagod.musika.R

@OptIn(ExperimentalTextApi::class)
val MusikaFontFamily: FontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.plus_jakarta_sans, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
    Font(R.font.plus_jakarta_sans, FontWeight.Black, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
)

private val base = Typography()

/** Tipografía propia (Plus Jakarta Sans): titulares firmes y lectura limpia en toda la app. */
val Typography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    displayMedium = base.displayMedium.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    displaySmall = base.displaySmall.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
    headlineLarge = base.headlineLarge.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineMedium = base.headlineMedium.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    headlineSmall = base.headlineSmall.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 29.sp, letterSpacing = (-0.2).sp),
    titleLarge = base.titleLarge.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.Bold, fontSize = 21.sp, letterSpacing = (-0.15).sp),
    titleMedium = base.titleMedium.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = MusikaFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.5.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    bodyMedium = base.bodyMedium.copy(fontFamily = MusikaFontFamily, letterSpacing = 0.1.sp),
    bodySmall = base.bodySmall.copy(fontFamily = MusikaFontFamily, fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.1.sp),
    labelLarge = base.labelLarge.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.Medium),
    labelSmall = base.labelSmall.copy(fontFamily = MusikaFontFamily, fontWeight = FontWeight.Medium),
)

/**
 * Números tabulares (todas las cifras igual de anchas): tiempos, duraciones y contadores no
 * «bailan» al cambiar de valor.
 */
val TextStyle.tabular: TextStyle get() = copy(fontFeatureSettings = "tnum")
