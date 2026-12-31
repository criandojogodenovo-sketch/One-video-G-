package com.onevideog.editor.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Non-regression lock para a identidade "cartaz" (v0.11.0).
 *
 * JUSTIFICAÇÃO DA ACTUALIZAÇÃO: este teste fixava o tema escuro
 * grafite/laranja-glazed do v0.9.3 (#FF7A00, #12141A, #ECEBF0, …), que o
 * redesign cartaz APROVADO pelo proprietário substitui. O teste foi
 * reescrito com a MESMA força — todos os slots dos DOIS esquemas fixados ao
 * valor exacto — para os tokens novos; remover qualquer override volta a
 * deixar passar o baseline roxo do M3 e falha aqui.
 *
 * Duas atmosferas, um sistema: shell claro (papel #FAF8F5, texto #111010) e
 * editor escuro (radial #1D1B1A→#050505, texto #FAF8F5). Acento laranja
 * #F23A12; sobre laranja o texto é SEMPRE preto.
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
        assertEquals(Color(0xFF050505), PosterDarkScheme.background)
        assertEquals(Color(0xFFFAF8F5), PosterDarkScheme.onBackground)
        assertEquals(Color(0xFFFAF8F5), PosterDarkScheme.onSurface)
        assertEquals(Color(0xFFC9C3BF), PosterDarkScheme.onSurfaceVariant)
        assertEquals(Color(0xFFC9C3BF), PosterDarkScheme.outlineVariant)
    }

    @Test
    fun `esquema escuro - superfícies do editor`() {
        assertEquals(Color(0xFF1D1B1A), PosterDarkScheme.surfaceVariant)
        assertEquals(Color(0xFF1D1B1A), PosterDarkScheme.surfaceContainerHigh)
        assertEquals(PosterDarkScheme.surfaceVariant, PosterDarkScheme.surfaceTint)
        assertEquals(Color(0xFF141312), PosterDarkScheme.surfaceContainer)
    }

    @Test
    fun `esquema escuro - erro claro sobre fundo escuro`() {
        assertEquals(Color(0xFFFFB4AB), PosterDarkScheme.error)
        assertEquals(Color(0xFF410002), PosterDarkScheme.onError)
    }

    // ---------------------------------------------------------- tokens crus

    @Test
    fun `tokens canónicos do cartaz`() {
        assertEquals(Color(0xFFF23A12), PosterOrange)
        assertEquals(Color(0xFF111010), PosterInk)
        assertEquals(Color(0xFFFAF8F5), PosterPaper)
        assertEquals(Color(0xFF4A453D), PosterTextSecondary)
        assertEquals(Color(0xFFC9C3BF), PosterLine)
        assertEquals(Color(0xFFE9E2DE), PosterPaperEdge)
        assertEquals(Color(0xFF1D1B1A), PosterEditorTop)
        assertEquals(Color(0xFF050505), PosterEditorDeep)
    }

    @Test
    fun `cantos rectos em todas as formas`() {
        // OvgShapes expõe canto 0 em todos os níveis (RoundedCornerShape(0.dp)
        // — o Shapes do M3 exige CornerBasedShape e 0dp É o canto recto
        // canónico) — nenhum componente M3 arredonda cantos por defeito.
        val recto = androidx.compose.foundation.shape.RoundedCornerShape(
            androidx.compose.ui.unit.Dp(0f)
        )
        assertEquals(recto, OvgShapes.extraSmall)
        assertEquals(recto, OvgShapes.small)
        assertEquals(recto, OvgShapes.medium)
        assertEquals(recto, OvgShapes.large)
        assertEquals(recto, OvgShapes.extraLarge)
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
