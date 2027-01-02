package com.onevideog.editor.editor

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * v0.12.1 (RONDA 4, PONTO 9 — «gizmos como num motor de jogo») — the pure
 * geometry of the overlay gizmo, in LOCAL space (the overlay's own rotated
 * frame; y-down, centre at 0,0):
 *
 *  - MOVE: a RED horizontal arrow (blocks the X axis), a GREEN vertical
 *    arrow (blocks the Y axis), and FREE drag on the body/centre;
 *  - ROTATE: a knob with an ARC + curved-arrow icon ABOVE the vertical
 *    arrow (NEVER an X);
 *  - RESIZE: the FOUR corners, proportional (uniform scale);
 *  - DELETE: a SEPARATE chip beyond the NE corner, outside every other
 *    handle;
 *  - every handle's TOUCH zone is [TOUCH_TARGET_DP] (48 dp) wide, and the
 *    handles sit OUTSIDE the bounding box on stems — a TINY layer (even a
 *    few px) still shows and hits every handle, and handles of layers near
 *    the stage margin are reachable OUTSIDE the layer's box.
 *
 * v0.12.2 (RONDA 5, PONTO 2 — «as pegas ganham ao corpo e em texto pequeno
 * arrastar redimensiona»). Three rules added, all decided here:
 *
 *  1. **A touch INSIDE the content ALWAYS moves.** [zoneAt] used to test
 *     the handles FIRST and fall back to the free move — on a small text
 *     (37×60 px, 65×27 px) every 48 dp handle zone covered the whole box,
 *     so a plain drag resized, rotated or deleted instead of moving. The
 *     content box is now tested BEFORE any handle.
 *  2. **A minimum FRAME of [MIN_FRAME_DP] (96 dp).** The handles no longer
 *     sit on a tiny layer's box: they sit on a frame that is never smaller
 *     than 96 dp ([frameHalfExtents]) — the four corner pegs' 48 dp zones
 *     stay apart and every handle is well OUTSIDE the content. The frame
 *     only ever GROWS a small box; a layer larger than the minimum keeps
 *     its own box as the frame.
 *  3. **A minimum SELECTION target of [MIN_SELECTION_DP] (48 dp)** — a tap
 *     selects a small layer within at least that box ([selectionHalfExtents]).
 *
 * «Desenho e toque iguais»: the drawing consumes the SAME
 * [frameHalfExtents] + [localHandles] the hit test uses.
 *
 * «Redimensionar sem saltos»: [resizeTransform] / [rotateTransform] apply
 * the gesture RELATIVE TO ITS START — never to the running value (the old
 * per-event `base.scale × dist/start` compounded: an outward drag slammed
 * to the maximum scale within a few frames, and the rotation accelerated).
 *
 * Pure — JVM-tested (GizmoGeometryTest, GizmoFrameTest, GizmoGestureMathTest).
 */
object GizmoGeometry {

    /** Full touch-target diameter of every handle (dp) — 48 dp guidance. */
    const val TOUCH_TARGET_DP = 48f

    /** The hit radius (dp) — half the target. */
    const val TOUCH_RADIUS_DP = TOUCH_TARGET_DP / 2f

    /**
     * v0.12.2 (PONTO 2): the gizmo frame's minimum SIDE (dp). 96 dp = two
     * touch targets: the four corner pegs sit 96 dp apart, so their 48 dp
     * zones touch without overlapping, and on a tiny layer every handle is
     * at least 48 dp outside the content.
     */
    const val MIN_FRAME_DP = 96f

    /** v0.12.2 (PONTO 2): the minimum SELECTION target side (dp). */
    const val MIN_SELECTION_DP = 48f

    /** Scale clamps shared by the corner resize and the pinch. */
    const val MIN_SCALE = 0.05f
    const val MAX_SCALE = 1.6f

    /** The gizmo's interaction zones. */
    enum class Zone {
        /** Horizontal arrow — drag locked to the overlay's X axis. */
        MOVE_X,
        /** Vertical arrow — drag locked to the overlay's Y axis. */
        MOVE_Y,
        /** The layer body / centre — free drag (x and y). */
        MOVE_FREE,
        /** The rotation knob (arc + curved arrow). */
        ROTATE,
        /** Top-left resize corner. */
        RESIZE_NW,
        /** Top-right resize corner. */
        RESIZE_NE,
        /** Bottom-left resize corner. */
        RESIZE_SW,
        /** Bottom-right resize corner. */
        RESIZE_SE,
        /** The separate delete chip. */
        DELETE,
        /** Nothing hit. */
        NONE,
    }

    /** The overlay's own axis (local frame, after rotation). */
    enum class Axis { X, Y }

    /** Handle centre positions in LOCAL space (stems resolved in px). */
    data class LocalHandles(
        val moveX: Pair<Float, Float>,
        val moveY: Pair<Float, Float>,
        val rotate: Pair<Float, Float>,
        val nw: Pair<Float, Float>,
        val ne: Pair<Float, Float>,
        val sw: Pair<Float, Float>,
        val se: Pair<Float, Float>,
        val delete: Pair<Float, Float>,
    )

    /** The frame half-extents (px) of a gizmo: width and height. */
    data class Frame(val halfW: Float, val halfH: Float)

    /**
     * v0.12.2 (PONTO 2): the minimum frame's half side in px — derived from
     * the zone radius so drawing and hit-testing can never disagree:
     * 96 dp / 2 = 48 dp = 2 × [TOUCH_RADIUS_DP].
     */
    fun minFrameHalfPx(zoneRadiusPx: Float): Float = zoneRadiusPx * 2f

    /**
     * v0.12.2 (PONTO 2): the FRAME the handles sit on — the content box
     * (`halfW × halfH`), never smaller than [MIN_FRAME_DP]. A large layer
     * keeps its own box; a small one gets the minimum frame centred on it,
     * so the handles are OUTSIDE the content and the body stays a pure
     * move zone.
     */
    fun frameHalfExtents(halfW: Float, halfH: Float, zoneRadiusPx: Float): Frame {
        val minHalf = minFrameHalfPx(zoneRadiusPx)
        return Frame(
            halfW = if (halfW >= minHalf) halfW else minHalf,
            halfH = if (halfH >= minHalf) halfH else minHalf,
        )
    }

    /**
     * v0.12.2 (PONTO 2): the SELECTION half-extents — the content box, never
     * smaller than [MIN_SELECTION_DP]: a tap within 48 dp (at least) of a
     * small layer's centre selects it.
     */
    fun selectionHalfExtents(halfW: Float, halfH: Float, zoneRadiusPx: Float): Frame {
        val minHalf = zoneRadiusPx // 48 dp / 2 = 24 dp = TOUCH_RADIUS_DP
        return Frame(
            halfW = if (halfW >= minHalf) halfW else minHalf,
            halfH = if (halfH >= minHalf) halfH else minHalf,
        )
    }

    /** True when a LOCAL point is strictly inside the content box. */
    fun insideContent(localX: Float, localY: Float, halfW: Float, halfH: Float): Boolean =
        localX > -halfW && localX < halfW && localY > -halfH && localY < halfH

    /**
     * The handle centres of a FRAME `halfW × halfH` (px, LOCAL space) with
     * hit radius [zoneRadiusPx]: the axis arrows sit `zoneRadius × 1.25`
     * beyond the frame edges, the rotation knob a further zone beyond the
     * vertical arrow (so the two never merge), and the delete chip
     * diagonally past the NE corner. v0.12.2: callers pass the
     * [frameHalfExtents] of the content — never a box smaller than the
     * minimum frame.
     */
    fun localHandles(halfW: Float, halfH: Float, zoneRadiusPx: Float): LocalHandles {
        val arrowStem = zoneRadiusPx * 1.25f
        val rotateStem = arrowStem + zoneRadiusPx * 1.6f
        val deleteGap = zoneRadiusPx * 1.5f
        return LocalHandles(
            moveX = (halfW + arrowStem) to 0f,
            moveY = 0f to -(halfH + arrowStem),
            rotate = 0f to -(halfH + rotateStem),
            nw = -halfW to -halfH,
            ne = halfW to -halfH,
            sw = -halfW to halfH,
            se = halfW to halfH,
            delete = (halfW + deleteGap) to -(halfH + deleteGap),
        )
    }

    /**
     * The zone hit by a LOCAL-space touch point over a content box
     * `halfW × halfH`:
     *
     * v0.12.2 (PONTO 2): a point INSIDE the content is [Zone.MOVE_FREE] —
     * always, before any handle is considered (rule 1). Outside the
     * content, the handle on the minimum [frameHalfExtents] whose centre is
     * the CLOSEST and within [zoneRadiusPx] wins; ties resolved by the
     * declared priority (DELETE > ROTATE > arrows > corners). No handle —
     * [Zone.NONE].
     */
    fun zoneAt(
        localX: Float,
        localY: Float,
        halfW: Float,
        halfH: Float,
        zoneRadiusPx: Float,
    ): Zone {
        if (insideContent(localX, localY, halfW, halfH)) {
            // Rule 1: the content ALWAYS moves — no handle zone may cover
            // the body, however small the layer is.
            return Zone.MOVE_FREE
        }
        val frame = frameHalfExtents(halfW, halfH, zoneRadiusPx)
        val h = localHandles(frame.halfW, frame.halfH, zoneRadiusPx)
        val candidates: List<Pair<Zone, Pair<Float, Float>>> = listOf(
            Zone.DELETE to h.delete,       // priority order: first wins ties
            Zone.ROTATE to h.rotate,
            Zone.MOVE_X to h.moveX,
            Zone.MOVE_Y to h.moveY,
            Zone.RESIZE_NW to h.nw,
            Zone.RESIZE_NE to h.ne,
            Zone.RESIZE_SW to h.sw,
            Zone.RESIZE_SE to h.se,
        )
        var best: Zone = Zone.NONE
        var bestDist = Float.MAX_VALUE
        for ((zone, centre) in candidates) {
            val d = hypot(localX - centre.first, localY - centre.second)
            if (d > zoneRadiusPx) continue
            if (d < bestDist) {
                bestDist = d
                best = zone
            }
        }
        return best
    }

    /**
     * A screen-space drag delta projected onto the overlay's rotated
     * [Axis] — the ARROW LOCK: the X arrow applies ONLY the component
     * along the overlay's own X direction (and vice versa), so a diagonal
     * finger on the red arrow still moves the layer strictly along its
     * axis, however the layer is rotated.
     */
    fun projectedAxisDelta(
        dragDx: Float,
        dragDy: Float,
        rotationDeg: Float,
        axis: Axis,
    ): Float {
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        return when (axis) {
            Axis.X -> dragDx * cosR + dragDy * sinR
            Axis.Y -> -dragDx * sinR + dragDy * cosR
        }
    }

    /**
     * Proportional resize from a corner: the scale follows the ratio of the
     * pointer's distance to the overlay centre (uniform — the aspect
     * is locked), clamped to the shared model range.
     */
    fun proportionalScale(
        baseScale: Float,
        startDistPx: Float,
        nowDistPx: Float,
    ): Float = (baseScale * (nowDistPx / startDistPx.coerceAtLeast(1f)))
        .coerceIn(MIN_SCALE, MAX_SCALE)

    /**
     * v0.12.2 (PONTO 2 — «redimensionar sem saltos»): the transform after
     * a corner resize, computed from the gesture's START transform
     * ([startScale]) and the pointer's distance ratio — the CLOSED FORM.
     * Every pointer event recomputes from the same start, so the scale is
     * a pure function of where the finger IS: N events land exactly on the
     * closed form, and a finger back at its start distance restores the
     * start scale. (The old per-event `running × dist/start` compounded —
     * see [compoundedScale] for the reproduction.)
     */
    fun resizeTransform(
        start: com.onevideog.editor.data.OverlayTransform,
        startDistPx: Float,
        nowDistPx: Float,
    ): com.onevideog.editor.data.OverlayTransform =
        start.copy(scale = proportionalScale(start.scale, startDistPx, nowDistPx))

    /**
     * v0.12.2 (PONTO 2 — «redimensionar sem saltos»): the rotation after a
     * rotate gesture, from the gesture's START rotation and the accumulated
     * seam-safe angle delta ([GizmoMath.angleDelta] summed per event) — the
     * closed form; the old `running + accumulated` added the whole
     * accumulated angle to an already-rotated value on every event (the
     * rotation ran n× faster than the finger).
     */
    fun rotateTransform(
        start: com.onevideog.editor.data.OverlayTransform,
        accumulatedDeg: Float,
    ): com.onevideog.editor.data.OverlayTransform =
        start.copy(rotationDeg = start.rotationDeg + accumulatedDeg)

    /**
     * The OLD resize rule (kept as the RED oracle of the tests): the ratio
     * applied to the RUNNING scale on every event. Over [events] pointer
     * distances it returns Π(distᵢ/start) × base — not distₙ/start.
     */
    fun compoundedScale(baseScale: Float, startDistPx: Float, distancesPx: List<Float>): Float {
        var running = baseScale
        for (d in distancesPx) {
            running = proportionalScale(running, startDistPx, d)
        }
        return running
    }

    /**
     * The smallest distance from a STEM handle (arrows, rotate knob,
     * delete chip — NOT the corner pegs, which sit on the FRAME by design)
     * to the CONTENT surface — the "tiny layer still shows handles"
     * property. v0.12.2: measured against the minimum frame, so even a
     * 37×60 px or a 65×27 px text keeps every stem handle clear of its
     * content by well over a touch target.
     */
    fun minHandleOffsetPx(halfW: Float, halfH: Float, zoneRadiusPx: Float): Float {
        val frame = frameHalfExtents(halfW, halfH, zoneRadiusPx)
        val h = localHandles(frame.halfW, frame.halfH, zoneRadiusPx)
        val dists = listOf(h.moveX, h.moveY, h.rotate, h.delete)
        return dists.map { (x, y) ->
            val dx = (kotlin.math.abs(x) - halfW).coerceAtLeast(0f)
            val dy = (kotlin.math.abs(y) - halfH).coerceAtLeast(0f)
            hypot(dx, dy)
        }.min()
    }

    /**
     * v0.12.2 (PONTO 2): the smallest distance from a CORNER PEG centre to
     * the content surface — the handles are OUTSIDE the content. On the
     * minimum frame (tiny layer) it is at least `minFrameHalf − content
     * half`; on a large layer (frame == content box) it is 0 by design —
     * the peg sits ON the corner and rule 1 ([zoneAt]) keeps the inside
     * of the corner a move zone.
     */
    fun minCornerOffsetPx(halfW: Float, halfH: Float, zoneRadiusPx: Float): Float {
        val frame = frameHalfExtents(halfW, halfH, zoneRadiusPx)
        return listOf(
            frame.halfW - halfW,
            frame.halfH - halfH,
        ).min()
    }

    /**
     * v0.12.2 (PONTO 2): whether a layer of this size gets the minimum
     * frame (either content half-extent below the frame's half side).
     */
    fun usesMinimumFrame(halfW: Float, halfH: Float, zoneRadiusPx: Float): Boolean =
        halfW < minFrameHalfPx(zoneRadiusPx) || halfH < minFrameHalfPx(zoneRadiusPx)
}
