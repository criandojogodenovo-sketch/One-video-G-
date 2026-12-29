package com.onevideog.editor

import com.onevideog.editor.data.AudioClipItem
import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.OverlayItem
import com.onevideog.editor.data.OverlayKind
import com.onevideog.editor.data.OvgProject
import com.onevideog.editor.data.SpeedPoint
import com.onevideog.editor.editor.SpeedRampPlanner
import com.onevideog.editor.editor.ClipKind
import com.onevideog.editor.editor.TimelineClips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.10.0 (AUDIT c): [TimelineClips] must derive the video clip windows from
 * the RAMP-AWARE footprint ([SpeedRampPlanner.outputDurationMs]) — the same
 * number [ProjectMath]/[TimelineLogic]/export composition read — not from
 * [Clip.effectiveDurationMs], which ignores the ramp and therefore disagrees
 * with the timeline the rest of the app draws and exports.
 *
 * A ramped clip drawn with the constant-speed duration is LONGER on the
 * timeline than the same clip in the export composition: overlay bars and
 * audio bars align to a video track that does not match the real one.
 */
class TimelineClipsRampTest {

    private fun rampedClip(
        ramps: List<SpeedPoint>,
        trimStart: Long = 0L,
        trimEnd: Long = 10_000L,
    ) = Clip(
        id = "c1",
        uri = "content://test/video",
        displayName = "v",
        sourceDurationMs = 20_000,
        width = 1920,
        height = 1080,
        trimStartMs = trimStart,
        trimEndMs = trimEnd,
        speed = 1f,
        speedRamps = ramps,
    )

    @Test
    fun `video window uses the ramp-aware footprint`() {
        // 1x -> 3x linear over the domain: the output footprint is shorter
        // than the constant-speed duration (10_000).
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 1f), SpeedPoint(10_000L, 3f)),
        )
        val project = OvgProject(
            id = "p",
            name = "p",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(clip),
        )

        val expected = SpeedRampPlanner.outputDurationMs(clip)
        assertTrue(expected < 10_000L) // the ramp actually compresses time

        val windows = TimelineClips.all(project).filter { it.kind == ClipKind.VIDEO }
        assertEquals(1, windows.size)
        assertEquals(0L, windows[0].startMs)
        assertEquals(expected, windows[0].endMs)
        assertEquals(expected, windows[0].durationMs)
    }

    @Test
    fun `a second clip starts after the first clip ramp-aware footprint`() {
        // Clip 1 ramped (shorter footprint), clip 2 plain: the second video
        // window must start exactly where the RAMPED first clip ends — the
        // position every other timeline consumer ([TimelineLogic.clipStartMs])
        // already reports.
        val first = rampedClip(
            ramps = listOf(SpeedPoint(0L, 1f), SpeedPoint(10_000L, 3f)),
        )
        val second = Clip(
            id = "c2",
            uri = "content://test/video2",
            displayName = "v2",
            sourceDurationMs = 8_000,
            width = 1920,
            height = 1080,
            trimStartMs = 0,
            trimEndMs = 8_000,
        )
        val project = OvgProject(
            id = "p",
            name = "p",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(first, second),
        )

        val rampedFootprint = SpeedRampPlanner.outputDurationMs(first)
        val videos = TimelineClips.all(project).filter { it.kind == ClipKind.VIDEO }
        assertEquals(2, videos.size)
        assertEquals(rampedFootprint, videos[0].endMs)
        assertEquals(rampedFootprint, videos[1].startMs)
        assertEquals(rampedFootprint + 8_000L, videos[1].endMs)
    }

    @Test
    fun `isActiveAt at the real ramped end is false for video clips`() {
        // The unified view answers "is this clip under the playhead" — with
        // the constant-speed duration the answer is wrong past the real end.
        val clip = rampedClip(
            ramps = listOf(SpeedPoint(0L, 1f), SpeedPoint(10_000L, 3f)),
        )
        val project = OvgProject(
            id = "p",
            name = "p",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(clip),
        )
        val atMs = SpeedRampPlanner.outputDurationMs(clip) + 500L
        val windows = TimelineClips.all(project).filter { it.kind == ClipKind.VIDEO }
        with(TimelineClips) {
            assertTrue(windows.none { it.isActiveAt(atMs) })
        }
    }

    @Test
    fun `constant-speed clips keep the exact pre-ramp windows`() {
        // Regression guard: without ramps (or with a single-point ramp) the
        // window must stay (trimEnd-trimStart)/speed, byte-compatible.
        val plain = Clip(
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
        val project = OvgProject(
            id = "p",
            name = "p",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(plain),
            overlays = listOf(
                OverlayItem(
                    id = "t",
                    kind = OverlayKind.TEXT,
                    startMs = 0,
                    endMs = 4_000,
                    zOrder = 0,
                    text = "t",
                ),
            ),
            audioClips = listOf(
                AudioClipItem(
                    id = "a",
                    uri = "content://test/audio",
                    displayName = "a",
                    sourceDurationMs = 9_000,
                    startMs = 0,
                    trimStartMs = 0,
                    trimEndMs = 9_000,
                ),
            ),
        )
        val all = TimelineClips.all(project)
        val video = all.first { it.kind == ClipKind.VIDEO }
        assertEquals(0L, video.startMs)
        assertEquals(5_000L, video.endMs) // 10 s source / speed 2
        val text = all.first { it.kind == ClipKind.TEXT }
        assertEquals(0L, text.startMs)
        assertEquals(4_000L, text.endMs)
        val audio = all.first { it.kind == ClipKind.AUDIO }
        assertEquals(0L, audio.startMs)
        assertEquals(9_000L, audio.endMs)
    }
}
