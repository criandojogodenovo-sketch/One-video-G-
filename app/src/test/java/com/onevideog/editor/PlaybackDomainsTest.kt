package com.onevideog.editor.editor

import com.onevideog.editor.data.Clip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.11.1 (BUG 8 — «vídeo parece encurtado ao editar»): the preview player
 * walks the SOURCE window; the timeline sums the OUTPUT footprints. The
 * threshold/clamps must use the PLAYER domain — the old code used
 * [Clip.effectiveDurationMs] (output domain) for both.
 */
class PlaybackDomainsTest {

    private fun clip(trimStart: Long, trimEnd: Long, speed: Float) = Clip(
        id = "c1",
        uri = "content://x",
        displayName = "x",
        sourceDurationMs = 30_000L,
        trimStartMs = trimStart,
        trimEndMs = trimEnd,
        speed = speed,
    )

    @Test
    fun `clip acelerado - o threshold do player e a janela fonte inteira`() {
        // speed 2x: output 5 s, but the player walks 10 s of source.
        val c = clip(0L, 10_000L, 2f)
        assertEquals(10_000L, PlaybackDomains.clipEndPlayerMs(c))
        assertEquals(5_000L, c.effectiveDurationMs) // a timeline mostra 5 s
    }

    @Test
    fun `clip abrandado - o threshold e alcancivel dentro do item`() {
        // speed 0.5x: output 20 s; the OLD threshold (20 s) sat BEYOND the
        // 10 s item — STATE_ENDED won and playback stopped mid-project.
        val c = clip(0L, 10_000L, 0.5f)
        assertEquals(10_000L, PlaybackDomains.clipEndPlayerMs(c))
        assertTrue(PlaybackDomains.clipEndPlayerMs(c) < c.effectiveDurationMs)
    }

    @Test
    fun `clip a velocidade 1 - os dois dominios coincidem`() {
        val c = clip(2_000L, 12_000L, 1f)
        assertEquals(10_000L, PlaybackDomains.clipEndPlayerMs(c))
        assertEquals(c.effectiveDurationMs, PlaybackDomains.clipEndPlayerMs(c))
    }

    @Test
    fun `clip aparado - a janela e relativa ao comeco do item`() {
        val c = clip(2_000L, 12_000L, 1.5f)
        assertEquals(10_000L, PlaybackDomains.clipEndPlayerMs(c))
    }

    @Test
    fun `clamp de posicao item-local`() {
        val c = clip(0L, 10_000L, 2f)
        assertEquals(4_000L, PlaybackDomains.clampItemPositionMs(c, 4_000L))
        // Um seek dentro da janela mantém-se; além do fim do clip: para no
        // fim da janela SOURCE — nunca no meio (o clamp antigo cortava a 5 000).
        assertEquals(9_999L, PlaybackDomains.clampItemPositionMs(c, 9_999L))
        assertEquals(10_000L, PlaybackDomains.clampItemPositionMs(c, 30_000L))
        assertEquals(0L, PlaybackDomains.clampItemPositionMs(c, -5L))
    }

    @Test
    fun `janela degenerada - zero, nunca negativa`() {
        assertEquals(0L, PlaybackDomains.clipEndPlayerMs(clip(5_000L, 5_000L, 1f)))
        assertEquals(0L, PlaybackDomains.clipEndPlayerMs(clip(9_000L, 5_000L, 1f)))
    }
}
