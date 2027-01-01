package com.onevideog.editor.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * NOVO (v0.11.0, regra do cartaz): contraste WCAG 2.1 de TODOS os pares
 * texto/fundo realmente usados na identidade — normal text ≥ 4.5:1; componentes
 * gráficos (playhead, chips, estados activos) ≥ 3:1.
 *
 * Documenta ainda a proibição "texto laranja pequeno em fundo claro": o
 * laranja #F23A12 sobre o papel não atinge 4.5:1 — por isso o laranja é
 * reservado a acções primárias (com texto PRETO por cima) e a elementos
 * gráficos, nunca a texto pequeno sobre claro.
 */
class WcagContrastTest {

    // WCAG 2.1 — luminância relativa (https://www.w3.org/TR/WCAG21/#dfn-relative-luminance)
    private fun channel(c: Float): Double {
        val v = c.toDouble()
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double {
        val argb = color.toArgb()
        val r = ((argb shr 16) and 0xFF) / 255.0
        val g = ((argb shr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        return 0.2126 * channel(r.toFloat()) +
            0.7152 * channel(g.toFloat()) +
            0.0722 * channel(b.toFloat())
    }

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun assertText(a: Color, b: Color, pair: String) {
        val r = ratio(a, b)
        assertTrue(
            "TEXTO $pair tem contraste $r — mínimo WCAG AA 4.5:1",
            r >= 4.5,
        )
    }

    private fun assertGraphic(a: Color, b: Color, pair: String) {
        val r = ratio(a, b)
        assertTrue(
            "COMPONENTE $pair tem contraste $r — mínimo WCAG 1.4.11 3:1",
            r >= 3.0,
        )
    }

    // ------------------------------------------------ shell claro (papel)

    @Test
    fun `claro - texto preto sobre papel e vinheta`() {
        assertText(PosterInk, PosterPaper, "preto sobre #FAF8F5")
        assertText(PosterInk, Color(0xFFFFFFFF), "preto sobre centro da vinheta")
        assertText(PosterInk, PosterPaperEdge, "preto sobre borda da vinheta")
    }

    @Test
    fun `claro - texto secundário sobre papel e vinheta`() {
        assertText(PosterTextSecondary, PosterPaper, "secundário #4A453D sobre #FAF8F5")
        assertText(PosterTextSecondary, Color(0xFFFFFFFF), "secundário sobre centro da vinheta")
        assertText(PosterTextSecondary, PosterPaperEdge, "secundário sobre borda da vinheta")
    }

    @Test
    fun `claro - erro legível`() {
        assertText(Color(0xFFFFFFFF), Color(0xFFBA1A1A), "branco sobre vermelho do erro")
    }

    // ------------------------------------------------ editor escuro

    @Test
    fun `escuro - texto branco quente sobre fundos do editor`() {
        assertText(PosterPaper, PosterEditorDeep, "#FAF8F5 sobre #0A0909")
        assertText(PosterPaper, PosterEditorTop, "#FAF8F5 sobre #1D1B1A")
        assertText(PosterPaper, Color(0xFF1A1817), "#FAF8F5 sobre superfície")
        assertText(PosterPaper, Color(0xFF2A2725), "#FAF8F5 sobre surfaceHighest")
    }

    @Test
    fun `escuro - secundário #C9C3BF sobre fundos do editor`() {
        assertText(PosterLine, PosterEditorDeep, "secundário sobre #0A0909")
        assertText(PosterLine, PosterEditorTop, "secundário sobre #1D1B1A")
        assertText(PosterLine, Color(0xFF1A1817), "secundário sobre superfície")
        assertText(PosterLine, Color(0xFF2A2725), "secundário sobre surfaceHighest")
    }

    @Test
    fun `escuro - erro legível`() {
        assertText(Color(0xFFFFB4AB), PosterEditorDeep, "erro claro sobre #0A0909")
        assertText(Color(0xFFFFB4AB), Color(0xFF1A1817), "erro claro sobre superfície")
    }

    // ------------------------------------------------ sobre laranja

    @Test
    fun `sobre laranja o texto é preto e legível`() {
        assertText(PosterInk, PosterOrange, "preto #111010 sobre laranja #F23A12")
    }

    @Test
    fun `laranja pequeno sobre claro é proibido - contraste insuficiente documentado`() {
        // A razão da regra: 4.5:1 não é atingível com o laranja do cartaz
        // sobre papel. Se um dia este teste falhar porque o laranja mudou,
        // a regra de design tem de ser reavaliada — nunca ignorada.
        val r = ratio(PosterOrange, PosterPaper)
        assertTrue(
            "laranja sobre papel passou a $r (≥4.5) — a proibição de texto " +
                "laranja pequeno em fundo claro deixa de fazer sentido; " +
                "actualizar a regra no DESIGN_SPEC_v1.md",
            r < 4.5,
        )
    }

    // ------------------------------------------------ componentes gráficos

    @Test
    fun `componentes - laranja visível sobre todos os fundos`() {
        // playhead, chips seleccionados, estados activos, slider
        assertGraphic(PosterOrange, PosterPaper, "laranja sobre papel")
        assertGraphic(PosterOrange, Color(0xFFFFFFFF), "laranja sobre centro da vinheta")
        assertGraphic(PosterOrange, PosterPaperEdge, "laranja sobre borda da vinheta")
        assertGraphic(PosterOrange, PosterEditorDeep, "laranja sobre #0A0909")
        assertGraphic(PosterOrange, Color(0xFF1A1817), "laranja sobre superfície")
        assertGraphic(PosterOrange, PosterEditorTop, "laranja sobre #1D1B1A")
    }

    @Test
    fun `componentes - contornos e estados visíveis`() {
        // Contornos de componentes interactivos: preto sobre papel (claro),
        // laranja sobre os fundos (activo/playhead/slider).
        assertGraphic(PosterInk, PosterPaper, "contorno preto sobre papel")
        assertGraphic(PosterInk, PosterPaperEdge, "contorno preto sobre borda da vinheta")
        // NOTA: as hairlines #C9C3BF (separadores de lista, contorno da
        // timeline) são ELEMENTOS DECORATIVOS do cartaz aprovado — o WCAG
        // 1.4.11 exige 3:1 para limites de COMPONENTES interactivos, não
        // para separadores decorativos. Os limites interactivos (botões,
        // chips, inputs) usam o contorno preto/papel acima.
    }
}
