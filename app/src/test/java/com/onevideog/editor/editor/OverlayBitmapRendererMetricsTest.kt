package com.onevideog.editor.editor

import com.onevideog.editor.data.OverlayItem
import com.onevideog.editor.data.OverlayKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.11.1 (BUG 7 — «texto redimensionado junta-se numa linha»): the wrap
 * basis is FONT-PROPORTIONAL, so the greedy word wrap (and with it the block
 * geometry) is INVARIANT under a font resize. The legacy bug: the wrap width
 * was a FIXED 1693.44 px whatever the font — shrinking the size re-wrapped
 * the same text at the same pixel budget with a smaller font, lines MERGED
 * into one and the block aspect jumped (which also broke the size slider's
 * scale compensation).
 */
class OverlayBitmapRendererMetricsTest {

    private fun overlay(sizeFrac: Float) = OverlayItem(
        id = "t1",
        kind = OverlayKind.TEXT,
        text = "um texto suficiente para embrulhar em várias linhas",
        sizeFrac = sizeFrac,
    )

    @Test
    fun `a base de wrap no tamanho por omissao e a constante legada`() {
        // Exactamente o valor fixo pré-v0.11.1: (1920×0.9)=1728 → ×0.98.
        val m = OverlayBitmapRenderer.textMetrics(overlay(OverlayBitmapRenderer.DEFAULT_TEXT_SIZE_FRAC))
        assertEquals(1728f * 0.98f, m.wrapMaxWidth, 0.01f)
    }

    @Test
    fun `a base de wrap escala com a fonte`() {
        val half = OverlayBitmapRenderer.textMetrics(overlay(0.035f))
        val full = OverlayBitmapRenderer.textMetrics(overlay(0.07f))
        val double = OverlayBitmapRenderer.textMetrics(overlay(0.14f))
        assertEquals(2f, double.wrapMaxWidth / full.wrapMaxWidth, 0.01f)
        assertEquals(0.5f, half.wrapMaxWidth / full.wrapMaxWidth, 0.01f)
        // wrapBasisPx em si: proporcional e sem degenerar.
        assertEquals(
            OverlayBitmapRenderer.wrapBasisPx(75.6f) * 2f,
            OverlayBitmapRenderer.wrapBasisPx(151.2f),
            0.01f,
        )
    }

    @Test
    fun `redimensionar nao re-embrulha - a estrutura de linhas e invariante`() {
        // O medidor ESCALA COM A FONTE (é o mesmo texto medido à fonte nova):
        // fonte 37.8 px ↔ 2.5 px/char; fonte 151.2 px ↔ 10 px/char (4x).
        // O orçamento de wrap também escala 4x — a decisão greedy (que palavra
        // entra em que linha) é IDÊNTICA nos dois tamanhos.
        val measurerSmall: (String) -> Float = { it.length * 2.5f }
        val measurerBig: (String) -> Float = { it.length * 10f }
        val small = OverlayBitmapRenderer.textMetrics(overlay(0.035f))
        val big = OverlayBitmapRenderer.textMetrics(overlay(0.14f))
        val text = (1..60).joinToString(" ") { "word%02d".format(it) }
        val linesSmall = OverlayBitmapRenderer.wrapTextLines(text, small.wrapMaxWidth, measurerSmall)
        val linesBig = OverlayBitmapRenderer.wrapTextLines(text, big.wrapMaxWidth, measurerBig)
        assertEquals(linesSmall, linesBig)
        assertTrue(linesSmall.size > 1) // realmente multi-linha
    }

    @Test
    fun `com a base fixa antiga o texto JUNTAVA numa linha ao encolher - a causa`() {
        // Demonstração da causa do BUG 7: com o orçamento FIXO legado
        // (1693.44 px), o mesmo texto medido à fonte MENOR (2.5 px/char)
        // cabe TODO numa linha (junta-se) — o aspecto do bloco salta e o
        // slider de tamanho sobre-encolhe o texto. Com a base proporcional
        // (métrica do sizeFrac 0.035) a estrutura mantém-se multi-linha.
        val text = (1..60).joinToString(" ") { "word%02d".format(it) }
        val measurerAtBigFont: (String) -> Float = { it.length * 10f }
        val measurerAtSmallFont: (String) -> Float = { it.length * 2.5f }
        // Na fonte de referência (sizeFrac 0.07 → 5 px/char) o texto é
        // multi-linha no orçamento legado:
        val atReference = OverlayBitmapRenderer.wrapTextLines(
            text, 1693.44f, { it.length * 5f },
        )
        assertTrue(atReference.size > 1)
        // LEGADO, fonte menor: orçamento fixo, medidor menor → UMA linha.
        val legacyShrunk = OverlayBitmapRenderer.wrapTextLines(
            text, 1693.44f, measurerAtSmallFont,
        )
        assertEquals(1, legacyShrunk.size) // «junta-se numa linha»
        // FIXO, fonte maior: medidor maior → ainda mais linhas (drift
        // contrário — o redimensionamento re-embrulhava em AMBAS as
        // direcções).
        val legacyGrown = OverlayBitmapRenderer.wrapTextLines(
            text, 1693.44f, measurerAtBigFont,
        )
        assertTrue(legacyGrown.size > atReference.size)
        // COM A BASE PROPORCIONAL: a fonte menor mantém a MESMA estrutura
        // da referência (a linha nunca se junta).
        val proportionalSmall = OverlayBitmapRenderer.wrapTextLines(
            text,
            OverlayBitmapRenderer.textMetrics(overlay(0.035f)).wrapMaxWidth,
            measurerAtSmallFont,
        )
        assertEquals(atReference, proportionalSmall)
    }
}
