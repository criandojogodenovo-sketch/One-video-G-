package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.11.1 (BUG 4) — the pure pan math of the timeline's fixed-cursor scrub:
 * the content pan, the viewport start, and the drag→time delta.
 */
class TimelineViewMathTest {

    // ---- fixed-cursor scrub (BUG 4) ----

    @Test
    fun `cursor fixo - o pan centra o playhead na viewport`() {
        // viewport 1000px, playhead em 3000px de conteúdo: pan = 500-3000.
        assertEquals(-2500f, TimelineViewMath.contentPanPx(1000f, 3000f), 1e-3f)
        // O playhead no ecrã: pan + playheadPx = centro.
        assertEquals(
            1000f / 2f,
            TimelineViewMath.contentPanPx(1000f, 3000f) + 3000f,
            1e-3f,
        )
    }

    @Test
    fun `cursor fixo - o comeco da viewport em coordenadas de conteudo`() {
        assertEquals(2500f, TimelineViewMath.viewportStartPx(1000f, 3000f), 1e-3f)
        // Simétrico do pan: -pan == viewportStart.
        assertEquals(
            -TimelineViewMath.contentPanPx(1000f, 3000f),
            TimelineViewMath.viewportStartPx(1000f, 3000f),
            1e-3f,
        )
    }

    @Test
    fun `arrasto - a fita segue o dedo, o tempo anda ao contrario`() {
        // 21.8 ms/px: arrastar para a DIREITA (+10px) recua o tempo 218ms.
        assertEquals(-218L, TimelineViewMath.dragDeltaMs(10f, 21.8f))
        // Arrastar para a ESQUERDA avança.
        assertEquals(218L, TimelineViewMath.dragDeltaMs(-10f, 21.8f))
        assertEquals(0L, TimelineViewMath.dragDeltaMs(0f, 21.8f))
    }
}
