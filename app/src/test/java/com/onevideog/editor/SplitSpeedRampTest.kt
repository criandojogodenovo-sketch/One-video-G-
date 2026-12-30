package com.onevideog.editor

import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.SpeedPoint
import com.onevideog.editor.editor.SpeedRampPlanner
import com.onevideog.editor.editor.TimelineLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.10.0 (AUDIT b): split on clips WITH speed ramps.
 *
 * The v0.9.4 [TimelineLogic.split] mapped the playhead to a source position
 * with `localMs * clip.speed` — the CONSTANT-speed formula. On a ramped clip
 * the true mapping walks the ramp segments ([SpeedRampPlanner.projectToItemLocalMs]),
 * so the old formula cut at the wrong source frame, and the two halves kept
 * the ORIGINAL full-domain ramp list (the second half's ramp points then fall
 * outside its new, shorter domain and are silently dropped by
 * [SpeedRampPlanner.sanitizePoints] — the ramped behaviour silently becomes
 * constant-speed).
 *
 * This suite pins the ramp-aware contract:
 *  - the cut lands at the ramp-aware source position;
 *  - each half carries its OWN ramp points, rebased into its own
 *    constant-speed basis (first half: same origin, shorter domain; second
 *    half: origin moved to the cut, points shifted by the cut's domain time);
 *  - each half's ramps stay a VALID ramp (>= 2 points inside its domain).
 */
class SplitSpeedRampTest {

    private fun rampedClip(
        ramps: List<SpeedPoint>,
        trimStart: Long = 0L,
        trimEnd: Long = 10_000L,
        sourceDuration: Long = 20_000L,
        speed: Float = 1f,
    ) = Clip(
        id = "c1",
        uri = "content://test/video",
        displayName = "v",
        sourceDurationMs = sourceDuration,
        width = 1920,
        height = 1080,
        trimStartMs = trimStart,
        trimEndMs = trimEnd,
        speed = speed,
        speedRamps = ramps,
    )

    // ------------------------------------------------ cut position (b1)

    @Test
    fun `split cuts at the ramp-aware source position`() {
        // Constant factor 2 over the whole window: trim 0..10_000, speed 1.
        // Output duration = 5_000. Splitting at the OUTPUT midpoint (2_500)
        // must cut at SOURCE 5_000 (2_500 output * 2), NOT at 2_500.
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 2f), SpeedPoint(10_000L, 2f)),
        )
        val clips = listOf(clip)
        // Total output timeline = 5_000; the split position 2_500 is inside.
        val halves = TimelineLogic.split(clips, 2_500L)!!

        val expectedSource = SpeedRampPlanner.projectToItemLocalMs(clip, 2_500L) +
            clip.trimStartMs
        assertEquals(5_000L, expectedSource)
        assertEquals(0L, halves[0].trimStartMs)
        assertEquals(5_000L, halves[0].trimEndMs)
        assertEquals(5_000L, halves[1].trimStartMs)
        assertEquals(10_000L, halves[1].trimEndMs)
    }

    @Test
    fun `ramp-aware cut respects a variable ramp`() {
        // Linear 1x -> 3x across the domain [0, 10_000].
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 1f), SpeedPoint(10_000L, 3f)),
        )
        val expectedSource = SpeedRampPlanner.projectToItemLocalMs(clip, 3_000L)
        val halves = TimelineLogic.split(listOf(clip), 3_000L)!!
        // The ramp-aware mapping is the single source of truth for the cut.
        assertEquals(
            expectedSource,
            halves[0].trimEndMs - clip.trimStartMs,
        )
        assertEquals(
            expectedSource,
            halves[1].trimStartMs - clip.trimStartMs,
        )
    }

    // ------------------------------------------------ ramp rebase (b2)

    @Test
    fun `halves carry rebased ramp points, not the full-domain list`() {
        // Domain [0, 10_000], factor 1x -> 2x linear. Cut at the OUTPUT
        // midpoint: the segment plan splits the domain evenly; the cut's
        // DOMAIN time is where the output bisects the input — the pure
        // planner's own mapping decides it.
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 1f), SpeedPoint(10_000L, 2f)),
        )
        val positionMs = 3_000L
        val halves = TimelineLogic.split(listOf(clip), positionMs)!!

        val first = halves[0]
        val second = halves[1]

        // FIRST half: same trimStart (domain origin unchanged), domain now
        // [0, cutDomain]. It must end with a point AT its new domain end whose
        // factor is the ramp's factor interpolated at the cut, and it must
        // keep the original 0-point.
        val firstDomainEnd = first.effectiveDurationMs
        val cutDomain = (first.trimEndMs - first.trimStartMs).toFloat() / first.speed
        assertEquals(cutDomain.toLong(), firstDomainEnd)

        val firstPts = SpeedRampPlanner.sanitizePoints(first)
        assertTrue("first half must keep a valid ramp", firstPts != null)
        assertEquals(0L, firstPts!!.first().localTimeMs)
        assertEquals(firstDomainEnd, firstPts.last().localTimeMs)
        // factor at the cut (interpolated 1x -> 2x over [0, 10_000]):
        val cutFactor = SpeedRampPlanner.factorAtLocalMs(clip, cutDomain.toLong())
        assertEquals(cutFactor, firstPts.last().factor, 1e-4f)

        // SECOND half: new trimStart at the cut; its domain origin moved, so
        // every ramp point must be shifted by the cut's domain time.
        val secondPts = SpeedRampPlanner.sanitizePoints(second)
        assertTrue("second half must keep a valid ramp", secondPts != null)
        assertEquals(0L, secondPts!!.first().localTimeMs)
        assertEquals(cutFactor, secondPts.first().factor, 1e-4f)
        val secondDomainEnd = second.effectiveDurationMs
        assertEquals(secondDomainEnd, secondPts.last().localTimeMs)
        assertEquals(2f, secondPts.last().factor, 1e-4f)
    }

    @Test
    fun `split of a ramped clip keeps total output duration`() {
        // Invariant: the two halves, played with their own rebased ramps,
        // occupy exactly the output footprint the ORIGINAL ramped clip had.
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 1f), SpeedPoint(10_000L, 2f)),
        )
        val before = SpeedRampPlanner.outputDurationMs(clip)
        val halves = TimelineLogic.split(listOf(clip), 3_000L)!!
        val after = halves.sumOf { SpeedRampPlanner.outputDurationMs(it) }
        // Segment quantization: the halves subdivide the ramp at a finer
        // resolution than the original (two 16-segment plans vs one), so the
        // mid-point factor sampling differs by rounding — a few ms on a
        // 10 s domain. Anything beyond a small tolerance would mean the
        // halves describe a DIFFERENT ramp than the clip they came from.
        assertTrue(
            "halves must reconstruct the ramped footprint: before=$before after=$after",
            kotlin.math.abs(after - before) <= 25L,
        )
    }

    @Test
    fun `split without ramps behaves exactly as before`() {
        val clip = Clip(
            id = "c1",
            uri = "content://test/video",
            displayName = "v",
            sourceDurationMs = 20_000,
            width = 1920,
            height = 1080,
            trimStartMs = 0,
            trimEndMs = 10_000,
            speed = 2f,
        )
        val halves = TimelineLogic.split(listOf(clip), 2_500L)!!
        assertEquals(0L, halves[0].trimStartMs)
        assertEquals(5_000L, halves[0].trimEndMs) // 2_500 output * 2 speed
        assertEquals(5_000L, halves[1].trimStartMs)
        assertEquals(10_000L, halves[1].trimEndMs)
        assertTrue(halves[1].speedRamps.isEmpty())
        assertNotEquals(halves[0].id, halves[1].id)
    }

    @Test
    fun `too-short halves of a ramped clip are still rejected`() {
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 1f), SpeedPoint(10_000L, 1f)),
        )
        // Near the clip start: < 100 ms of source on one side -> null.
        assertNull(TimelineLogic.split(listOf(clip), 40L))
    }
}
