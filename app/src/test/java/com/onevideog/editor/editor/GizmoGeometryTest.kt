package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * v0.12.1 (RONDA 4, PONTO 9 — «gizmos como num motor de jogo») — the pure
 * gizmo geometry: touch classification with 48 dp zones, axis-locked
 * arrows, proportional corners, the separated delete chip, and the
 * "tiny layer still shows and hits every handle" property.
 */
class GizmoGeometryTest {

    private val zone = 24f   // TOUCH_RADIUS_DP in px units for the tests

    // ---------------------------------------------------- touch zones

    @Test
    fun `the horizontal arrow zone is 48dp around its head`() {
        // A 100×80 layer: the red arrow head sits at (50 + 30, 0) = (80, 0).
        // A touch at (60, 0) is 20 px from the head — INSIDE the 48 dp zone.
        val z = GizmoGeometry.zoneAt(+60f, 0f, halfW = 50f, halfH = 40f, zoneRadiusPx = zone)
        assertEquals(GizmoGeometry.Zone.MOVE_X, z)
    }

    @Test
    fun `the vertical arrow zone is 48dp around its head`() {
        // v0.12.2 (RONDA 5, PONTO 2 — minimum 96 dp frame): an 80 px tall
        // layer gets the 96 px frame, so the green arrow head sits at
        // (0, -(48 + 30)) = (0, -78) (was (0, -70) on the raw box); a touch
        // at (0, -60) is 18 px away. Same assertion, new geometry.
        val z = GizmoGeometry.zoneAt(0f, -60f, halfW = 50f, halfH = 40f, zoneRadiusPx = zone)
        assertEquals(GizmoGeometry.Zone.MOVE_Y, z)
    }

    @Test
    fun `the rotation knob sits BEYOND the vertical arrow`() {
        // v0.12.2 (RONDA 5, PONTO 2 — minimum 96 dp frame): the knob is at
        // (0, -(48 + 30 + 38.4)) = (0, -116.4) and the arrow head at (0, -78);
        // (0, -112) is 4.4 from the knob and 34 from the arrow.
        val z = GizmoGeometry.zoneAt(0f, -112f, halfW = 50f, halfH = 40f, zoneRadiusPx = zone)
        assertEquals(GizmoGeometry.Zone.ROTATE, z)
    }

    @Test
    fun `the delete chip is separate - diagonally past the NE corner`() {
        val z = GizmoGeometry.zoneAt(+85f, -85f, halfW = 50f, halfH = 40f, zoneRadiusPx = zone)
        // delete centre: (50 + 36, -(40 + 36)) = (86, -76); (85, -85) is ~9.05 away.
        assertEquals(GizmoGeometry.Zone.DELETE, z)
    }

    @Test
    fun `the FOUR corners each have a zone`() {
        for ((x, y, expected) in listOf(
            Triple(-50f, -40f, GizmoGeometry.Zone.RESIZE_NW),
            Triple(50f, -40f, GizmoGeometry.Zone.RESIZE_NE),
            Triple(-50f, 40f, GizmoGeometry.Zone.RESIZE_SW),
            Triple(50f, 40f, GizmoGeometry.Zone.RESIZE_SE),
        )) {
            val z = GizmoGeometry.zoneAt(x, y, halfW = 50f, halfH = 40f, zoneRadiusPx = zone)
            assertEquals(expected, z)
        }
    }

    @Test
    fun `inside the box with no handle hit is the FREE move`() {
        assertEquals(
            GizmoGeometry.Zone.MOVE_FREE,
            GizmoGeometry.zoneAt(0f, 0f, halfW = 50f, halfH = 40f, zoneRadiusPx = zone),
        )
        assertEquals(
            GizmoGeometry.Zone.MOVE_FREE,
            GizmoGeometry.zoneAt(20f, 10f, halfW = 50f, halfH = 40f, zoneRadiusPx = zone),
        )
    }

    @Test
    fun `far outside everything is NONE`() {
        assertEquals(
            GizmoGeometry.Zone.NONE,
            GizmoGeometry.zoneAt(500f, 500f, halfW = 50f, halfH = 40f, zoneRadiusPx = zone),
        )
    }

    // --------------------------------------------- the tiny-layer property

    @Test
    fun `a TINY layer still shows and hits every handle`() {
        // A 4×4 px layer: every handle sits at least zoneRadius × 1.25
        // (30 px) outside the box, so its full 48 dp touch zone is intact.
        val halfW = 2f
        val halfH = 2f
        val minOffset = GizmoGeometry.minHandleOffsetPx(halfW, halfH, zone)
        assertTrue("handles must clear the tiny box", minOffset >= zone)
        // And the handle hits still classify. v0.12.2 (RONDA 5, PONTO 2 —
        // minimum 96 dp frame): a 4×4 px layer gets the 96 px frame, so the
        // arrow head sits at (48 + 30, 0) — 76 px clear of the box (was 30).
        assertEquals(
            GizmoGeometry.Zone.MOVE_X,
            GizmoGeometry.zoneAt(48f + 30f, 0f, halfW, halfH, zone),
        )
        assertEquals(
            GizmoGeometry.Zone.MOVE_Y,
            GizmoGeometry.zoneAt(0f, -(48f + 30f), halfW, halfH, zone),
        )
        assertEquals(
            GizmoGeometry.Zone.ROTATE,
            GizmoGeometry.zoneAt(0f, -(48f + 30f + 38.4f), halfW, halfH, zone),
        )
    }

    @Test
    fun `the handle zones never overlap the layer content`() {
        // For a normal layer the arrows/rotate/delete clear the box by at
        // least the arrow stem (30 px) — the handles stay OUT of the box.
        val minOffset = GizmoGeometry.minHandleOffsetPx(halfW = 50f, halfH = 40f, zoneRadiusPx = zone)
        assertTrue(minOffset >= 24f)
    }

    // ------------------------------------------------------ axis locking

    @Test
    fun `the X arrow locks the horizontal axis - diagonal finger stays X`() {
        // A 45° drag on the red arrow (rotation 0) applies ONLY the X part.
        val delta = GizmoGeometry.projectedAxisDelta(30f, 30f, rotationDeg = 0f, GizmoGeometry.Axis.X)
        assertEquals(30f, delta, 0.001f)
        val deltaY = GizmoGeometry.projectedAxisDelta(30f, 30f, rotationDeg = 0f, GizmoGeometry.Axis.Y)
        assertEquals(30f, deltaY, 0.001f)
    }

    @Test
    fun `the Y arrow ignores the horizontal component`() {
        val deltaY = GizmoGeometry.projectedAxisDelta(100f, -50f, 0f, GizmoGeometry.Axis.Y)
        assertEquals(-50f, deltaY, 0.001f)
    }

    @Test
    fun `the axes follow the layer's rotation`() {
        // Layer rotated 90°: its local X axis now points screen-DOWN.
        val delta = GizmoGeometry.projectedAxisDelta(0f, 20f, rotationDeg = 90f, GizmoGeometry.Axis.X)
        assertEquals(20f, delta, 0.001f)
        // And its local Y axis now points screen-LEFT: dragging left moves
        // along the layer's own vertical.
        val deltaY = GizmoGeometry.projectedAxisDelta(-20f, 0f, rotationDeg = 90f, GizmoGeometry.Axis.Y)
        assertEquals(20f, deltaY, 0.001f)
    }

    @Test
    fun `a 45 degree rotated layer splits a screen drag onto both axes`() {
        val x = GizmoGeometry.projectedAxisDelta(10f, 0f, rotationDeg = 45f, GizmoGeometry.Axis.X)
        val y = GizmoGeometry.projectedAxisDelta(10f, 0f, rotationDeg = 45f, GizmoGeometry.Axis.Y)
        // The axes are perpendicular: the SAME screen drag has equal-and-
        // OPPOSITE components on them at 45° (the local X axis points
        // down-right, the local Y axis down-left on screen).
        assertEquals(-x, y, 0.01f)
        assertTrue(abs(x) > 5f && abs(y) > 5f)
    }

    // --------------------------------------------- proportional resize

    @Test
    fun `corner resize is proportional - the distance ratio scales uniformly`() {
        // Drag from 100 px to 150 px from the centre: 1.5× the scale.
        val s = GizmoGeometry.proportionalScale(0.6f, startDistPx = 100f, nowDistPx = 150f)
        assertEquals(0.9f, s, 0.001f)
    }

    @Test
    fun `corner resize clamps to the model range`() {
        assertEquals(
            GizmoGeometry.MAX_SCALE,
            GizmoGeometry.proportionalScale(0.6f, 100f, 100_000f),
            0.0001f,
        )
        assertEquals(
            GizmoGeometry.MIN_SCALE,
            GizmoGeometry.proportionalScale(0.6f, 100f, 0f),
            0.0001f,
        )
    }

    @Test
    fun `a degenerate start distance never divides by zero`() {
        val s = GizmoGeometry.proportionalScale(0.6f, startDistPx = 0f, nowDistPx = 50f)
        assertTrue(s.isFinite() && s > 0f)
    }

    // ---------------------------------------------------- touch target

    @Test
    fun `the touch target is 48dp`() {
        assertEquals(48f, GizmoGeometry.TOUCH_TARGET_DP)
        assertEquals(24f, GizmoGeometry.TOUCH_RADIUS_DP)
    }

    @Test
    fun `every handle zone is reachable even when the layer sits at the margin`() {
        // Handles live OUTSIDE the box on stems: a touch 24 px outside the
        // layer's edge still hits the X arrow (the arrow head's zone
        // extends back over the box edge by design).
        val z = GizmoGeometry.zoneAt(50f + 24f, 0f, halfW = 50f, halfH = 40f, zoneRadiusPx = zone)
        assertEquals(GizmoGeometry.Zone.MOVE_X, z)
    }
}
