package com.onevideog.editor.editor

import kotlin.math.roundToLong

/**
 * v0.11.1 (BUG 4 — «arrastar na timeline move o tempo, cursor fixo ao
 * centro») — the pure pan math of the timeline's fixed-cursor scrub model.
 * Density-independent, JVM-testable.
 */
object TimelineViewMath {

    /**
     * The horizontal PAN of the timeline content so the playhead sits at the
     * CENTRE of the viewport — the fixed-cursor model. The content offset
     * (screen px added to every content x): a point at content x renders at
     * screen x + [contentPanPx]; solving screen(centre) = pan + playheadPx
     * gives pan = centre − playheadPx.
     */
    fun contentPanPx(
        viewportWidthPx: Float,
        playheadPx: Float,
    ): Float = viewportWidthPx / 2f - playheadPx

    /**
     * The content coordinate at the LEFT EDGE of the viewport (the
     * "viewport start" the thumbnail visibility math consumes) under the
     * fixed-cursor model: screen 0 = pan + contentX → contentX = −pan.
     */
    fun viewportStartPx(
        viewportWidthPx: Float,
        playheadPx: Float,
    ): Float = playheadPx - viewportWidthPx / 2f

    /**
     * The scrub-time delta of a horizontal drag under the fixed-cursor
     * model: dragging the STRIP right moves the time UNDER the fixed
     * cursor BACKWARDS (and vice-versa) — the tape follows the finger.
     */
    fun dragDeltaMs(dragPx: Float, msPerPx: Float): Long =
        (-dragPx * msPerPx).roundToLong()
}
