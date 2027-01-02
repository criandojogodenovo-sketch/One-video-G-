package com.onevideog.editor.editor

import kotlin.math.abs

/**
 * v0.12.3 (RONDA 6, PONTO 2 — «o arrasto vertical tem de fazer scroll em
 * qualquer ponto (espaço vazio, barras, régua, cabeçalhos); horizontal
 * continua a percorrer o tempo. Bloquear o eixo no início do gesto»).
 *
 * One drag on the timeline has ONE axis, decided ONCE — at the moment the
 * finger crosses the touch slop — and kept until the fingers lift:
 *
 *  - the dominant component at the slop crossing decides (equal → HORIZONTAL,
 *    so a dead-straight drag on a bar still moves it, as before);
 *  - a VERTICAL drag scrolls the lanes wherever it started — empty space,
 *    audio/text bars, the ruler, the track headers — the strip consumes it
 *    before any child drag handler (bars, pegs, keyframe dots) can claim it;
 *  - a HORIZONTAL drag is left alone: the timeline pan (the fixed-cursor
 *    scrub) and the children's own horizontal gestures keep working exactly
 *    as before.
 *
 * Before, the axis was never chosen: every child's free-direction
 * `detectDragGestures` claimed any drag that began on a bar, the ruler or a
 * header never scrolled, and a diagonal drag on empty space scrubbed by its
 * horizontal part only. Pure — JVM-tested (TimelineAxisLockTest); the
 * pointer wiring lives in TimelineStrip (TimelineScrollContractTest).
 */
class TimelineAxisLock(private val touchSlopPx: Float) {

    enum class Axis { UNDECIDED, HORIZONTAL, VERTICAL }

    var axis: Axis = Axis.UNDECIDED
        private set

    /**
     * Feeds the drag's total offset from the pointer-down position. Returns
     * the axis — [Axis.UNDECIDED] under the touch slop, the locked axis for
     * the rest of the gesture once crossed.
     */
    fun onMove(dxFromDown: Float, dyFromDown: Float): Axis {
        if (axis == Axis.UNDECIDED &&
            (abs(dxFromDown) > touchSlopPx || abs(dyFromDown) > touchSlopPx)
        ) {
            axis = if (abs(dxFromDown) >= abs(dyFromDown)) Axis.HORIZONTAL else Axis.VERTICAL
        }
        return axis
    }

    /**
     * The scroll delta for a finger move of [dy] px in a VERTICAL gesture:
     * the content follows the finger — the finger up (negative dy) scrolls
     * the lanes up (positive scroll).
     */
    fun scrollDeltaFor(dy: Float): Float = -dy

    /** True when a [velocity] (px/s) is fast enough to fling the lanes. */
    fun shouldFling(velocity: Float, minFlingVelocity: Float): Boolean =
        abs(velocity) >= minFlingVelocity && minFlingVelocity > 0f

    /** The initial velocity of the CONTENT for a finger velocity (px/s). */
    fun flingVelocityFor(velocityY: Float): Float = -velocityY
}
