package com.onevideog.editor.editor

import com.onevideog.editor.data.OverlayTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.2 (RONDA 5, PONTO 2 — «redimensionar sem saltos»). The corner
 * resize and the rotation are recomputed from the gesture's START on every
 * pointer event — the closed form ([GizmoGeometry.resizeTransform],
 * [GizmoGeometry.rotateTransform]).
 *
 * The bug (code-proven): the gesture applied the ratio to the RUNNING value
 * on every event — `running × dist/start` — so the scale over N events was
 * Π(distᵢ/start), not distₙ/start: any outward drag slammed the scale to
 * the maximum within a few frames and any inward drag to the minimum; the
 * rotation added the whole accumulated angle to an already-rotated value
 * (n× faster than the finger). [GizmoGeometry.compoundedScale] is the old
 * rule, kept as the RED oracle.
 */
class GizmoGestureMathTest {

    // ------------------------------------------------------- resize

    @Test
    fun `the resize follows the finger - N events land exactly on the closed form`() {
        val start = OverlayTransform(x = 0.5f, y = 0.5f, scale = 0.4f, rotationDeg = 15f, opacity = 0.8f)
        val startDist = 100f
        // Ten events, the finger moving out linearly to twice the distance.
        val distances = (1..10).map { startDist + 10f * it }
        var live = start
        for (d in distances) {
            live = GizmoGeometry.resizeTransform(start, startDist, d)
        }
        assertEquals("the final scale is dist_n / start", 0.8f, live.scale, 0.0001f)
        // Only the scale changes: position, rotation and opacity are the start's.
        assertEquals(start.x, live.x, 0f)
        assertEquals(start.y, live.y, 0f)
        assertEquals(start.rotationDeg, live.rotationDeg, 0f)
        assertEquals(start.opacity, live.opacity, 0f)
        // And it is the SAME as one single event to the final distance.
        assertEquals(
            GizmoGeometry.resizeTransform(start, startDist, distances.last()).scale,
            live.scale,
            0f,
        )
    }

    @Test
    fun `a finger back at its start distance restores the start scale`() {
        val start = OverlayTransform(scale = 0.6f)
        var live = start
        for (d in listOf(150f, 120f, 180f, 90f, 100f)) {
            live = GizmoGeometry.resizeTransform(start, 100f, d)
        }
        assertEquals(0.6f, live.scale, 0.0001f)
    }

    @Test
    fun `the OLD rule compounded - the same ten events slammed to the maximum`() {
        val start = OverlayTransform(scale = 0.4f)
        val distances = (1..10).map { 100f + 10f * it }
        val compounded = GizmoGeometry.compoundedScale(start.scale, 100f, distances)
        val closedForm = GizmoGeometry.resizeTransform(start, 100f, distances.last()).scale
        // The old rule: Π(1 + 0.1 i) × 0.4 ≈ 27× → clamped to MAX_SCALE.
        assertEquals(GizmoGeometry.MAX_SCALE, compounded, 0.0001f)
        assertEquals(0.8f, closedForm, 0.0001f)
        assertTrue("the two rules must differ — otherwise this proves nothing", compounded > closedForm)
    }

    @Test
    fun `the OLD rule never came back - a finger returning home stayed enlarged`() {
        val compounded = GizmoGeometry.compoundedScale(0.6f, 100f, listOf(150f, 120f, 100f))
        // 0.6 × 1.5 × 1.2 × 1.0 = 1.08 — not the start 0.6.
        assertEquals(1.08f, compounded, 0.0001f)
        assertEquals(0.6f, GizmoGeometry.resizeTransform(OverlayTransform(scale = 0.6f), 100f, 100f).scale, 0f)
    }

    @Test
    fun `the resize stays inside the shared model range and never divides by zero`() {
        val start = OverlayTransform(scale = 0.4f)
        assertEquals(GizmoGeometry.MAX_SCALE, GizmoGeometry.resizeTransform(start, 100f, 100_000f).scale, 0.0001f)
        assertEquals(GizmoGeometry.MIN_SCALE, GizmoGeometry.resizeTransform(start, 100f, 0f).scale, 0.0001f)
        val degenerate = GizmoGeometry.resizeTransform(start, 0f, 50f)
        assertTrue(degenerate.scale.isFinite() && degenerate.scale > 0f)
    }

    // ------------------------------------------------------- rotate

    @Test
    fun `the rotation follows the finger - the accumulated angle is added ONCE`() {
        val start = OverlayTransform(x = 0.5f, y = 0.5f, scale = 1f, rotationDeg = 10f)
        var accum = 0f
        var live = start
        var last = 0f
        for (now in listOf(5f, 10f, 15f)) {
            accum += GizmoMath.angleDelta(last, now)
            last = now
            live = GizmoGeometry.rotateTransform(start, accum)
        }
        assertEquals(25f, live.rotationDeg, 0.0001f)
        assertEquals(start.scale, live.scale, 0f)
        assertEquals(start.x, live.x, 0f)
    }

    @Test
    fun `the OLD rotation rule ran n-times faster than the finger`() {
        // running + accumulated, with the running value already rotated.
        var running = 10f
        var accum = 0f
        for (delta in listOf(5f, 5f, 5f)) {
            accum += delta
            running += accum
        }
        // 10+5 = 15; 15+10 = 25; 25+15 = 40 — the finger is at 25.
        assertEquals(40f, running, 0.0001f)
        var fixed = 10f
        accum = 0f
        for (delta in listOf(5f, 5f, 5f)) {
            accum += delta
            fixed = GizmoGeometry.rotateTransform(OverlayTransform(rotationDeg = 10f), accum).rotationDeg
        }
        assertEquals(25f, fixed, 0.0001f)
    }

    @Test
    fun `the rotation crosses the atan2 seam without a full-turn jump`() {
        val start = OverlayTransform(rotationDeg = 170f)
        var accum = 0f
        var last = 170f
        for (now in listOf(175f, -179f, -170f)) {
            accum += GizmoMath.angleDelta(last, now)
            last = now
        }
        // 170→175 (+5), 175→-179 (+6 crossing the seam), -179→-170 (+9).
        assertEquals(190f, GizmoGeometry.rotateTransform(start, accum).rotationDeg, 0.001f)
    }

    // ------------------------------------------- gesture wiring contract

    @Test
    fun `the gesture recomputes resize and rotation from the gesture START`() {
        val canvas = java.io.File(
            listOf(
                java.io.File("src/main/java/com/onevideog/editor/ui/editor/OverlayCanvas.kt"),
                java.io.File("app/src/main/java/com/onevideog/editor/ui/editor/OverlayCanvas.kt"),
                java.io.File("../app/src/main/java/com/onevideog/editor/ui/editor/OverlayCanvas.kt"),
            ).first { it.exists() }.path,
        ).readText()
        val gesture = canvas.substringAfter("awaitEachGesture {")
        assertTrue(gesture.contains("val gestureBase = base"))
        assertTrue(
            "the corner resize must apply the shared pure ratio to the GESTURE START scale",
            gesture.contains("GizmoGeometry.proportionalScale(") &&
                gesture.contains("gestureBase!!.scale, scaleStart, dist"),
        )
        assertTrue(
            "the rotation must go through the closed form from the gesture start",
            gesture.contains("GizmoGeometry.rotateTransform("),
        )
        // The compounding expressions are gone from the gesture.
        assertTrue(!gesture.contains("base.scale, scaleStart"))
        assertTrue(!gesture.contains("rotationDeg = base.rotationDeg"))
    }

    @Test
    fun `the gesture layer and the chrome are the clipped STAGE - nothing over the top bar`() {
        val canvas = java.io.File(
            listOf(
                java.io.File("src/main/java/com/onevideog/editor/ui/editor/OverlayCanvas.kt"),
                java.io.File("app/src/main/java/com/onevideog/editor/ui/editor/OverlayCanvas.kt"),
                java.io.File("../app/src/main/java/com/onevideog/editor/ui/editor/OverlayCanvas.kt"),
            ).first { it.exists() }.path,
        ).readText()
        val root = canvas.substringAfter("val contentH_Dp = with(density) { contentH.toDp() }")
            .substringBefore("awaitEachGesture {")
        assertTrue(
            "the root (gesture + chrome) must clipToBounds() BEFORE the pointer input",
            root.indexOf(".clipToBounds()") in 1 until root.indexOf(".pointerInput(Unit)"),
        )
        assertTrue("the content box sits at the content origin", canvas.contains(".offset {") && canvas.contains("currentOrigin.value.x.roundToInt()"))
        assertTrue(
            "the chrome is drawn at the content origin inside the stage",
            canvas.contains("translate(left = origin.x, top = origin.y) {"),
        )
        // One zone radius for both drawing and touch.
        assertTrue(canvas.contains("val zoneR = GizmoGeometry.TOUCH_RADIUS_DP.dp.toPx()"))
        assertTrue(canvas.contains("val zone = GizmoGeometry.TOUCH_RADIUS_DP.dp.toPx()"))
        // The drawing uses the frame extents the hit test uses.
        assertTrue(canvas.contains("GizmoGeometry.frameHalfExtents(halfW, halfH, zone)"))
    }

    @Test
    fun `the stage passes the content origin to the overlay layer`() {
        val stage = java.io.File(
            listOf(
                java.io.File("src/main/java/com/onevideog/editor/ui/editor/PreviewStage.kt"),
                java.io.File("app/src/main/java/com/onevideog/editor/ui/editor/PreviewStage.kt"),
                java.io.File("../app/src/main/java/com/onevideog/editor/ui/editor/PreviewStage.kt"),
            ).first { it.exists() }.path,
        ).readText()
        assertTrue(stage.contains("contentOrigin = { contentOrigin },"))
        assertTrue(stage.contains("(containerW - fitted.width) / 2f"))
        assertTrue(stage.contains("(containerH - fitted.height) / 2f"))
    }
}
