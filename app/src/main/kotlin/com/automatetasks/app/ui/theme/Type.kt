package com.automatetasks.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.automatetasks.app.R

val TabularNumStyle = TextStyle(fontFeatureSettings = "tnum")

fun TextStyle.withTabularNums(): TextStyle = copy(fontFeatureSettings = "tnum")

@OptIn(ExperimentalTextApi::class)
val MuseoSansRoundedFamily = FontFamily(
  Font(
    resId = R.font.museo_sans_rounded,
    weight = FontWeight.Normal,
    variationSettings = FontVariation.Settings(FontVariation.weight(400)),
  ),
  Font(
    resId = R.font.museo_sans_rounded,
    weight = FontWeight.Medium,
    variationSettings = FontVariation.Settings(FontVariation.weight(500)),
  ),
  Font(
    resId = R.font.museo_sans_rounded,
    weight = FontWeight.SemiBold,
    variationSettings = FontVariation.Settings(FontVariation.weight(600)),
  ),
  Font(
    resId = R.font.museo_sans_rounded,
    weight = FontWeight.Bold,
    variationSettings = FontVariation.Settings(FontVariation.weight(700)),
  ),
)

/**
 * Uses uniform `sp` units for all `letterSpacing` values so Material 3 `TextStyle.lerp`
 * (used by animated `OutlinedTextField` labels) never mixes `Sp` and `Em`.
 */
fun buildAutomateTypography(isRtl: Boolean): Typography {
  fun lineHeight(base: TextUnit, rtlBoostSp: Float): TextUnit =
    if (isRtl) (base.value + rtlBoostSp).sp else base

  return Typography(
    displayLarge =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = lineHeight(42.sp, 6f),
        letterSpacing = (-0.5).sp,
      ),
    displayMedium =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = lineHeight(36.sp, 5f),
        letterSpacing = (-0.4).sp,
      ),
    displaySmall =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = lineHeight(32.sp, 5f),
        letterSpacing = (-0.35).sp,
      ),
    headlineLarge =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = lineHeight(30.sp, 4f),
        letterSpacing = (-0.3).sp,
      ),
    headlineMedium =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = lineHeight(26.sp, 4f),
        letterSpacing = (-0.25).sp,
      ),
    headlineSmall =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = lineHeight(24.sp, 4f),
        letterSpacing = (-0.2).sp,
      ),
    titleLarge =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = lineHeight(24.sp, 4f),
        letterSpacing = (-0.15).sp,
      ),
    titleMedium =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = lineHeight(22.sp, 4f),
        letterSpacing = 0.sp,
      ),
    titleSmall =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = lineHeight(20.sp, 3f),
        letterSpacing = 0.sp,
      ),
    bodyLarge =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = lineHeight(22.sp, 4f),
        letterSpacing = 0.sp,
      ),
    bodyMedium =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = lineHeight(20.sp, 4f),
        letterSpacing = 0.sp,
      ),
    bodySmall =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = lineHeight(16.sp, 3f),
        letterSpacing = 0.1.sp,
      ),
    labelLarge =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = lineHeight(20.sp, 3f),
        letterSpacing = 0.sp,
      ),
    labelMedium =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = lineHeight(16.sp, 3f),
        letterSpacing = 0.1.sp,
      ),
    labelSmall =
      TextStyle(
        fontFamily = MuseoSansRoundedFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = lineHeight(14.sp, 2f),
        letterSpacing = 0.1.sp,
      ),
  )
}
