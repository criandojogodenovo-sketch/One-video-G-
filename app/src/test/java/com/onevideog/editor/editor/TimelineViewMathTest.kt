package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.11.1 (BUG 3/BUG 4) — the pure geometry of the timeline view: pegs and
 * labels that FIT short clips/bars (no overlaps), the fixed-cursor scrub
 * pan, and the drag→time delta.
 */
class TimelineViewMathTest {

    // ---- pegs fit the block ----

    @Test
    fun `pegas - largura completa enquanto cabe`() {
        assertEquals(22f, TimelineViewMath.clipPegWidthDp(120f), 0f)
        assertEquals(22f, TimelineViewMath.clipPegWidthDp(52f), 0f) // 2x22+8=52 exacto
    }

    @Test
    fun `pegas - encolhem para caber no bloco curto`() {
        // 56 dp: (56-8)/2 = 24 > 22 → ainda completa.
        assertEquals(22f, TimelineViewMath.clipPegWidthDp(56f), 0f)
        // 40 dp: (40-8)/2 = 16.
        assertEquals(16f, TimelineViewMath.clipPegWidthDp(40f), 0f)
        // 12 dp (o chão): (12-8)/2 = 2 — duas pegas de 2dp + corpo 8dp.
        assertEquals(2f, TimelineViewMath.clipPegWidthDp(12f), 0f)
    }

    @Test
    fun `pegas - nunca se sobrepõem nem invadem o corpo`() {
        for (w in 1..120) {
            val peg = TimelineViewMath.clipPegWidthDp(w.toFloat())
            assertTrue("w=$w peg=$peg", 2 * peg + TimelineViewMath.PEG_BODY_GAP_DP <= w || peg == 0f)
        }
    }

    @Test
    fun `pegas - bloco degenerado sem pegas`() {
        assertEquals(0f, TimelineViewMath.clipPegWidthDp(0f), 0f)
        assertEquals(0f, TimelineViewMath.clipPegWidthDp(-5f), 0f)
        // abaixo do gap: 0 (não negativo).
        assertEquals(0f, TimelineViewMath.clipPegWidthDp(4f), 0f)
    }

    // ---- clip label degrades ----

    @Test
    fun `rotulo - degrada com a largura do bloco`() {
        assertEquals(TimelineViewMath.ClipLabelMode.FULL, TimelineViewMath.clipLabelMode(200f))
        assertEquals(TimelineViewMath.ClipLabelMode.FULL, TimelineViewMath.clipLabelMode(96f))
        assertEquals(
            TimelineViewMath.ClipLabelMode.DURATION_ONLY,
            TimelineViewMath.clipLabelMode(50f),
        )
        assertEquals(
            TimelineViewMath.ClipLabelMode.DURATION_ONLY,
            TimelineViewMath.clipLabelMode(34f),
        )
        assertEquals(TimelineViewMath.ClipLabelMode.HIDDEN, TimelineViewMath.clipLabelMode(33f))
        assertEquals(TimelineViewMath.ClipLabelMode.HIDDEN, TimelineViewMath.clipLabelMode(12f))
    }

    // ---- bar handles fit the bar ----

    @Test
    fun `barras - pegas de trim cabem na barra`() {
        assertEquals(24f, TimelineViewMath.barHandleWidthDp(200f), 0f)
        assertEquals(24f, TimelineViewMath.barHandleWidthDp(54f), 0f) // 2x24+6=54 exacto
        assertEquals(9f, TimelineViewMath.barHandleWidthDp(24f), 0f)
        assertEquals(3f, TimelineViewMath.barHandleWidthDp(12f), 0f)
        assertEquals(0f, TimelineViewMath.barHandleWidthDp(0f), 0f)
    }

    @Test
    fun `barras - pegas nunca se sobrepõem`() {
        for (w in 1..120) {
            val h = TimelineViewMath.barHandleWidthDp(w.toFloat())
            assertTrue("w=$w h=$h", 2 * h + TimelineViewMath.BAR_HANDLE_GAP_DP <= w || h == 0f)
        }
    }

    @Test
    fun `barras - rotulo visivel so com largura legivel`() {
        assertTrue(TimelineViewMath.barLabelVisible(120f))
        assertTrue(TimelineViewMath.barLabelVisible(48f))
        assertFalse(TimelineViewMath.barLabelVisible(47f))
        assertFalse(TimelineViewMath.barLabelVisible(10f))
    }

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
