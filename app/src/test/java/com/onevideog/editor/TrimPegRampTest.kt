package com.onevideog.editor

import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.SpeedPoint
import com.onevideog.editor.editor.TimelineScale
import com.onevideog.editor.editor.TrimDragSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.10.0 (AUDIT e — trim pegs on ramped clips): the v0.9.4 peg drag mapped
 * timeline pixels to SOURCE milliseconds with `px * clip.speed` — the
 * constant-speed formula. On a clip with a speed ramp the true local rate at
 * the dragged edge is the RAMP factor at that position, so the peg drifted
 * away from the finger (up to MAX_FACTOR x at a 4x ramp tail) and the
 * committed trim landed at a different source frame than the one under the
 * finger.
 *
 * The fix evaluates the ramp factor at the dragged edge's CURRENT source
 * position ([SpeedRampPlanner.factorAtLocalMs]); on clips WITHOUT a valid
 * ramp the factor is exactly clip.speed — the pre-v0.10.0 values, unchanged
 * (the existing TrimHandleDragTest pins stay valid).
 *
 * Scale: density=60, zoom=1 -> exactly 1 ms per pixel.
 */
class TrimPegRampTest {

    private val scale = TimelineScale(density = 60f, zoom = 1f)

    private fun rampedClip(
        ramps: List<SpeedPoint>,
        trimStart: Long = 0L,
        trimEnd: Long = 10_000L,
        sourceDuration: Long = 20_000L,
    ) = Clip(
        id = "c1",
        uri = "content://test/video",
        displayName = "v",
        sourceDurationMs = sourceDuration,
        width = 1920,
        height = 1080,
        trimStartMs = trimStart,
        trimEndMs = trimEnd,
        speed = 1f,
        speedRamps = ramps,
    )

    @Test
    fun `end peg on a ramped clip drags at the local ramp factor`() {
        // Ramp 1x -> 4x over the domain. The END peg sits at source 10_000
        // (domain end) where the factor is 4: one output ms must move the
        // source edge by 4 ms, not by clip.speed (1).
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 1f), SpeedPoint(10_000L, 4f)),
        )
        val session = TrimDragSession(
            clip = clip,
            peg = TrimDragSession.Peg.END,
            scale = scale,
            clipStartMs = 0L,
        )
        // 25 px -> 25 ms of OUTPUT timeline at this scale.
        session.update(deltaPx = 25f)

        assertEquals(
            clip.trimEndMs + 100L, // 25 output ms * factor 4
            session.liveTrimEndMs,
        )
    }

    @Test
    fun `start peg on a ramped clip drags at the factor at its position`() {
        // Ramp 3x -> 1x over the domain. The START peg sits at source
        // trimStart (domain 0) where the factor is 3.
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 3f), SpeedPoint(10_000L, 1f)),
            trimStart = 1_000,
            trimEnd = 11_000,
        )
        val session = TrimDragSession(
            clip = clip,
            peg = TrimDragSession.Peg.START,
            scale = scale,
            clipStartMs = 0L,
        )
        session.update(deltaPx = -10f)

        assertEquals(
            clip.trimStartMs - 30L, // 10 output ms * factor 3
            session.liveTrimStartMs,
        )
    }

    @Test
    fun `clips without ramps keep the exact pre-fix peg math`() {
        val clip = Clip(
            id = "c1",
            uri = "content://test/video",
            displayName = "v",
            sourceDurationMs = 20_000,
            width = 1920,
            height = 1080,
            trimStartMs = 1_000,
            trimEndMs = 11_000,
            speed = 2f,
        )
        val session = TrimDragSession(
            clip = clip,
            peg = TrimDragSession.Peg.END,
            scale = scale,
            clipStartMs = 0L,
        )
        session.update(deltaPx = 25f)
        assertEquals(11_000L + 50L, session.liveTrimEndMs) // 25 ms * speed 2
    }

    @Test
    fun `ramped peg commit still seeks through the ramp-aware math`() {
        // The single boundary seek after the commit maps through
        // ProjectMath.itemLocalToProjectMs (ramp-aware) — unchanged contract.
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 2f), SpeedPoint(10_000L, 2f)),
        )
        val session = TrimDragSession(
            clip = clip,
            peg = TrimDragSession.Peg.END,
            scale = scale,
            clipStartMs = 0L,
        )
        session.update(deltaPx = 25f)
        val commit = session.commit()!!
        assertTrue(session.seekEvents.size == 1)
        // New window [0, 10_050]: boundary at item-local 10_049 source ms,
        // constant factor 2 -> project 5_024.5 -> roundToLong 5_025.
        assertEquals(5_025L, commit.seekProjectMs)
    }
}
