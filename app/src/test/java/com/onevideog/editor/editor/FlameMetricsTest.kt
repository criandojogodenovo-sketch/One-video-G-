package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.0 — the pure frame-time metrics of the flame shader session
 * («medir o desempenho»).
 */
class FlameMetricsTest {

    @Test
    fun `janela vazia - zeros limpos`() {
        val m = FlameMetrics()
        assertEquals(0.0, m.avgFrameMs(), 1e-9)
        assertEquals(0L, m.maxFrameMs())
        assertEquals(0L, m.frames())
        assertTrue(m.summaryLine().contains("frames=0"))
    }

    @Test
    fun `media e maximo sobre a janela`() {
        val m = FlameMetrics(window = 4)
        // 16.7ms, 16.7ms, 33.4ms, 16.7ms (nanos).
        m.observeFrameNanos(16_700_000L)
        m.observeFrameNanos(16_700_000L)
        m.observeFrameNanos(33_400_000L)
        m.observeFrameNanos(16_700_000L)
        assertEquals(20.875, m.avgFrameMs(), 1e-6)
        assertEquals(33L, m.maxFrameMs())
        assertEquals(4L, m.frames())
    }

    @Test
    fun `a janela e limitada - o antigo sai`() {
        val m = FlameMetrics(window = 2)
        m.observeFrameNanos(50_000_000L)
        m.observeFrameNanos(50_000_000L)
        m.observeFrameNanos(16_700_000L)
        // A janela(2) mantém os DOIS últimos: [50, 16.7].
        assertEquals(33.35, m.avgFrameMs(), 1e-6)
        assertEquals(50L, m.maxFrameMs())
        assertEquals(3L, m.frames())     // o TOTAL mantém-se
        // Um quarto frame empurra o 50 para fora.
        m.observeFrameNanos(16_700_000L)
        assertEquals(16.7, m.avgFrameMs(), 1e-6)
        assertEquals(17L, m.maxFrameMs())
    }

    @Test
    fun `frames nao positivos sao ignorados`() {
        val m = FlameMetrics()
        m.observeFrameNanos(0L)
        m.observeFrameNanos(-5L)
        assertEquals(0L, m.frames())
    }

    @Test
    fun `a linha de resumo e estavel`() {
        val m = FlameMetrics()
        m.observeFrameNanos(16_700_000L)
        val line = m.summaryLine()
        assertTrue(line.contains("frames=1"))
        assertTrue(line.contains("avgMs=16.70"))
        assertTrue(line.contains("maxMs=17"))
    }
}
