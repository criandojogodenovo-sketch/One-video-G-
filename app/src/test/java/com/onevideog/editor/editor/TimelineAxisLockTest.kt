package com.onevideog.editor.editor

import com.onevideog.editor.editor.TimelineAxisLock.Axis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.3 (RONDA 6, PONTO 2 — «o arrasto vertical tem de fazer scroll em
 * qualquer ponto … horizontal continua a percorrer o tempo. Bloquear o eixo
 * no início do gesto»): the pure axis lock of a timeline drag.
 */
class TimelineAxisLockTest {

    private val slop = 8f

    @Test
    fun `under the touch slop nothing is decided - taps and long-presses stay free`() {
        val lock = TimelineAxisLock(slop)
        assertEquals(Axis.UNDECIDED, lock.onMove(3f, -7f))
        assertEquals(Axis.UNDECIDED, lock.onMove(-7.9f, 7.9f))
        assertEquals(Axis.UNDECIDED, lock.axis)
        // Exactly at the slop is still inside (the crossing is strictly over).
        assertEquals(Axis.UNDECIDED, lock.onMove(slop, 0f))
    }

    @Test
    fun `a horizontal-dominant drag locks to HORIZONTAL - the time keeps panning`() {
        val lock = TimelineAxisLock(slop)
        assertEquals(Axis.HORIZONTAL, lock.onMove(20f, 4f))
        assertEquals(Axis.HORIZONTAL, lock.axis)
        // And it never flips, however vertical the finger goes afterwards.
        assertEquals(Axis.HORIZONTAL, lock.onMove(2f, 300f))
        assertEquals(Axis.HORIZONTAL, lock.onMove(-400f, 900f))
    }

    @Test
    fun `a vertical-dominant drag locks to VERTICAL - the lanes scroll`() {
        val lock = TimelineAxisLock(slop)
        assertEquals(Axis.VERTICAL, lock.onMove(3f, -30f))
        assertEquals(Axis.VERTICAL, lock.axis)
        assertEquals(Axis.VERTICAL, lock.onMove(500f, 6f))
    }

    @Test
    fun `the first crossing decides - a drag that begins horizontal never becomes a scroll`() {
        val lock = TimelineAxisLock(slop)
        assertEquals(Axis.HORIZONTAL, lock.onMove(9f, 0f))
        assertEquals(Axis.HORIZONTAL, lock.onMove(9f, -200f))
        val other = TimelineAxisLock(slop)
        assertEquals(Axis.VERTICAL, other.onMove(0f, -9f))
        assertEquals(Axis.VERTICAL, other.onMove(300f, -9f))
    }

    @Test
    fun `an exactly diagonal drag is HORIZONTAL - a dead-straight drag on a bar still moves it`() {
        val lock = TimelineAxisLock(slop)
        assertEquals(Axis.HORIZONTAL, lock.onMove(12f, 12f))
        assertEquals(Axis.HORIZONTAL, lock.onMove(-12f, -12f))
    }

    @Test
    fun `the content follows the finger - finger up scrolls the lanes up`() {
        val lock = TimelineAxisLock(slop)
        // Finger moves UP 40 px (negative y): the content moves up → the scroll grows.
        assertEquals(40f, lock.scrollDeltaFor(-40f), 0f)
        // Finger moves DOWN 25 px: the scroll shrinks.
        assertEquals(-25f, lock.scrollDeltaFor(25f), 0f)
        assertEquals(0f, lock.scrollDeltaFor(0f), 0f)
    }

    @Test
    fun `a fast vertical drag flings - a slow one does not`() {
        val lock = TimelineAxisLock(slop)
        val min = 50f
        assertTrue(lock.shouldFling(1200f, min))
        assertTrue(lock.shouldFling(-1200f, min))
        assertFalse(lock.shouldFling(49f, min))
        assertFalse(lock.shouldFling(0f, min))
        // An unknown threshold (0) never flings on its own.
        assertFalse(lock.shouldFling(10_000f, 0f))
        // The content keeps the finger's direction: up → up (positive).
        assertEquals(1200f, lock.flingVelocityFor(-1200f), 0f)
        assertEquals(-800f, lock.flingVelocityFor(800f), 0f)
    }
}
