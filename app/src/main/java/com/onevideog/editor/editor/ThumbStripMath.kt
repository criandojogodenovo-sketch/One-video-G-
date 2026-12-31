package com.onevideog.editor.editor

import com.onevideog.editor.data.Clip
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * v0.10.1 (PARTE 3) — the thumbnail strip's pure geometry/time math.
 *
 * Contract (owner prescription): the strip is a row of FIXED-WIDTH cells,
 * ONE cell per 2 s of the clip's OUTPUT timeline (the ruler's time), tiled
 * from the clip's start; the last cell is CROPPED by the block edge, never
 * stretched. Cell [i] shows the frame of the instant the ruler marks at the
 * cell's left edge — output time i×[THUMB_INTERVAL_MS] — which maps through
 * the clip's trim window, speed and ramps to the SOURCE instant
 * ([Clip.trimStartMs] + [SpeedRampPlanner.projectToItemLocalMs]).
 *
 * Only cells intersecting the scroll viewport are composed/drawn (10 min at
 * zoom 6x must not exhaust memory) — [visibleCellRange] computes exactly
 * that range from the scroll offset and viewport width.
 *
 * Pure — JVM-tested (ThumbStripMathTest): 3 s clip, 3:36, trimmed, ramped,
 * three consecutive clips.
 */
object ThumbStripMath {

    /** One thumbnail cell per this many milliseconds of OUTPUT timeline. */
    const val THUMB_INTERVAL_MS = 2_000L

    /**
     * Reasonable generation cap (owner: "limite razoável"): 300 cells = the
     * strip of a 10-minute clip at 1 cell / 2 s. Longer clips keep 300 files
     * — cells past the cap show the placeholder until the window shrinks.
     */
    const val MAX_CELLS = 300

    /**
     * Cell count for [outputDurationMs]: ceil(duration / interval), 1..cap.
     * (Speed 1 => the pre-v0.10.1 ceil(sourceWindow/2) with the cap raised.)
     */
    fun cellCount(outputDurationMs: Long): Int {
        if (outputDurationMs <= 0L) return 1
        val cells = ceil(outputDurationMs.toDouble() / THUMB_INTERVAL_MS).toInt()
        return cells.coerceIn(1, MAX_CELLS)
    }

    /**
     * The OUTPUT time of cell [i]'s left edge (the instant the ruler marks
     * there) — i × [THUMB_INTERVAL_MS], clamped to the output duration.
     */
    fun cellOutputMs(cellIndex: Int, outputDurationMs: Long): Long =
        (cellIndex * THUMB_INTERVAL_MS).coerceIn(0L, max(0L, outputDurationMs))

    /**
     * The SOURCE instant (ms in the media file) cell [i] must show: the
     * trim window start plus the ramp-aware output→source mapping of the
     * cell's output time.
     */
    fun cellSourceMs(clip: Clip, cellIndex: Int): Long {
        val live = clip.withTrim(
            clip.trimStartMs.coerceAtMost(clip.trimEndMs),
            clip.trimEndMs.coerceAtLeast(clip.trimStartMs),
        )
        val outputMs = cellOutputMs(cellIndex, SpeedRampPlanner.outputDurationMs(live))
        return live.trimStartMs +
            SpeedRampPlanner.projectToItemLocalMs(live, outputMs)
    }

    /**
     * Cell index range whose x-spans intersect the viewport
     * [viewportStartPx, viewportStartPx + viewportWidthPx) of the TIMELINE
     * (absolute px from the timeline start; the block's start sits at
     * [blockStartPx]). One margin cell on each side keeps the strip ready
     * for the next scroll step. Empty when the block is entirely off-screen.
     */
    fun visibleCellRange(
        blockStartPx: Float,
        cellWidthPx: Float,
        cellCount: Int,
        viewportStartPx: Float,
        viewportWidthPx: Float,
    ): IntRange {
        if (cellCount <= 0 || cellWidthPx <= 0f || viewportWidthPx <= 0f) {
            return IntRange.EMPTY
        }
        // Visible px span relative to the block's left edge.
        val fromBlock = viewportStartPx - blockStartPx
        val first = max(0, floor(fromBlock / cellWidthPx).toInt() - 1)
        val last = min(cellCount - 1, ceil((fromBlock + viewportWidthPx) / cellWidthPx).toInt())
        // A block entirely outside the viewport (before or after it) yields
        // first > last — clamp order matters, NOT min/max on both ends.
        if (first > last) return IntRange.EMPTY
        return first..last
    }
}
