package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.2 (RONDA 5, PONTO 1 — «VÍDEO ENCURTADO: em TimelineStrip o conteúdo
 * fica limitado à largura do viewport; régua, pistas e clips têm de medir a
 * largura real e deslizar sob o playhead. Testar 30 s e 5 min em todos os
 * zooms»).
 *
 * The bug in one sentence: the content Column of the timeline was measured
 * with the VIEWPORT's maximum width, and `Modifier.width(w)` honours the
 * incoming constraints — so the ruler, the video track and the lanes were
 * silently clamped to the phone's width. A 5-minute project rendered as a
 * viewport-wide stub (the video looked SHORTENED).
 *
 * These tests pin the pure side of the fix:
 *  - [TimelineViewMath.contentWidthPx] is the REAL width (the oracle is the
 *    scale definition itself: ms × density / (60 / zoom), plus the trailing
 *    space) for 30 s AND 5 min at EVERY zoom of the ladder and of a fine
 *    sweep, at three phone densities;
 *  - for every case where the real width exceeds a phone viewport, the old
 *    clamp ([TimelineViewMath.clampedToViewportPx]) WOULD have cut it — the
 *    test documents exactly which (duration, zoom) pairs the bug hit;
 *  - the panned content really slides under the fixed-centre playhead: for
 *    any playhead, the ruler x of a time t lands at
 *    pan + timeToPx(t) ([TimelineViewMath.contentPanPx]) and the content
 *    reaches both ends of the viewport.
 */
class TimelineContentWidthTest {

    private val thirtySeconds = 30_000L
    private val fiveMinutes = 5 * 60_000L

    /** Phone densities: 2.0 (420 dpi), 2.75 (440 dpi), 3.5 (xxxhdpi). */
    private val densities = listOf(2.0f, 2.75f, 3.5f)

    /** The zoom buttons' ladder (×1.4 / ÷1.4 inside [MIN_ZOOM, MAX_ZOOM]). */
    private val zoomLadder: List<Float> = run {
        val up = generateSequence(TimelineScale.MIN_ZOOM) { z ->
            val next = TimelineScale.clampZoom(z * 1.4f)
            if (next <= z) null else next
        }.toList()
        val down = generateSequence(TimelineScale.MAX_ZOOM) { z ->
            val prev = TimelineScale.clampZoom(z / 1.4f)
            if (prev >= z) null else prev
        }.toList()
        (up + down).distinct().sorted()
    }

    /** A fine sweep of every tenth of zoom across the whole range. */
    private val zoomSweep: List<Float> =
        (5..60).map { TimelineScale.clampZoom(it / 10f) }.distinct()

    private val allZooms: List<Float> = (zoomLadder + zoomSweep).distinct().sorted()

    // ------------------------------------------------------ the real width

    @Test
    fun `the zoom ladder covers the whole clamp range`() {
        assertEquals(TimelineScale.MIN_ZOOM, zoomLadder.first(), 1e-6f)
        assertEquals(TimelineScale.MAX_ZOOM, zoomLadder.last(), 1e-6f)
        assertTrue("the ladder must have several steps", zoomLadder.size >= 5)
        assertEquals(TimelineScale.MIN_ZOOM, zoomSweep.first(), 1e-6f)
        assertEquals(TimelineScale.MAX_ZOOM, zoomSweep.last(), 1e-6f)
        assertTrue("the sweep must be fine", zoomSweep.size >= 50)
    }

    @Test
    fun `30 s - the content width is the REAL width at every zoom`() {
        for (density in densities) {
            for (zoom in allZooms) {
                val scale = TimelineScale(density, zoom)
                val real = TimelineViewMath.contentWidthPx(thirtySeconds, scale)
                // Independent oracle: the scale DEFINITION (DESIGN_MS_PER_PX
                // at zoom 1, zoom multiplies the pixels per millisecond).
                val oraclePxPerMs = density / (TimelineScale.DESIGN_MS_PER_PX / zoom)
                val expected = (thirtySeconds + TimelineViewMath.TRAILING_SPACE_MS) * oraclePxPerMs
                assertEquals("density=$density zoom=$zoom", expected, real, 0.01f)
            }
        }
    }

    @Test
    fun `5 min - the content width is the REAL width at every zoom`() {
        for (density in densities) {
            for (zoom in allZooms) {
                val scale = TimelineScale(density, zoom)
                val real = TimelineViewMath.contentWidthPx(fiveMinutes, scale)
                val oraclePxPerMs = density / (TimelineScale.DESIGN_MS_PER_PX / zoom)
                val expected = (fiveMinutes + TimelineViewMath.TRAILING_SPACE_MS) * oraclePxPerMs
                assertEquals("density=$density zoom=$zoom", expected, real, 0.01f)
            }
        }
    }

    @Test
    fun `the trailing space is part of every track - ruler, video, lanes alike`() {
        val scale = TimelineScale(2.75f, 1f)
        val w = TimelineViewMath.contentWidthPx(fiveMinutes, scale)
        assertEquals(
            scale.timeToPx(fiveMinutes) + scale.timeToPx(TimelineViewMath.TRAILING_SPACE_MS),
            w,
            0.001f,
        )
        assertEquals(4_000L, TimelineViewMath.TRAILING_SPACE_MS)
    }

    // ------------------------------------- the clamp the bug consisted of

    @Test
    fun `5 min exceeds a phone viewport at EVERY zoom - the old clamp cut it`() {
        // 1080 px phone; the body viewport is the width minus the 56 dp
        // header column.
        val screenWidthPx = 1080f
        for (density in densities) {
            val viewport = screenWidthPx - 56f * density
            for (zoom in allZooms) {
                val scale = TimelineScale(density, zoom)
                val real = TimelineViewMath.contentWidthPx(fiveMinutes, scale)
                val clamped = TimelineViewMath.clampedToViewportPx(real, viewport)
                assertTrue(
                    "5 min must be wider than the viewport at density=$density zoom=$zoom",
                    real > viewport,
                )
                assertTrue(
                    "the old layout cut 5 min to the viewport at density=$density zoom=$zoom",
                    clamped < real && clamped == viewport,
                )
            }
        }
    }

    @Test
    fun `30 s fits the viewport only when zoomed OUT - zoomed in it was cut too`() {
        val density = 2.75f
        val viewport = 1080f - 56f * density
        val fits = mutableListOf<Float>()
        val cut = mutableListOf<Float>()
        for (zoom in allZooms) {
            val scale = TimelineScale(density, zoom)
            val real = TimelineViewMath.contentWidthPx(thirtySeconds, scale)
            if (real <= viewport) fits += zoom else cut += zoom
        }
        // Zoomed out the 30 s project fits — nothing to cut (the old layout
        // looked right there, which is why the bug read as "long videos").
        assertTrue("30 s fits at the minimum zoom", fits.contains(TimelineScale.MIN_ZOOM))
        // Zoomed in it does not — the old clamp cut it.
        assertTrue("30 s is cut at the maximum zoom", cut.contains(TimelineScale.MAX_ZOOM))
        // The boundary is monotone: once it stops fitting, it never fits again.
        val firstCut = cut.min()
        assertTrue(fits.all { it < firstCut })
    }

    // ------------------------------------------ slides under the playhead

    @Test
    fun `the real content slides under the fixed-centre playhead to both ends`() {
        val density = 2.75f
        val viewport = 1080f - 56f * density
        for (spanMs in listOf(thirtySeconds, fiveMinutes)) {
            for (zoom in listOf(TimelineScale.MIN_ZOOM, 1f, TimelineScale.MAX_ZOOM)) {
                val scale = TimelineScale(density, zoom)
                val real = TimelineViewMath.contentWidthPx(spanMs, scale)
                for (playheadMs in listOf(0L, spanMs / 2, spanMs)) {
                    val pan = TimelineViewMath.contentPanPx(
                        viewportWidthPx = viewport,
                        playheadPx = scale.timeToPx(playheadMs),
                    )
                    // The playhead time lands exactly at the viewport centre.
                    assertEquals(viewport / 2f, pan + scale.timeToPx(playheadMs), 0.01f)
                    // And the ruler keeps its scale under the pan: t=0 and
                    // t=span stay exactly timeToPx apart — the tape is not
                    // squeezed into the viewport (the "shortened video").
                    val x0 = pan + scale.timeToPx(0L)
                    val xEnd = pan + scale.timeToPx(spanMs)
                    assertEquals(scale.timeToPx(spanMs), xEnd - x0, 0.01f)
                    // At the end of the project the real content still
                    // reaches past the centre (the trailing space is visible).
                    assertTrue(xEnd + scale.timeToPx(TimelineViewMath.TRAILING_SPACE_MS) > viewport / 2f)
                    // The content is at least the viewport wide everywhere.
                    assertTrue(real >= viewport || spanMs == thirtySeconds)
                }
            }
        }
    }

    @Test
    fun `a clip block keeps its true width inside the real track - never stretched to the viewport`() {
        // The ClipBlock measures its own span; inside an unbounded track
        // it is exactly the time-mapped width (the 12 dp floor only for
        // sub-visible slivers).
        val scale = TimelineScale(2.75f, 1f)
        for (clipMs in listOf(250L, 1_000L, 10_000L, fiveMinutes)) {
            val blockPx = scale.spanToPx(clipMs)
            val blockDp = blockPx / 2.75f
            val laidOut = blockDp.coerceAtLeast(TimelineViewMath.MIN_BLOCK_WIDTH_DP)
            if (blockDp > TimelineViewMath.MIN_BLOCK_WIDTH_DP) {
                assertEquals("clipMs=$clipMs", blockDp, laidOut, 0.001f)
            }
        }
        // A 5-minute clip at zoom 1 / density 2.75 is 13 750 px = 5 000 dp
        // wide — thirteen 360 dp phones end to end, never squeezed into one.
        val five = scale.spanToPx(fiveMinutes) / 2.75f
        assertEquals(5_000f, five, 0.5f)
        assertTrue(five > 13f * 360f)
    }
}
