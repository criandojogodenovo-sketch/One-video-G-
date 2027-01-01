package com.onevideog.editor.editor

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.1 (RONDA 4, PONTO 1) — the scrub GESTURE math: the pure
 * [ScrubDragSession] that the timeline pan detector drives through
 * beginScrub → scrubTo → endScrub (the protocol that had NO caller).
 */
class ScrubDragSessionTest {

    private fun session(
        playhead: Long = 10_000L,
        duration: Long = 60_000L,
        msPerPx: Float = 8f,
    ) = ScrubDragSession(playhead, duration, msPerPx)

    @Test
    fun `the tape follows the finger — drag right moves time BACKWARDS`() {
        val s = session(playhead = 10_000L, msPerPx = 8f)
        // +100 px to the RIGHT: the content slides right under the fixed
        // centre cursor, so the time AT the cursor goes BACK 800 ms.
        assertEquals(9_200L, s.drag(+100f))
    }

    @Test
    fun `drag left moves the time forwards`() {
        val s = session(playhead = 10_000L, msPerPx = 8f)
        assertEquals(10_800L, s.drag(-100f))
    }

    @Test
    fun `the gesture accumulates N events drift-free`() {
        val s = session(playhead = 0L, duration = 60_000L, msPerPx = 8f)
        // 30 events of -10 px each = 300 px left = +2400 ms forward.
        repeat(30) { s.drag(-10f) }
        assertEquals(2_400L, s.playheadMs)
        // ...then 30 events of +10 px bring it exactly back to 0.
        repeat(30) { s.drag(+10f) }
        assertEquals(0L, s.playheadMs)
    }

    @Test
    fun `dragging past the end HOLDS the boundary — never outside`() {
        val s = session(playhead = 59_000L, duration = 60_000L, msPerPx = 8f)
        // A huge forward drag way past the end.
        s.drag(-100_000f)
        assertEquals(60_000L, s.playheadMs)
        // The accumulated excess is dropped: a small drag back starts from
        // the boundary, not from the over-dragged position.
        s.drag(-1f)
        assertTrue(s.playheadMs >= 60_000L - 8)
    }

    @Test
    fun `dragging before the start holds ZERO`() {
        val s = session(playhead = 200L, duration = 60_000L, msPerPx = 8f)
        s.drag(+100_000f)
        assertEquals(0L, s.playheadMs)
        // And a tiny drag forward comes off 0, not off the negative excess.
        s.drag(-1f)
        assertTrue(s.playheadMs <= 8L)
    }

    @Test
    fun `zero-duration project pins the playhead at zero`() {
        val s = session(playhead = 0L, duration = 0L, msPerPx = 8f)
        assertEquals(0L, s.drag(-500f))
        assertEquals(0L, s.drag(+500f))
    }

    @Test
    fun `the initial playhead is clamped into the project range`() {
        val s = session(playhead = 999_999L, duration = 60_000L)
        assertEquals(60_000L, s.playheadMs)
    }

    @Test
    fun `the mapping matches the fixed-cursor pan math`() {
        // The session's delta IS TimelineViewMath.dragDeltaMs — the same
        // model that computes the content pan (playhead stays at the
        // viewport centre for the whole gesture).
        val msPerPx = 8f
        val s = session(playhead = 10_000L, msPerPx = msPerPx)
        val before = s.playheadMs
        s.drag(+37f)
        val expectedDelta = TimelineViewMath.dragDeltaMs(37f, msPerPx)
        assertEquals(before + expectedDelta, s.playheadMs)
        assertTrue(abs(expectedDelta) > 0)
    }

    @Test
    fun `a full gesture - begin, N drags, end - lands on the accumulated time`() {
        // Simulates the exact sequence the pointer detector drives:
        // beginScrub() once, scrubTo(session.drag) per event, endScrub() at
        // the end (which seeks the player to the final playhead).
        val s = session(playhead = 30_000L, duration = 60_000L, msPerPx = 4f)
        val drags = listOf(-50f, -50f, -50f, +20f, -50f)
        drags.forEach { delta -> s.drag(delta) }
        // (-50-50-50+20-50) = -180 px of content drag → time forward 720 ms.
        assertEquals(30_000L + (180f * 4f).toLong(), s.playheadMs)
    }
}
