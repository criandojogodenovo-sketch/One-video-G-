package com.onevideog.editor.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onevideog.editor.R

/**
 * Tipografia "cartaz" (v0.11.0) — três letras OFFLINE (licença OFL incluída
 * na app em assets/licenses/, ficheiros em res/font/):
 *
 *  - Inter Tight 800     → títulos (display/headline/title).
 *  - Noto Serif Italic   → destaque (ex.: "Evolui." na frase de abertura).
 *  - Noto Sans Mono      → botões, labels e metadados (timecodes incluídos —
 *                          mono = dígitos tabulares por natureza).
 *
 * Corpo de texto (bodyLarge/bodyMedium) mantém a fonte do sistema: leve,
 * renderização nativa por locale. Sem Google Fonts, sem rede, sem novas
 * dependências.
 */

val InterTight = FontFamily(
    Font(R.font.inter_tight_800, weight = FontWeight(800)),
)

val NotoSerifItalicFamily = FontFamily(
    Font(R.font.noto_serif_italic, weight = FontWeight.Normal, style = FontStyle.Italic),
)

val NotoSansMono = FontFamily(
    Font(R.font.noto_sans_mono_regular, weight = FontWeight.Normal),
    Font(R.font.noto_sans_mono_bold, weight = FontWeight.Bold),
)

/** Estilo de destaque em serifa itálica — par com o título que o rodeia. */
val SerifItalic = TextStyle(
    fontFamily = NotoSerifItalicFamily,
    fontStyle = FontStyle.Italic,
)

val OvgTypography = Typography(
    // Títulos — Inter Tight 800 (cartaz).
    displayLarge = TextStyle(
        fontFamily = InterTight,
        fontWeight = FontWeight(800),
        fontSize = 44.sp,
        lineHeight = 46.sp,
        letterSpacing = (-1.0).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = InterTight,
        fontWeight = FontWeight(800),
        fontSize = 38.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = InterTight,
        fontWeight = FontWeight(800),
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = InterTight,
        fontWeight = FontWeight(800),
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = InterTight,
        fontWeight = FontWeight(800),
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = InterTight,
        fontWeight = FontWeight(800),
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.25).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = InterTight,
        fontWeight = FontWeight(800),
        fontSize = 18.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterTight,
        fontWeight = FontWeight(800),
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InterTight,
        fontWeight = FontWeight(800),
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    // Corpo — fonte do sistema.
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.15.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp,
    ),
    // Metadados — mono.
    bodySmall = TextStyle(
        fontFamily = NotoSansMono,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    ),
    // Botões, labels, chips — mono bold.
    labelLarge = TextStyle(
        fontFamily = NotoSansMono,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.3.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = NotoSansMono,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = NotoSansMono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
    ),
)

/**
 * Cantos v0.12.0 (mockup «chama»): 12dp em TODO o sistema (componentes M3
 * incluídos — chips, campos, folhas, diálogos); 20dp fica reservado ao
 * cartão herói do Início ([FlameHeroCard] usa RoundedCornerShape(20.dp)
 * explicitamente).
 */
val OvgShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(20.dp),
)
