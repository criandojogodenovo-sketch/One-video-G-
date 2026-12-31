package com.onevideog.editor.editor

import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.SpeedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.10.1 (PARTE 3) — the thumbnail strip's pure math, RED→GREEN:
 *
 *  - 3 s clip, 3:36 clip, a CUT (trimmed) clip, a clip WITH RAMP and THREE
 *    CONSECUTIVE clips: cell counts, the instant each cell shows (the
 *    ruler's time — trim/speed/ramp aware), and the visible-only windowing
 *    that keeps a 10-minute clip at zoom 6x bounded.
 *
 *  - block alignment: the cells of clip i sit at ruler x's exactly —
 *    clipStartPx(i) = Σ outputDuration(previous clips) (the same math
 *    TimelineLogic.clipStartMs uses), so padding/badges/min-width cannot
 *    shift a block's time.
 */
class ThumbStripMathTest {

    private fun clip(
        id: String,
        durMs: Long = 20_000,
        trimStart: Long = 0,
        trimEnd: Long = durMs,
        speed: Float = 1f,
        ramps: List<SpeedPoint> = emptyList(),
    ) = Clip(
        id = id, uri = "content://$id", displayName = id,
        sourceDurationMs = durMs,
        trimStartMs = trimStart, trimEndMs = trimEnd,
        speed = speed, speedRamps = ramps,
    )

    // ------------------------------------------------------------- 3 s clip

    @Test
    fun `a 3 s clip is 2 cells - the second cropped not stretched`() {
        val c = clip("c1", durMs = 3_000)
        assertEquals(2, ThumbStripMath.cellCount(3_000))
        // The strip tiles [0, 4 s) of OUTPUT time; the block is 3 s wide, so
        // the last cell (2 s wide) is CROPPED at the block edge — its width
        // in the strip is still the fixed 2 s cell (never stretched).
        assertEquals(0L, ThumbStripMath.cellOutputMs(0, 3_000))
        assertEquals(2_000L, ThumbStripMath.cellOutputMs(1, 3_000))
        assertEquals(0L, ThumbStripMath.cellSourceMs(c, 0))
        assertEquals(2_000L, ThumbStripMath.cellSourceMs(c, 1))
    }

    // ------------------------------------------------------------- 3:36 clip

    @Test
    fun `a 3 36 clip is 108 cells sampling every 2 s of output`() {
        val c = clip("c1", durMs = 216_000) // 3:36
        val count = ThumbStripMath.cellCount(216_000)
        assertEquals(108, count)
        assertEquals(0L, ThumbStripMath.cellSourceMs(c, 0))
        assertEquals(214_000L, ThumbStripMath.cellSourceMs(c, 107))
        // Monotone source times across the whole strip.
        var prev = -1L
        for (i in 0 until count) {
            val t = ThumbStripMath.cellSourceMs(c, i)
            assertTrue("cell $i source went back ($t < $prev)", t >= prev)
            prev = t
        }
    }

    // -------------------------------------------------------------- trimmed

    @Test
    fun `a cut clip samples inside its trimmed window at ruler instants`() {
        val c = clip("c1", durMs = 20_000, trimStart = 2_000, trimEnd = 8_000)
        assertEquals(3, ThumbStripMath.cellCount(6_000))
        // Cells show output 0/2/4 s → source 2000/4000/6000 (the window's
        // instants, not the raw file 0/2/4 s).
        assertEquals(2_000L, ThumbStripMath.cellSourceMs(c, 0))
        assertEquals(4_000L, ThumbStripMath.cellSourceMs(c, 1))
        assertEquals(6_000L, ThumbStripMath.cellSourceMs(c, 2))
    }

    // ----------------------------------------------------------- with ramp

    @Test
    fun `a ramped clip maps output cells through the ramp`() {
        // Linear ramp 1x→2x over the source window [0, 8 s]: the output
        // duration is ∫ source/factor < 8 s; the cells must land on SOURCE
        // instants that follow the ramp (monotone, inside the window), and
        // the mapping must equal the planner's own output→source map.
        val c = clip(
            "c1",
            durMs = 8_000,
            ramps = listOf(SpeedPoint(0, 1f), SpeedPoint(8_000, 2f)),
        )
        val outputDur = SpeedRampPlanner.outputDurationMs(c)
        val count = ThumbStripMath.cellCount(outputDur)
        // Sanity: the ramp compresses the window (output < source window).
        assertTrue(outputDur in 1 until 8_000)
        assertTrue(count in 1..4)
        var prev = -1L
        for (i in 0 until count) {
            val source = ThumbStripMath.cellSourceMs(c, i)
            assertTrue(source in 0..8_000)
            assertTrue(source >= prev)
            assertEquals(
                // The planner IS the contract: cell source == trimStart +
                // planner(output cell time). This pins the wiring, not a
                // duplicate of the planner's integration (its own tests do).
                c.trimStartMs + SpeedRampPlanner.projectToItemLocalMs(
                    c, ThumbStripMath.cellOutputMs(i, outputDur),
                ),
                source,
            )
            prev = source
        }
    }

    @Test
    fun `a constant speed 2x clip shows the ruler instant - not the source grid`() {
        // 8 s source at speed 2 → 4 s output → 2 cells at output 0/2 s →
        // source 0/4 s. The OLD v0.10.0 sampler divided the SOURCE window by
        // the count instead (0/4 s here by luck at count 2 — see the 3:36
        // case for where it went wrong under speed).
        val c = clip("c1", durMs = 8_000, speed = 2f)
        assertEquals(4_000L, SpeedRampPlanner.outputDurationMs(c))
        assertEquals(2, ThumbStripMath.cellCount(4_000))
        assertEquals(0L, ThumbStripMath.cellSourceMs(c, 0))
        assertEquals(4_000L, ThumbStripMath.cellSourceMs(c, 1))
    }

    // --------------------------------------------------- 3 consecutive clips

    @Test
    fun `three consecutive clips keep their strips on the ruler`() {
        val clips = listOf(
            clip("a", durMs = 3_000),
            clip("b", durMs = 5_000, trimStart = 1_000, trimEnd = 6_000, speed = 1f),
            clip("c", durMs = 4_000, trimStart = 500, trimEnd = 3_500),
        )
        // The blocks' timeline x's = cumulative OUTPUT durations — the same
        // math the ruler and TimelineLogic.clipStartMs use; padding, badges
        // and minimum widths never enter this sum.
        var expectedStartMs = 0L
        for ((index, c) in clips.withIndex()) {
            assertEquals(
                expectedStartMs,
                TimelineLogic.clipStartMs(clips, index),
            )
            // Every cell of this block sits at ruler time
            // clipStart + cell×2 s exactly (x = start + cell×cellWidth).
            val outputDur = SpeedRampPlanner.outputDurationMs(c)
            val cells = ThumbStripMath.cellCount(outputDur)
            for (i in 0 until cells) {
                val rulerMs = expectedStartMs + ThumbStripMath.cellOutputMs(i, outputDur)
                assertEquals(
                    rulerMs,
                    TimelineLogic.clipStartMs(clips, index) +
                        ThumbStripMath.cellOutputMs(i, outputDur),
                )
            }
            expectedStartMs += outputDur
        }
        assertEquals(11_000L, expectedStartMs) // 3 s + 5 s + 3 s of output
    }

    // --------------------------------------------------- visible-only window

    @Test
    fun `only cells intersecting the viewport are composed`() {
        // Block spans 0..600 px (3 cells of 200 px), viewport 100..500.
        assertEquals(0..2, ThumbStripMath.visibleCellRange(0f, 200f, 3, 100f, 400f))
        // Viewport starting INSIDE cell 1: one margin cell on each side.
        assertEquals(0..2, ThumbStripMath.visibleCellRange(0f, 200f, 3, 250f, 300f))
        // A 10-minute clip (300 cells): a phone viewport shows a handful
        // (with the one-cell margin on each side).
        assertEquals(
            8..12,
            ThumbStripMath.visibleCellRange(0f, 200f, 300, 1_900f, 500f),
        )
    }

    @Test
    fun `a block entirely off-screen composes nothing`() {
        // Block starts AFTER the viewport ends.
        assertTrue(
            ThumbStripMath.visibleCellRange(5_000f, 200f, 3, 0f, 400f).isEmpty(),
        )
        // Block ends BEFORE the viewport starts (scrolled well past it).
        assertTrue(
            ThumbStripMath.visibleCellRange(0f, 200f, 3, 100_000f, 400f).isEmpty(),
        )
    }

    @Test
    fun `the reasonable cap holds a ten-minute strip and nothing more`() {
        assertEquals(300, ThumbStripMath.cellCount(600_000)) // 10 min at 1/2 s
        assertEquals(300, ThumbStripMath.cellCount(9_000_000)) // longer: capped
        assertEquals(300, ThumbStripMath.MAX_CELLS)
        assertTrue(ThumbStripMath.cellCount(0) >= 1)
    }
}
