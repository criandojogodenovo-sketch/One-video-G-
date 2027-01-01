package com.onevideog.editor.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Non-regression lock para a identidade "chama" (v0.12.0).
 *
 * JUSTIFICAÇÃO DA ACTUALIZAÇÃO: este teste fixava o tema cartaz v0.11.0
 * (escuro #050505), que o mockup APROVADO pelo proprietário substitui. O
 * teste foi reescrito com a MESMA força — todos os slots dos DOIS esquemas
 * fixados ao valor exacto — para os tokens novos; remover qualquer override
 * volta a deixar passar o baseline roxo do M3 e falha aqui.
 *
 * Duas atmosferas, um sistema: ESCURO por defeito (radial #1D1B1A→#0A0909,
 * superfícies #1A1817, linhas #3A3533, texto #FAF8F5, secundário #C9C3BF,
 * destaque #F23A12) e CLARO só nas definições (papel #FAF8F5, texto
 * #111010). Sobre laranja o texto é SEMPRE preto.
 */
class ThemeSchemeTest {

    // ---------------------------------------------------------- shell claro

    @Test
    fun `esquema claro - acento e sobre acento`() {
        assertEquals(Color(0xFFF23A12), PosterLightScheme.primary)
        assertEquals(Color(0xFF111010), PosterLightScheme.onPrimary)
        assertEquals(Color(0xFFF23A12), PosterLightScheme.primaryContainer)
        assertEquals(Color(0xFF111010), PosterLightScheme.onPrimaryContainer)
        assertEquals(Color(0xFFF23A12), PosterLightScheme.inversePrimary)
    }

    @Test
    fun `esquema claro - papel e texto`() {
        assertEquals(Color(0xFFFAF8F5), PosterLightScheme.background)
        assertEquals(Color(0xFF111010), PosterLightScheme.onBackground)
        assertEquals(Color(0xFFFAF8F5), PosterLightScheme.surface)
        assertEquals(Color(0xFF111010), PosterLightScheme.onSurface)
        assertEquals(Color(0xFF4A453D), PosterLightScheme.onSurfaceVariant)
        assertEquals(Color(0xFFC9C3BF), PosterLightScheme.outlineVariant)
        assertEquals(Color(0xFF111010), PosterLightScheme.outline)
        assertEquals(Color(0xFF111010), PosterLightScheme.inverseSurface)
        assertEquals(Color(0xFFFAF8F5), PosterLightScheme.inverseOnSurface)
    }

    @Test
    fun `esquema claro - superfícies sem tint`() {
        assertEquals(PosterLightScheme.surface, PosterLightScheme.surfaceTint)
        assertEquals(Color(0xFFE9E2DE), PosterLightScheme.surfaceDim)
        assertEquals(Color(0xFFFFFFFF), PosterLightScheme.surfaceVariant)
    }

    @Test
    fun `esquema claro - erro legível (branco sobre vermelho escuro)`() {
        assertEquals(Color(0xFFBA1A1A), PosterLightScheme.error)
        assertEquals(Color(0xFFFFFFFF), PosterLightScheme.onError)
    }

    // ---------------------------------------------------------- editor escuro

    @Test
    fun `esquema escuro - acento e sobre acento`() {
        assertEquals(Color(0xFFF23A12), PosterDarkScheme.primary)
        assertEquals(Color(0xFF111010), PosterDarkScheme.onPrimary)
        assertEquals(Color(0xFF111010), PosterDarkScheme.onPrimaryContainer)
    }

    @Test
    fun `esquema escuro - fundo profundo e texto branco quente`() {
        assertEquals(Color(0xFF0A0909), PosterDarkScheme.background)
        assertEquals(Color(0xFFFAF8F5), PosterDarkScheme.onBackground)
        assertEquals(Color(0xFFFAF8F5), PosterDarkScheme.onSurface)
        assertEquals(Color(0xFFC9C3BF), PosterDarkScheme.onSurfaceVariant)
        // v0.12.0: as LINHAS do escuro são #3A3533 (o secundário continua
        // #C9C3BF para TEXTO secundário).
        assertEquals(Color(0xFF3A3533), PosterDarkScheme.outlineVariant)
    }

    @Test
    fun `esquema escuro - superfícies e linhas do tema chama`() {
        assertEquals(Color(0xFF1D1B1A), PosterDarkScheme.surfaceVariant)
        assertEquals(Color(0xFF22201E), PosterDarkScheme.surfaceContainerHigh)
        assertEquals(PosterDarkScheme.surface, PosterDarkScheme.surfaceTint)
        // v0.12.0 (chama): superfície de cartões #1A1817, linhas #3A3533.
        assertEquals(Color(0xFF1A1817), PosterDarkScheme.surface)
        assertEquals(Color(0xFF1A1817), PosterDarkScheme.surfaceContainer)
        assertEquals(Color(0xFF1A1817), PosterDarkScheme.secondaryContainer)
        assertEquals(Color(0xFF3A3533), PosterDarkScheme.outlineVariant)
    }

    @Test
    fun `esquema escuro - erro claro sobre fundo escuro`() {
        assertEquals(Color(0xFFFFB4AB), PosterDarkScheme.error)
        assertEquals(Color(0xFF410002), PosterDarkScheme.onError)
    }

    // ---------------------------------------------------------- tokens crus

    @Test
    fun `tokens canónicos do tema chama`() {
        assertEquals(Color(0xFFF23A12), PosterOrange)
        assertEquals(Color(0xFF111010), PosterInk)
        assertEquals(Color(0xFFFAF8F5), PosterPaper)
        assertEquals(Color(0xFF4A453D), PosterTextSecondary)
        assertEquals(Color(0xFFC9C3BF), PosterLine)
        assertEquals(Color(0xFFE9E2DE), PosterPaperEdge)
        assertEquals(Color(0xFF1D1B1A), PosterEditorTop)
        assertEquals(Color(0xFF0A0909), PosterEditorDeep)
        // v0.12.0: superfície e linhas do escuro.
        assertEquals(Color(0xFF1A1817), PosterSurface)
        assertEquals(Color(0xFF3A3533), PosterSurfaceLine)
    }

    @Test
    fun `cantos 12dp em tudo, 20dp no herói (v0_12_0)`() {
        // OvgShapes expõe 12dp em todos os níveis (o mockup «chama»
        // arredonda cantos); 20dp fica ao nível extraLarge — o reservado ao
        // cartão herói do Início.
        val c12 = androidx.compose.foundation.shape.RoundedCornerShape(
            androidx.compose.ui.unit.Dp(12f)
        )
        val c20 = androidx.compose.foundation.shape.RoundedCornerShape(
            androidx.compose.ui.unit.Dp(20f)
        )
        assertEquals(c12, OvgShapes.extraSmall)
        assertEquals(c12, OvgShapes.small)
        assertEquals(c12, OvgShapes.medium)
        assertEquals(c12, OvgShapes.large)
        assertEquals(c20, OvgShapes.extraLarge)
    }

    @Test
    fun `tipografia offline - três famílias nos papéis certos`() {
        // Inter Tight 800 (títulos), Noto Sans Mono (botões/labels/meta),
        // Noto Serif Italic (destaque); corpo fica no sistema. Pinado ao
        // nível dos papéis — o contrato que os ecrãs usam.
        assertEquals(InterTight, OvgTypography.displayLarge.fontFamily)
        assertEquals(InterTight, OvgTypography.headlineMedium.fontFamily)
        assertEquals(InterTight, OvgTypography.titleMedium.fontFamily)
        assertEquals(NotoSansMono, OvgTypography.labelLarge.fontFamily)
        assertEquals(NotoSansMono, OvgTypography.labelMedium.fontFamily)
        assertEquals(NotoSansMono, OvgTypography.labelSmall.fontFamily)
        assertEquals(NotoSansMono, OvgTypography.bodySmall.fontFamily)
        assertEquals(FontFamily.SansSerif, OvgTypography.bodyLarge.fontFamily)
        assertEquals(NotoSerifItalicFamily, SerifItalic.fontFamily)
        assertEquals(FontStyle.Italic, SerifItalic.fontStyle)
    }
}
