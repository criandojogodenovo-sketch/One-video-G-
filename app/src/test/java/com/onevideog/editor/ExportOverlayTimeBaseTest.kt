package com.onevideog.editor

import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.OverlayItem
import com.onevideog.editor.data.OverlayKind
import com.onevideog.editor.data.OvgProject
import com.onevideog.editor.editor.ClipEffectPlan
import com.onevideog.editor.editor.CompositionFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.10.0 (AUDIT — export time base, Media3 1.4.1): pins the overlay-window
 * contract for TEXT and IMAGE overlays on the 2nd and 3rd clips of the
 * export sequence, with and without speed, against the REAL Media3 1.4.1
 * time base:
 *
 *  - ClippingMediaPeriod rebases sample timestamps to 0 at the clip window
 *    start (verified in the 1.4.1 sources);
 *  - SpeedChangeEffect divides the rebased timestamps by the speed factor
 *    (SpeedChangeShaderProgram.getOutputTimeUs), so the EFFECT time on a
 *    speeded item equals the clip's OUTPUT/project-local time;
 *  - therefore overlay windows must be planned in the OUTPUT basis
 *    (projectTime - clipStart), exactly what [ClipEffectPlan] does, and the
 *    export item plan ([CompositionFactory.planVideoSequence]) must place
 *    clip 2/3 at the same output positions the windows were computed with.
 *
 * If a future change reintroduces a source-time or trimStart-based mapping
 * (the v0.1.0 bug class "trimStartMs added to the microseconds"), these
 * tests fail BEFORE the exported pixels drift.
 */
class ExportOverlayTimeBaseTest {

    private fun clip(id: String, speed: Float = 1f) = Clip(
        id = id,
        uri = "content://test/$id",
        displayName = id,
        sourceDurationMs = 10_000,
        width = 1920,
        height = 1080,
        trimStartMs = 0,
        trimEndMs = 10_000,
        speed = speed,
    )

    private fun text(id: String, startMs: Long, endMs: Long) = OverlayItem(
        id = id,
        kind = OverlayKind.TEXT,
        startMs = startMs,
        endMs = endMs,
        zOrder = 0,
        text = id,
    )

    private fun image(id: String, startMs: Long, endMs: Long) = OverlayItem(
        id = id,
        kind = OverlayKind.IMAGE,
        startMs = startMs,
        endMs = endMs,
        zOrder = 1,
        uri = "content://test/$id.png",
    )

    // --------------------------------------------- WITH speed on clip 2

    @Test
    fun `clip 2 at speed 2 - text and image windows on the output basis`() {
        // Timeline: A [0,10_000] speed 1 | B [10_000,15_000] speed 2 | C [15_000,25_000].
        val project = OvgProject(
            id = "p",
            name = "p",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(clip("a"), clip("b", speed = 2f), clip("c")),
            overlays = listOf(
                text("t", 8_000, 22_000),
                image("img", 12_000, 28_000),
            ),
        )

        // ---- clip 1 (start 0, output 10_000): only the text overlaps.
        val onA = ClipEffectPlan.overlayWindowsForClip(project, project.clips[0], 0)
        assertEquals(listOf("t"), onA.map { it.overlay.id })
        assertEquals(8_000, onA.single().windowStartLocalMs)
        assertEquals(10_000, onA.single().windowEndLocalMs)

        // ---- clip 2 (start 10_000, output 5_000): BOTH overlap.
        val onB = ClipEffectPlan.overlayWindowsForClip(project, project.clips[1], 10_000)
            .sortedBy { it.overlay.id }
        assertEquals(listOf("img", "t"), onB.map { it.overlay.id })
        val tB = onB.first { it.overlay.id == "t" }
        assertEquals(0L, tB.windowStartLocalMs)      // project 10_000 - clipStart 10_000
        assertEquals(5_000L, tB.windowEndLocalMs)    // min(22_000, 15_000) - 10_000
        val iB = onB.first { it.overlay.id == "img" }
        assertEquals(2_000L, iB.windowStartLocalMs)  // project 12_000 - clipStart 10_000
        assertEquals(5_000L, iB.windowEndLocalMs)

        // ---- clip 3 (start 15_000, output 10_000): both overlap again.
        val onC = ClipEffectPlan.overlayWindowsForClip(project, project.clips[2], 15_000)
            .sortedBy { it.overlay.id }
        assertEquals(listOf("img", "t"), onC.map { it.overlay.id })
        val tC = onC.first { it.overlay.id == "t" }
        assertEquals(0L, tC.windowStartLocalMs)      // max(8_000, 15_000) - 15_000
        assertEquals(7_000L, tC.windowEndLocalMs)    // 22_000 - 15_000
        val iC = onC.first { it.overlay.id == "img" }
        assertEquals(0L, iC.windowStartLocalMs)      // max(12_000, 15_000) - 15_000
        assertEquals(10_000L, iC.windowEndLocalMs)    // min(28_000, 25_000) - 15_000
    }

    @Test
    fun `export item plan places clips 2 and 3 exactly at the windowed positions`() {
        val project = OvgProject(
            id = "p",
            name = "p",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(clip("a"), clip("b", speed = 2f), clip("c")),
        )
        val plan = CompositionFactory.planVideoSequence(project)
        assertEquals(3, plan.size)
        assertEquals(0L, plan[0].outputStartMs)
        assertEquals(10_000L, plan[0].outputDurationMs)
        assertEquals(10_000L, plan[1].outputStartMs)   // clip 2 starts after clip 1
        assertEquals(5_000L, plan[1].outputDurationMs) // 10 s source / speed 2
        assertEquals(2f, plan[1].speed)
        assertEquals(15_000L, plan[2].outputStartMs)
        assertEquals(10_000L, plan[2].outputDurationMs)
        // The plan and the overlay-window basis are the SAME numbers: the
        // window for clip 2 was computed with clipStart 10_000, and the item
        // itself starts at output 10_000 — item-local t=0 IS project 10_000.
        assertTrue(plan[1].outputStartMs == 10_000L)
    }

    // --------------------------------------------- WITHOUT speed

    @Test
    fun `no speed - clip 2 and 3 windows on the identical output basis`() {
        val project = OvgProject(
            id = "p",
            name = "p",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(clip("a"), clip("b"), clip("c")),
            overlays = listOf(
                text("t", 8_000, 22_000),
                image("img", 12_000, 28_000),
            ),
        )
        // Timeline: A [0,10_000], B [10_000,20_000], C [20_000,30_000].
        val onB = ClipEffectPlan.overlayWindowsForClip(project, project.clips[1], 10_000)
            .sortedBy { it.overlay.id }
        val tB = onB.first { it.overlay.id == "t" }
        assertEquals(0L, tB.windowStartLocalMs)
        assertEquals(10_000L, tB.windowEndLocalMs)   // 22_000 - 10_000... clamped to clip end
        val iB = onB.first { it.overlay.id == "img" }
        assertEquals(2_000L, iB.windowStartLocalMs)
        assertEquals(10_000L, iB.windowEndLocalMs)    // min(28_000, 20_000) - 10_000

        val onC = ClipEffectPlan.overlayWindowsForClip(project, project.clips[2], 20_000)
            .sortedBy { it.overlay.id }
        assertEquals(listOf("img", "t"), onC.map { it.overlay.id })
        val tC = onC.first { it.overlay.id == "t" }
        assertEquals(0L, tC.windowStartLocalMs)
        assertEquals(2_000L, tC.windowEndLocalMs)    // 22_000 - 20_000
        val iC = onC.first { it.overlay.id == "img" }
        assertEquals(0L, iC.windowStartLocalMs)
        assertEquals(8_000L, iC.windowEndLocalMs)     // 28_000 - 20_000

        val plan = CompositionFactory.planVideoSequence(project)
        assertEquals(listOf(0L, 10_000L, 20_000L), plan.map { it.outputStartMs })
        assertEquals(listOf(10_000L, 10_000L, 10_000L), plan.map { it.outputDurationMs })
    }

    @Test
    fun `trimmed clip - windows still use output basis, trimStart never added`() {
        // The v0.1.0 bug class: trimStartMs added to the item microseconds.
        // Clip 2 is trimmed [2_000, 7_000] (5 s source, speed 1 -> output
        // 5_000). It starts at 10_000 on the timeline; an overlay at project
        // [11_000, 13_000] must appear at item-local [1_000, 3_000] — NOT at
        // [3_000, 5_000] (source-based) nor [9_000, 11_000] (trim-added).
        val b = Clip(
            id = "b",
            uri = "content://test/b",
            displayName = "b",
            sourceDurationMs = 10_000,
            width = 1920,
            height = 1080,
            trimStartMs = 2_000,
            trimEndMs = 7_000,
        )
        val project = OvgProject(
            id = "p",
            name = "p",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(clip("a"), b),
            overlays = listOf(text("t", 11_000, 13_000)),
        )
        val onB = ClipEffectPlan.overlayWindowsForClip(project, project.clips[1], 10_000)
        assertEquals(listOf("t"), onB.map { it.overlay.id })
        assertEquals(1_000L, onB.single().windowStartLocalMs)
        assertEquals(3_000L, onB.single().windowEndLocalMs)
    }
}
