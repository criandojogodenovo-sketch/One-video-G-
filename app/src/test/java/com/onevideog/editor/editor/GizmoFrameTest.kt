package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/**
 * v0.12.2 (RONDA 5, PONTO 2 — «as pegas ganham ao corpo e em texto pequeno
 * arrastar redimensiona»): the gizmo FRAME rules, pure —
 *
 *  - a touch INSIDE the content ALWAYS moves (no handle zone may cover the
 *    body);
 *  - a minimum frame of 96 dp: the handles sit on the frame, OUTSIDE the
 *    content; drawing and touch share [GizmoGeometry.frameHalfExtents] +
 *    [GizmoGeometry.localHandles];
 *  - a minimum selection target of 48 dp;
 *  - tested on the reported boxes — 37×60 px and 65×27 px — at three phone
 *    densities.
 *
 * RED on the pre-fix tree: [GizmoGeometry.zoneAt] tested the handles FIRST;
 * on a 37×60 px text at density 2.75 every 66 px zone covered the whole box
 * and the centre classified as a corner RESIZE (see `the OLD rule` below for
 * the reproduction).
 */
class GizmoFrameTest {

    /** Phone densities: 2.0 (420 dpi), 2.75 (440 dpi), 3.5 (xxxhdpi). */
    private val densities = listOf(2.0f, 2.75f, 3.5f)

    /** The reported boxes (px): width to height. */
    private val boxes = listOf(37f to 60f, 65f to 27f)

    private fun zone(density: Float) = GizmoGeometry.TOUCH_RADIUS_DP * density

    // -------------------------------------------------------- rule 1

    @Test
    fun `a touch INSIDE the content ALWAYS moves - the reported boxes`() {
        for (density in densities) {
            val z = zone(density)
            for ((w, h) in boxes) {
                val halfW = w / 2f
                val halfH = h / 2f
                // Centre and a grid of strictly-inside points.
                val inside = listOf(0f to 0f) + (-2..2).flatMap { ix ->
                    (-2..2).map { iy -> ix * halfW / 3f to iy * halfH / 3f }
                }
                for ((x, y) in inside) {
                    val zoneAt = GizmoGeometry.zoneAt(x, y, halfW, halfH, z)
                    assertEquals(
                        "density=$density box=${w}x$h at ($x,$y) must MOVE, got $zoneAt",
                        GizmoGeometry.Zone.MOVE_FREE,
                        zoneAt,
                    )
                }
            }
        }
    }

    @Test
    fun `the OLD rule - handles first - misread the body of a small text`() {
        // The pre-v0.12.2 classification (handles first, body as the
        // fallback) reproduced from the same handle layout: for the reported
        // boxes the CENTRE lies inside a corner peg's 48 dp zone — the old
        // zoneAt returned a RESIZE (or worse), never the free move.
        val density = 2.75f
        val z = zone(density)
        for ((w, h) in boxes) {
            val halfW = w / 2f
            val halfH = h / 2f
            val handles = GizmoGeometry.localHandles(halfW, halfH, z)
            val corners = listOf(handles.nw, handles.ne, handles.sw, handles.se)
            val nearestCorner = corners.minOf { (x, y) -> hypot(0f - x, 0f - y) }
            assertTrue(
                "box=${w}x$h: the centre must be inside a corner zone for the OLD rule to bite",
                nearestCorner <= z,
            )
            // With rule 1 the same centre is the free move.
            assertEquals(
                GizmoGeometry.Zone.MOVE_FREE,
                GizmoGeometry.zoneAt(0f, 0f, halfW, halfH, z),
            )
        }
    }

    @Test
    fun `a large layer keeps the free body too - and its own corners still resize`() {
        // A 100×80 layer (the GizmoGeometryTest fixture): strictly inside →
        // move; exactly on a corner → resize (the boundary belongs to the
        // handle; the INSIDE of the corner belongs to the body).
        val z = 24f
        assertEquals(GizmoGeometry.Zone.MOVE_FREE, GizmoGeometry.zoneAt(49f, 39f, 50f, 40f, z))
        assertEquals(GizmoGeometry.Zone.MOVE_FREE, GizmoGeometry.zoneAt(-49.9f, 0f, 50f, 40f, z))
        assertEquals(GizmoGeometry.Zone.RESIZE_SE, GizmoGeometry.zoneAt(50f, 48f, 50f, 40f, z))
        // A touch 10 px INSIDE the SE corner used to resize — now it moves.
        assertEquals(GizmoGeometry.Zone.MOVE_FREE, GizmoGeometry.zoneAt(45f, 35f, 50f, 40f, z))
    }

    // -------------------------------------------------------- rule 2

    @Test
    fun `the frame is never smaller than 96 dp`() {
        assertEquals(96f, GizmoGeometry.MIN_FRAME_DP, 0f)
        for (density in densities) {
            val z = zone(density)
            val minHalf = GizmoGeometry.minFrameHalfPx(z)
            assertEquals("48 dp in px", 48f * density, minHalf, 0.001f)
            for ((w, h) in boxes) {
                val frame = GizmoGeometry.frameHalfExtents(w / 2f, h / 2f, z)
                assertEquals(96f * density, frame.halfW * 2f, 0.001f)
                assertEquals(96f * density, frame.halfH * 2f, 0.001f)
                assertTrue(GizmoGeometry.usesMinimumFrame(w / 2f, h / 2f, z))
            }
            // A layer wider than 96 dp keeps its own width as the frame.
            val wide = GizmoGeometry.frameHalfExtents(60f * density, 10f * density, z)
            assertEquals(60f * density, wide.halfW, 0.001f)
            assertEquals(48f * density, wide.halfH, 0.001f)
        }
    }

    @Test
    fun `every handle sits OUTSIDE the content - and is hit exactly where it sits`() {
        for (density in densities) {
            val z = zone(density)
            for ((w, h) in boxes) {
                val halfW = w / 2f
                val halfH = h / 2f
                val frame = GizmoGeometry.frameHalfExtents(halfW, halfH, z)
                val handles = GizmoGeometry.localHandles(frame.halfW, frame.halfH, z)
                val all = listOf(
                    GizmoGeometry.Zone.MOVE_X to handles.moveX,
                    GizmoGeometry.Zone.MOVE_Y to handles.moveY,
                    GizmoGeometry.Zone.ROTATE to handles.rotate,
                    GizmoGeometry.Zone.RESIZE_NW to handles.nw,
                    GizmoGeometry.Zone.RESIZE_NE to handles.ne,
                    GizmoGeometry.Zone.RESIZE_SW to handles.sw,
                    GizmoGeometry.Zone.RESIZE_SE to handles.se,
                    GizmoGeometry.Zone.DELETE to handles.delete,
                )
                for ((expected, centre) in all) {
                    val (x, y) = centre
                    // OUTSIDE the content: every handle centre clears the
                    // content by at least the frame's growth (≥ 18 dp on the
                    // narrow side, ≥ 36 dp on the other).
                    assertFalse(GizmoGeometry.insideContent(x, y, halfW, halfH))
                    val dx = (abs(x) - halfW).coerceAtLeast(0f)
                    val dy = (abs(y) - halfH).coerceAtLeast(0f)
                    assertTrue("handle $expected too close to the content", hypot(dx, dy) >= 18f * density)
                    // HIT exactly at its centre (draw == touch).
                    assertEquals(
                        "density=$density box=${w}x$h handle $expected",
                        expected,
                        GizmoGeometry.zoneAt(x, y, halfW, halfH, z),
                    )
                }
                // The corner pegs' zones do not overlap each other: adjacent
                // pegs are 96 dp apart = two 48 dp zones.
                val pegGap = hypot(handles.ne.first - handles.nw.first, handles.ne.second - handles.nw.second)
                assertEquals(96f * density, pegGap, 0.01f)
            }
        }
    }

    @Test
    fun `the stem handles clear the content by more than a touch target`() {
        for (density in densities) {
            val z = zone(density)
            for ((w, h) in boxes) {
                val minOffset = GizmoGeometry.minHandleOffsetPx(w / 2f, h / 2f, z)
                assertTrue("minOffset=$minOffset", minOffset >= z)
            }
        }
    }

    @Test
    fun `no handle zone reaches the content of a small text`() {
        // The stronger property behind rule 1 on the reported boxes: with
        // the 96 dp frame, every handle's whole 48 dp zone lies OUTSIDE the
        // content — the closest content point is farther than the zone.
        for (density in densities) {
            val z = zone(density)
            for ((w, h) in boxes) {
                val halfW = w / 2f
                val halfH = h / 2f
                val frame = GizmoGeometry.frameHalfExtents(halfW, halfH, z)
                val handles = GizmoGeometry.localHandles(frame.halfW, frame.halfH, z)
                val all = listOf(
                    handles.moveX, handles.moveY, handles.rotate,
                    handles.nw, handles.ne, handles.sw, handles.se, handles.delete,
                )
                for ((hx, hy) in all) {
                    val dx = (abs(hx) - halfW).coerceAtLeast(0f)
                    val dy = (abs(hy) - halfH).coerceAtLeast(0f)
                    assertTrue(
                        "density=$density box=${w}x$h handle ($hx,$hy) zone reaches the content",
                        hypot(dx, dy) > z,
                    )
                }
            }
        }
    }

    @Test
    fun `a touch inside a handle zone but inside the content still moves`() {
        // Rule 1 beats the handles where they DO overlap — a large layer's
        // corner peg sits ON its corner and its zone reaches inside the
        // content: a point there moves (it used to resize).
        val z = 24f
        val peg = GizmoGeometry.localHandles(50f, 48f, z).se   // (50, 48)
        for ((x, y) in listOf(45f to 35f, 40f to 38f, 49f to 30f)) {
            assertTrue("($x,$y) must be within the SE peg's zone", hypot(x - peg.first, y - peg.second) <= z)
            assertEquals(GizmoGeometry.Zone.MOVE_FREE, GizmoGeometry.zoneAt(x, y, 50f, 40f, z))
        }
    }

    @Test
    fun `outside the frame with no handle is NONE - the strip around a small text`() {
        val z = zone(2.75f)
        val halfW = 37f / 2f
        val halfH = 60f / 2f
        // The frame's top edge midway between the pegs (48 dp from each)
        // and the right edge midway (the X arrow head is 30 dp further out
        // — beyond its 24 dp zone): no handle there.
        assertEquals(GizmoGeometry.Zone.NONE, GizmoGeometry.zoneAt(0f, -(48f * 2.75f), halfW, halfH, z))
        assertEquals(GizmoGeometry.Zone.NONE, GizmoGeometry.zoneAt(48f * 2.75f, 0f, halfW, halfH, z))
        // Far outside everything.
        assertEquals(GizmoGeometry.Zone.NONE, GizmoGeometry.zoneAt(500f, 500f, halfW, halfH, z))
    }

    // -------------------------------------------------------- rule 3

    @Test
    fun `the selection target is at least 48 dp`() {
        assertEquals(48f, GizmoGeometry.MIN_SELECTION_DP, 0f)
        for (density in densities) {
            val z = zone(density)
            for ((w, h) in boxes) {
                val sel = GizmoGeometry.selectionHalfExtents(w / 2f, h / 2f, z)
                assertEquals(24f * density, sel.halfW, 0.001f)
                assertEquals(24f * density, sel.halfH, 0.001f)
            }
            // A large layer selects by its own box.
            val big = GizmoGeometry.selectionHalfExtents(80f * density, 80f * density, z)
            assertEquals(80f * density, big.halfW, 0.001f)
        }
    }

    // ------------------------------------------- draw == touch contract

    @Test
    fun `drawing and touching consume the SAME frame and handle layout`() {
        // The frame is a pure function of (content, zone): both the drawing
        // (OverlayCanvas.drawSelectionChrome) and the hit test (zoneAt)
        // call frameHalfExtents + localHandles — same inputs, same outputs.
        val z = zone(3.5f)
        val frame = GizmoGeometry.frameHalfExtents(32.5f, 13.5f, z)
        val handles = GizmoGeometry.localHandles(frame.halfW, frame.halfH, z)
        // The hit at every handle centre is that handle (the drawing puts
        // the handle exactly there).
        assertEquals(GizmoGeometry.Zone.MOVE_X, GizmoGeometry.zoneAt(handles.moveX.first, handles.moveX.second, 32.5f, 13.5f, z))
        assertEquals(GizmoGeometry.Zone.MOVE_Y, GizmoGeometry.zoneAt(handles.moveY.first, handles.moveY.second, 32.5f, 13.5f, z))
        assertEquals(GizmoGeometry.Zone.ROTATE, GizmoGeometry.zoneAt(handles.rotate.first, handles.rotate.second, 32.5f, 13.5f, z))
        assertEquals(GizmoGeometry.Zone.DELETE, GizmoGeometry.zoneAt(handles.delete.first, handles.delete.second, 32.5f, 13.5f, z))
        assertEquals(GizmoGeometry.Zone.RESIZE_NW, GizmoGeometry.zoneAt(handles.nw.first, handles.nw.second, 32.5f, 13.5f, z))
        assertEquals(GizmoGeometry.Zone.RESIZE_NE, GizmoGeometry.zoneAt(handles.ne.first, handles.ne.second, 32.5f, 13.5f, z))
        assertEquals(GizmoGeometry.Zone.RESIZE_SW, GizmoGeometry.zoneAt(handles.sw.first, handles.sw.second, 32.5f, 13.5f, z))
        assertEquals(GizmoGeometry.Zone.RESIZE_SE, GizmoGeometry.zoneAt(handles.se.first, handles.se.second, 32.5f, 13.5f, z))
    }
}
