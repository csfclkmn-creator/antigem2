package ai.antigem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.TextStyles

// Set of Material typography styles to start with
val Typography =
  Typography(
    bodyLarge =
      TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
      )
    /* Other default text styles to override
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
    */
  )

/** Apply one family to the app UI while preserving the existing weights and metrics. */
internal fun appTypography(f: FontFamily): Typography {
    val base = ai.antigem.theme.Typography
    if (f == FontFamily.Default) return base
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = f),
        displayMedium = base.displayMedium.copy(fontFamily = f),
        displaySmall = base.displaySmall.copy(fontFamily = f),
        headlineLarge = base.headlineLarge.copy(fontFamily = f),
        headlineMedium = base.headlineMedium.copy(fontFamily = f),
        headlineSmall = base.headlineSmall.copy(fontFamily = f),
        titleLarge = base.titleLarge.copy(fontFamily = f),
        titleMedium = base.titleMedium.copy(fontFamily = f),
        titleSmall = base.titleSmall.copy(fontFamily = f),
        bodyLarge = base.bodyLarge.copy(fontFamily = f),
        bodyMedium = base.bodyMedium.copy(fontFamily = f),
        bodySmall = base.bodySmall.copy(fontFamily = f),
        labelLarge = base.labelLarge.copy(fontFamily = f),
        labelMedium = base.labelMedium.copy(fontFamily = f),
        labelSmall = base.labelSmall.copy(fontFamily = f)
    )
}


/** Miuix owns the collapsing bars and its own default text styles. */
internal fun TextStyles.withAppFont(f: FontFamily): TextStyles = copy(
    main = main.copy(fontFamily = f),
    paragraph = paragraph.copy(fontFamily = f),
    body1 = body1.copy(fontFamily = f),
    body2 = body2.copy(fontFamily = f),
    button = button.copy(fontFamily = f),
    footnote1 = footnote1.copy(fontFamily = f),
    footnote2 = footnote2.copy(fontFamily = f),
    headline1 = headline1.copy(fontFamily = f),
    headline2 = headline2.copy(fontFamily = f),
    subtitle = subtitle.copy(fontFamily = f),
    title1 = title1.copy(fontFamily = f),
    title2 = title2.copy(fontFamily = f),
    title3 = title3.copy(fontFamily = f),
    title4 = title4.copy(fontFamily = f)
)
