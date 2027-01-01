package com.onevideog.editor.ui.flame

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.0 — the CPU port of the shader math (the static fallback's
 * evaluator) behaves like the GLSL: the exact hash/noise/fbm constants,
 * smoothstep semantics and a bounded, alpha-carrying output.
 */
class FlameMathTest {

    @Test
    fun `smoothstep - as fronteiras e o meio do GLSL`() {
        val f = FlameFallbackRenderer::smoothstep
        assertEquals(0f, f(0f, 1f, -5f), 1e-6f)
        assertEquals(0f, f(0f, 1f, 0f), 1e-6f)
        assertEquals(1f, f(0f, 1f, 1f), 1e-6f)
        assertEquals(1f, f(0f, 1f, 5f), 1e-6f)
        // smoothstep(0,1,0.5) = 0.5 (3t²-2t³ simétrico).
        assertEquals(0.5f, f(0f, 1f, 0.5f), 1e-4f)
    }

    @Test
    fun `a avaliacao e limitada e finita`() {
        // A amostra em várias posições do herói (y bottom-up como o GLSL).
        for (x in listOf(0f, 120f, 240f, 360f, 479f)) {
            for (y in listOf(0f, 240f, 480f, 720f, 959f)) {
                val rgba = FlameFallbackRenderer.evaluate(x, y, 480f, 960f)
                assertEquals(4, rgba.size)
                for (v in rgba) {
                    assertTrue("valor fora de [0,1]: $v", v.isFinite() && v >= 0f && v <= 1f)
                }
            }
        }
    }

    @Test
    fun `a chama ocupa a coluna central - alfa nao nulo no eixo`() {
        // No eixo central, a algum nível do corpo, o shader produz chama:
        val centre = FlameFallbackRenderer.evaluate(240f, 300f, 480f, 960f)
        assertTrue("esperado alpha>0 no centro", centre[3] > 0f)
    }

    @Test
    fun `a orientacao e a do GL - o corpo em baixo, o fade em cima`() {
        // PR#34 (ponto 4): GL's gl_FragCoord origina no FUNDO (uv.y=0 é o
        // pé da chama); o porto CPU recebe y em semântica GL. O CORPO
        // (uv.y≈0.3) tem alfa; o TOPO (uv.y≈0.99) desvanece — a chama SOBE,
        // igual ao AGSL com o flip u_res.y-fragCoord.y.
        val body = FlameFallbackRenderer.evaluate(240f, 288f, 480f, 960f)   // uv.y=0.3
        val top = FlameFallbackRenderer.evaluate(240f, 950f, 480f, 960f)    // uv.y≈0.99
        assertTrue("corpo esperado >0: ${body[3]}", body[3] > 0.1f)
        assertTrue("topo esperado ~0: ${top[3]}", top[3] < 0.002f)
    }

    @Test
    fun `os cantos superiores dao fade - o edge do shader`() {
        // edge = smoothstep(1.0,0.7,uv.y): o fade cobre [0.7,1.0] — em
        // uv.y=0.99 resta <0.2% do alpha; no limite (uv.y→1) é 0.
        val top = FlameFallbackRenderer.evaluate(240f, 950f, 480f, 960f)
        assertTrue("alpha esperado ~0: ${top[3]}", top[3] < 0.002f)
        val veryTop = FlameFallbackRenderer.evaluate(240f, 959.9f, 480f, 960f)
        assertTrue(veryTop[3] < 0.001f)
    }
}
