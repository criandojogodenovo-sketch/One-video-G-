package com.onevideog.editor.editor

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.hypot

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
 * Pure — JVM-tested (GizmoGeometryTest): the touch classification, the
 * axis locking math, the proportional resize and the "tiny layer" property.
 * The DRAWING consumes the same handle positions ([localHandles]) the hit
 * test uses, so what you SEE is what you TOUCH.
 */
object GizmoGeometry {

    /** Full touch-target diameter of every handle (dp) — 48 dp guidance. */
    const val TOUCH_TARGET_DP = 48f

    /** The hit radius (dp) — half the target. */
    const val TOUCH_RADIUS_DP = TOUCH_TARGET_DP / 2f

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

    /**
     * The handle centres of a box `halfW × halfH` (px, LOCAL space) with
     * hit radius [zoneRadiusPx]: the axis arrows sit `zoneRadius × 1.25`
     * beyond the box edges, the rotation knob a further zone beyond the
     * vertical arrow (so the two never merge), and the delete chip
     * diagonally past the NE corner.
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
     * The zone hit by a LOCAL-space touch point: the handle whose centre
     * is the CLOSEST and within [zoneRadiusPx]; ties resolved by the
     * declared priority (DELETE > ROTATE > arrows > corners). A point
     * inside the box with no handle hit is [Zone.MOVE_FREE]; outside —
     * [Zone.NONE].
     */
    fun zoneAt(
        localX: Float,
        localY: Float,
        halfW: Float,
        halfH: Float,
        zoneRadiusPx: Float,
    ): Zone {
        val h = localHandles(halfW, halfH, zoneRadiusPx)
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
        if (best != Zone.NONE) return best
        if (localX in -halfW..halfW && localY in -halfH..halfH) {
            return Zone.MOVE_FREE
        }
        return Zone.NONE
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
     * Proportional resize from a corner: the scale follows the ratio of
     * the pointer's distance to the overlay centre (uniform — the aspect
     * is locked), clamped to the shared model range.
     */
    fun proportionalScale(
        baseScale: Float,
        startDistPx: Float,
        nowDistPx: Float,
    ): Float = (baseScale * (nowDistPx / startDistPx.coerceAtLeast(1f)))
        .coerceIn(MIN_SCALE, MAX_SCALE)

    /**
     * The smallest distance from a STEM handle (arrows, rotate knob,
     * delete chip — NOT the corner pegs, which sit ON the box by design)
     * to the box surface — the "tiny layer still shows handles" property:
     * even a 4×4 px layer keeps every stem handle clear of the content,
     * with its full 48 dp touch zone intact. The corner pegs of a tiny
     * layer are equally reachable: their zone extends well past the box.
     */
    fun minHandleOffsetPx(halfW: Float, halfH: Float, zoneRadiusPx: Float): Float {
        val h = localHandles(halfW, halfH, zoneRadiusPx)
        val dists = listOf(h.moveX, h.moveY, h.rotate, h.delete)
        return dists.map { (x, y) ->
            val dx = (kotlin.math.abs(x) - halfW).coerceAtLeast(0f)
            val dy = (kotlin.math.abs(y) - halfH).coerceAtLeast(0f)
            hypot(dx, dy)
        }.min()
    }
}
