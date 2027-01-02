package com.onevideog.editor.editor

import com.onevideog.editor.data.OverlayTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.1 (RONDA 4, PONTO 9 — «o resultado no preview tem de ser igual ao
 * exportado») — the gizmo gestures write THE shared model
 * ([OverlayTransform], the same fields the preview's placements AND the
 * export's quads evaluate — see OverlayExportParityTest for the full
 * preview↔export parity of this model), with the axis lock and the
 * proportional clamp proven on the pure geometry.
 */
class GizmoGestureModelTest {

    @Test
    fun `the X arrow gesture writes ONLY x into the shared model`() {
        val base = OverlayTransform(x = 0.5f, y = 0.5f, scale = 0.6f)
        val stageW = 1080f
        val dxPx = GizmoGeometry.projectedAxisDelta(30f, 0f, rotationDeg = 0f, GizmoGeometry.Axis.X)
        val next = base.copy(x = (base.x + dxPx / stageW).coerceIn(0f, 1f))
        assertEquals(0.5f + 30f / 1080f, next.x, 1e-4f)
        assertEquals(base.y, next.y)
        assertEquals(base.scale, next.scale)
        assertEquals(base.rotationDeg, next.rotationDeg)
    }

    @Test
    fun `the Y arrow gesture writes ONLY y`() {
        val base = OverlayTransform(x = 0.5f, y = 0.5f)
        val stageH = 1920f
        val dyPx = GizmoGeometry.projectedAxisDelta(0f, -40f, 0f, GizmoGeometry.Axis.Y)
        val next = base.copy(y = (base.y + dyPx / stageH).coerceIn(0f, 1f))
        assertEquals(0.5f - 40f / 1920f, next.y, 1e-4f)
        assertEquals(base.x, next.x)
    }

    @Test
    fun `the free drag writes both - and stays in the model domain`() {
        val base = OverlayTransform(x = 0.5f, y = 0.5f)
        val next = base.copy(
            x = (base.x + 200f / 1080f).coerceIn(0f, 1f),
            y = (base.y + 400f / 1920f).coerceIn(0f, 1f),
        ).withClampedValues()
        assertTrue(next.x in 0f..1f && next.y in 0f..1f)
    }

    @Test
    fun `the corner resize stays in the shared scale range after clamping`() {
        val next = OverlayTransform(scale = GizmoGeometry.proportionalScale(0.6f, 100f, 10_000f))
            .withClampedValues()
        assertTrue(
            "scale must stay in the model's range",
            next.scale in GizmoGeometry.MIN_SCALE..GizmoGeometry.MAX_SCALE,
        )
    }

    @Test
    fun `the rotate gesture accumulates through the shared angle math`() {
        // Same incremental accumulation the preview gesture uses
        // (GizmoMath.angleDelta — seam-safe across ±180°).
        var accum = 0f
        var last = 170f
        for (now in listOf(175f, -179f, -170f)) {
            accum += GizmoMath.angleDelta(last, now)
            last = now
        }
        // 170→175 (+5), 175→-179 (+6 crossing the seam), -179→-170 (+9).
        assertEquals(20f, accum, 0.001f)
    }

    // ---- source contract: the gesture path writes the SHARED model ------

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `the gesture commits through withClampedValues - the same model`() {
        val canvas = source("src/main/java/com/onevideog/editor/ui/editor/OverlayCanvas.kt")
        // Slice from the DETECTOR call (the import also mentions the name).
        val gesture = canvas.substringAfter("awaitEachGesture {")
        assertTrue(
            "the gesture end must commit the clamped shared model",
            gesture.contains("base.withClampedValues()"),
        )
        assertTrue(gesture.contains("GestureMode.MOVE_AXIS_X"))
        assertTrue(gesture.contains("GestureMode.MOVE_AXIS_Y"))
        assertTrue(gesture.contains("GizmoGeometry.projectedAxisDelta"))
        assertTrue(gesture.contains("GizmoGeometry.proportionalScale"))
    }
}
