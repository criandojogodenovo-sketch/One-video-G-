package com.onevideog.editor.editor

/**
 * v0.12.1 (RONDA 4, PONTO 1 — «não há nenhum chamador de
 * beginScrub/scrubTo/endScrub») — the pure state of ONE timeline pan gesture.
 *
 * The ViewModel scrub protocol ([EditorViewModel.beginScrub] →
 * [EditorViewModel.scrubTo] → [EditorViewModel.endScrub]) existed since
 * v0.2.4 with NO caller: the UI never sent it a gesture, so dragging the
 * timeline (ruler, clip bodies, empty space) did nothing. This session is
 * that gesture's MATH, extracted pure so a JVM test can drive a full drag
 * and prove the mapping:
 *  - the tape FOLLOWS the finger: dragging right moves the time under the
 *    FIXED CENTRE cursor BACKWARDS ([TimelineViewMath.dragDeltaMs] — the
 *    same fixed-cursor model that pans the content);
 *  - the playhead ACCUMULATES every pointer delta (no per-event absolute
 *    re-mapping — drift-free over N events at any zoom);
 *  - the playhead clamps to [0, durationMs]: a drag past either end HOLDS
 *    the boundary and the accumulated excess is DROPPED (releasing exactly
 *    at 0 or the duration, never outside);
 *  - the preview stays frozen during the gesture (beginScrub pauses once);
 *    [EditorViewModel.endScrub] performs the single seek + play restore.
 */
class ScrubDragSession(
    initialPlayheadMs: Long,
    private val durationMs: Long,
    private val msPerPx: Float,
) {
    /** The live playhead of the gesture (ms), always within [0, durationMs]. */
    var playheadMs: Long = initialPlayheadMs.coerceIn(0L, durationMs)
        private set

    /**
     * One pointer drag event (raw horizontal delta in DEVICE px) → the new
     * clamped playhead. The caller forwards it to [EditorViewModel.scrubTo];
     * the returned value is [playheadMs].
     */
    fun drag(dragPx: Float): Long {
        val deltaMs = TimelineViewMath.dragDeltaMs(dragPx, msPerPx)
        playheadMs = (playheadMs + deltaMs).coerceIn(0L, durationMs)
        return playheadMs
    }
}
