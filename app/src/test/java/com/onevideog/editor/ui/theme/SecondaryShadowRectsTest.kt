package com.onevideog.editor.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.11.1 (BUG 2 — «a sombra aparece através do fundo»): a sombra sólida
 * do botão secundário é o rectângulo deslocado MENOS a face transparente —
 * dois rectângulos disjuntos que cobrem exactamente a região fora da face.
 * JVM-testa a cobertura (cada ponto da sombra fora da face aparece uma e só
 * uma vez) e a separação (nada dentro da face — o fundo do botão fica
 * limpo).
 */
class SecondaryShadowRectsTest {

    private fun coversPoint(rect: ShadowRect, x: Float, y: Float): Boolean =
        x >= rect.topLeft.x && x < rect.topLeft.x + rect.size.width &&
            y >= rect.topLeft.y && y < rect.topLeft.y + rect.size.height

    @Test
    fun `a sombra cobre exactamente o rectangulo deslocado fora da face`() {
        val w = 200f
        val h = 48f
        val s = 6f
        val rects = secondaryShadowRects(w, h, s)
        assertEquals(2, rects.size)
        // Amostra uma grelha de pontos: todo o ponto da sombra deslocada
        // (face deslocada por (s, s)) está em ALGUM tira…
        var covered = 0
        var total = 0
        for (i in 0..40) {
            for (j in 0..10) {
                val x = (i / 40f) * (w + s)
                val y = (j / 10f) * (h + s)
                val inShadow = x >= s && x < w + s && y >= s && y < h + s
                val outsideFace = x >= w || y >= h
                if (inShadow && outsideFace) {
                    total++
                    if (rects.any { coversPoint(it, x, y) }) covered++
                }
                if (inShadow && !outsideFace) {
                    // Dentro da face NÃO pode haver tira nenhuma.
                    assertTrue(
                        "ponto ($x, $y) dentro da face não pode ter sombra",
                        rects.none { coversPoint(it, x, y) },
                    )
                }
            }
        }
        assertEquals(total, covered)
    }

    @Test
    fun `as duas tiras sao disjuntas - sem dupla composicao do alpha`() {
        val rects = secondaryShadowRects(100f, 48f, 5f)
        val (a, b) = rects.toList()
        // Intersecção vazia em y: a tira direita vive em y∈[s, h]; a de baixo
        // em y∈[h, h+s].
        assertTrue(a.topLeft.y + a.size.height <= b.topLeft.y)
    }

    @Test
    fun `sem offset ou sem face nao ha sombra`() {
        assertTrue(secondaryShadowRects(100f, 48f, 0f).isEmpty())
        assertTrue(secondaryShadowRects(0f, 48f, 5f).isEmpty())
        assertTrue(secondaryShadowRects(100f, 0f, 5f).isEmpty())
    }

    @Test
    fun `face mais estreita que o offset - as tiras nao invertem`() {
        // Face 4px, sombra 5px: as tiras continuam geometria válida
        // (larguras/alturas >= 0) e fora da face.
        val rects = secondaryShadowRects(4f, 4f, 5f)
        assertEquals(2, rects.size)
        assertTrue(rects.none { it.size.width < 0f || it.size.height < 0f })
        assertTrue(rects.none { coversPoint(it, 1f, 1f) }) // centro da face
    }
}
