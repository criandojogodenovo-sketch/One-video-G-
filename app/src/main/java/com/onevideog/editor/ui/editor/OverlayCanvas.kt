package com.onevideog.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import com.onevideog.editor.data.OverlayItem
import com.onevideog.editor.data.OverlayKind
import com.onevideog.editor.data.OverlayTransform
import com.onevideog.editor.diag.DiagSanitizer
import com.onevideog.editor.diag.DiagnosticsLogger
import com.onevideog.editor.diag.ImageImportStages
import com.onevideog.editor.editor.AnimatedTextLayout
import com.onevideog.editor.editor.CameraMath
import com.onevideog.editor.editor.ExpandedOverlays
import com.onevideog.editor.editor.GizmoMath
import com.onevideog.editor.editor.GizmoGeometry
import com.onevideog.editor.editor.KeyframeEvaluator
import com.onevideog.editor.editor.OverlayBitmapRenderer
import com.onevideog.editor.editor.OverlayLayout
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolved CONTENT of one overlay — what the Compose overlay layer renders.
 *
 * v0.5.3 device fix: the preview no longer renders overlay pixels from
 * bitmaps in a draw-phase Canvas (the old path produced active overlays
 * with ZERO drawn pixels on the affected device — ACTIVATION logged
 * activeOverlays=1 while nothing appeared). The layer now renders:
 *  - TEXT -> Compose `Text` primitives, laid out from the SAME canonical
 *    block the export bitmap uses ([OverlayTextRender.Layout]);
 *  - IMAGE -> Compose `Image` with the decoded bitmap (async decode state,
 *    cache-backed — never decoded on the render path).
 */
internal sealed interface OverlayRender {

    /** Text block: canonical layout + the exact export typeface. */
    data class TextBlock(
        val layout: OverlayTextRender.Layout,
        val typeface: Typeface,
    ) : OverlayRender

    /** Decoded image content. */
    data class ImageContent(val bitmap: ImageBitmap) : OverlayRender

    /**
     * v0.9.0 (L1, decisão D1): a STYLED overlay renders from the ONE baked
     * bitmap both pipelines consume ([OverlayBitmapRenderer.styledBitmap] —
     * the same cache instance the export's BitmapOverlay gets). [boxScale]
     * is the bake's box-growth factor: the placement box grows by it so the
     * CONTENT box stays exactly the unstyled one (parity by construction).
     */
    data class BakedImage(val bitmap: ImageBitmap, val boxScale: Float) : OverlayRender
}

/** One overlay evaluated at the current playhead, resolved to layer pixels. */
internal data class PlacedOverlay(
    val overlay: OverlayItem,
    val transform: OverlayTransform,
    val render: OverlayRender,
    val centerX: Float,
    val centerY: Float,
    val widthPx: Float,
    val heightPx: Float,
    val selected: Boolean,
    /**
     * v0.5.0: parent overlay id when this placement is a generated text
     * animation segment ("parent#sN"); null for regular overlays. Selection
     * and gestures always target the PARENT — segments render only.
     */
    val parentId: String? = null,
    /**
     * v0.9.0 (L1): the baked style's box-growth factor (1 when unstyled) —
     * widthPx/heightPx already include it; the CONTENT box stays the
     * unstyled size by construction.
     */
    val styleBoxScale: Float = 1f,
)

/**
 * Computes every overlay's placement for [playheadMs] using the SAME pure
 * math the export composition uses ([KeyframeEvaluator] + [OverlayLayout]).
 *
 * [overlays] is the EXPANDED render list ([ExpandedOverlays.build]): text
 * animation segments carry ids "parent#sN" and are placed individually;
 * selection is mapped back to the parent id so gestures keep targeting the
 * whole text block.
 *
 * v0.5.9: animated-text segments are laid out through
 * [AnimatedTextLayout.segmentPlacement] — THE SAME function the export
 * composite uses, with the SAME single reference (the project frame,
 * [contentAspect] on the preview side). The per-segment plan
 * ([ExpandedOverlays.SegmentPlan], from the SAME build) carries the block
 * fractions and the RELATIVE entrance item; the parent + relative are
 * evaluated per frame exactly like [AnimatedTextOverlay.getBitmap] does.
 * Segments without a plan fall back to their composed keyframes (previous
 * behaviour).
 */
internal fun computePlacements(
    overlays: List<OverlayItem>,
    playheadMs: Long,
    contentAspect: Float,
    contentWidth: Float,
    contentHeight: Float,
    resolveRender: (OverlayItem) -> OverlayRender?,
    selectedId: String?,
    parents: List<OverlayItem> = emptyList(),
    segmentPlans: Map<String, ExpandedOverlays.SegmentPlan> = emptyMap(),
    /**
     * v0.9.0 (L2): the project camera — the SAME pure [CameraMath] the export
     * overlays consume; depth 0 rides the video plane exactly.
     */
    camera: com.onevideog.editor.data.CameraState =
        com.onevideog.editor.data.CameraState(),
): List<PlacedOverlay> {
    if (contentWidth <= 0f || contentHeight <= 0f) return emptyList()
    val camPose = CameraMath.evaluate(camera, playheadMs)
    return overlays
        // v0.3.0: hidden layers render nothing (same rule as the export
        // pipeline — see ClipEffectPlan.overlayWindowsForClip).
        .filter { it.startMs <= playheadMs && playheadMs < it.endMs && it.visible }
        // v0.9.0 (D2): depth defines the draw order when it differs (deeper
        // drawn first); zOrder is the tie-break — the same comparator the
        // export texture list uses.
        .sortedWith(compareBy({ it.zDepth }, { it.zOrder }))
        .mapNotNull { overlay ->
            val render = resolveRender(overlay) ?: return@mapNotNull null
            // The placement aspect is the CONTENT aspect the export scales
            // onto the frame: the canonical block for text, the decoded
            // bitmap for images, the BAKED bitmap for styled overlays.
            val aspect = when (val r = render) {
                is OverlayRender.TextBlock -> r.layout.aspect
                is OverlayRender.ImageContent ->
                    if (r.bitmap.height <= 0) 1f
                    else r.bitmap.width.toFloat() / r.bitmap.height
                is OverlayRender.BakedImage ->
                    if (r.bitmap.height <= 0) 1f
                    else r.bitmap.width.toFloat() / r.bitmap.height
            }
            // v0.9.0 (L1): the styled box factor travels with the baked
            // bitmap; the CONTENT box stays the unstyled size.
            val boxScale = (render as? OverlayRender.BakedImage)?.boxScale ?: 1f
            // ---- v0.5.9: shared layout function for animated-text segments ----
            val plan = segmentPlans[overlay.id]
            if (plan != null) {
                val parent = parents.firstOrNull { it.id == plan.parentId }
                if (parent != null) {
                    val parentEval = KeyframeEvaluator.evaluate(parent, playheadMs)
                    // v0.9.0 (L2): the camera maps the PARENT (the block rides
                    // it as one rigid unit — the export applies the same map
                    // in AnimatedTextOverlay.getOverlaySettings).
                    val parentMapped = CameraMath.applyToTransform(camPose, parent.zDepth, parentEval)
                    val rel = KeyframeEvaluator.evaluate(plan.relative, playheadMs)
                    val placement = AnimatedTextLayout.segmentPlacement(
                        parentX = parentMapped.x,
                        parentY = parentMapped.y,
                        parentScale = parentMapped.scale,
                        centerXFrac = plan.centerXFrac,
                        centerYFrac = plan.centerYFrac,
                        widthFrac = plan.widthFrac,
                        blockAspectW = plan.blockAspectW,
                        segmentAspect = aspect,
                        relX = rel.x,
                        relY = rel.y,
                        relScale = rel.scale,
                        frameAspect = contentAspect,
                    )
                    if (placement != null) {
                        val isSegment = ExpandedOverlays.isSegmentId(overlay.id)
                        val parentId =
                            if (isSegment) ExpandedOverlays.parentIdOf(overlay.id) else null
                        return@mapNotNull PlacedOverlay(
                            overlay = overlay,
                            transform = OverlayTransform(
                                x = placement.centerXFrac,
                                y = placement.centerYFrac,
                                scale = placement.widthFrac,
                                rotationDeg = parentMapped.rotationDeg,
                                // Parent opacity x relative entrance factor —
                                // the SAME product the export applies (bitmap
                                // rel alpha x OverlaySettings alphaScale).
                                opacity = parentMapped.opacity * rel.opacity,
                            ),
                            render = render,
                            centerX = placement.centerXFrac * contentWidth,
                            centerY = placement.centerYFrac * contentHeight,
                            widthPx = placement.widthFrac * contentWidth,
                            heightPx = placement.heightFrac * contentHeight,
                            selected = (parentId ?: overlay.id) == selectedId,
                            parentId = parentId,
                        )
                    }
                }
            }
            val transform = KeyframeEvaluator.evaluate(overlay, playheadMs)
            // v0.9.0 (L2): the depth camera FIRST (pure shared math — the
            // mapped centre clamps to the content edge exactly like the
            // export anchors coerce, so both paths agree), then the existing
            // placement math on the mapped values.
            val mapped = CameraMath.applyToTransform(camPose, overlay.zDepth, transform)
            val (w, h) = OverlayLayout.previewSize(
                contentWidth, contentHeight, aspect, mapped.scale * boxScale,
            )
            // v0.5.0: segment ids ("parent#sN") map back to their parent for
            // selection/gestures; regular overlays map to themselves.
            val isSegment = ExpandedOverlays.isSegmentId(overlay.id)
            val parentId = if (isSegment) ExpandedOverlays.parentIdOf(overlay.id) else null
            PlacedOverlay(
                overlay = overlay,
                transform = mapped,
                render = render,
                centerX = mapped.x * contentWidth,
                centerY = mapped.y * contentHeight,
                widthPx = w,
                heightPx = h,
                selected = (parentId ?: overlay.id) == selectedId,
                parentId = parentId,
                styleBoxScale = boxScale,
            )
        }
}

/**
 * v0.5.0: the selection chrome box for a selected PARENT — a single
 * placement for regular overlays, the bounding box of all its segment
 * placements for an animated text block (segments share the parent's
 * rotation, so the rotated chrome wraps the whole block).
 */
internal fun parentChromeBox(
    placements: List<PlacedOverlay>,
    selectedId: String?,
): PlacedOverlay? {
    val group = placements.filter { (it.parentId ?: it.overlay.id) == selectedId }
    val first = group.firstOrNull() ?: return null
    if (group.size == 1) return first
    val left = group.minOf { it.centerX - it.widthPx / 2f }
    val right = group.maxOf { it.centerX + it.widthPx / 2f }
    val top = group.minOf { it.centerY - it.heightPx / 2f }
    val bottom = group.maxOf { it.centerY + it.heightPx / 2f }
    return first.copy(
        centerX = (left + right) / 2f,
        centerY = (top + bottom) / 2f,
        widthPx = (right - left).coerceAtLeast(1f),
        heightPx = (bottom - top).coerceAtLeast(1f),
        selected = true,
    )
}

/**
 * v0.5.3: applies the live gesture override to the raw placements — the
 * delta between the override and the parent's current EVALUATED transform
 * is applied to ALL of the parent's placements, so the whole block follows
 * the finger while its entrance animation keeps playing (and a regular
 * overlay moves 1:1). Extracted unchanged from the old draw block.
 */
private fun applyGestureOverride(
    raw: List<PlacedOverlay>,
    override: Pair<String, OverlayTransform>?,
    parents: List<OverlayItem>,
    playheadMs: Long,
    contentWidth: Float,
    contentHeight: Float,
): List<PlacedOverlay> {
    if (override == null) return raw
    val parentId = override.first
    val parentNow = parents.firstOrNull { it.id == parentId }
        ?.let { KeyframeEvaluator.evaluate(it, playheadMs) }
        ?: return raw
    val t = override.second
    val dx = (t.x - parentNow.x) * contentWidth
    val dy = (t.y - parentNow.y) * contentHeight
    val f = t.scale / parentNow.scale.coerceAtLeast(1e-3f)
    val dRot = t.rotationDeg - parentNow.rotationDeg
    return raw.map { placed ->
        if ((placed.parentId ?: placed.overlay.id) == parentId) {
            placed.copy(
                centerX = placed.centerX + dx,
                centerY = placed.centerY + dy,
                widthPx = placed.widthPx * f,
                heightPx = placed.heightPx * f,
                transform = placed.transform.copy(
                    rotationDeg = placed.transform.rotationDeg + dRot,
                ),
            )
        } else {
            placed
        }
    }
}

/**
 * v0.12.2 (RONDA 5, PONTO 2 — «selecção mínima de 48dp»): the tap-selection
 * test against the layer's box, never smaller than [GizmoGeometry
 * .MIN_SELECTION_DP] around a small layer ([GizmoGeometry.selectionHalfExtents]).
 * [zoneRadiusPx] is the gizmo zone radius in px (24 dp); 0 keeps the bare
 * content box (the pre-v0.12.2 rule).
 */
internal fun PlacedOverlay.contains(point: Offset, zoneRadiusPx: Float = 0f): Boolean {
    val local = toLocal(point)
    val selection = GizmoGeometry.selectionHalfExtents(widthPx / 2f, heightPx / 2f, zoneRadiusPx)
    return abs(local.x) <= selection.halfW && abs(local.y) <= selection.halfH
}

/** Maps a canvas point into the overlay's un-rotated local space. */
internal fun PlacedOverlay.toLocal(point: Offset): Offset {
    val dx = point.x - centerX
    val dy = point.y - centerY
    val rad = Math.toRadians(transform.rotationDeg.toDouble())
    // Inverse-rotate the point into the overlay's axis-aligned space.
    // Screen y grows downward, and Compose rotate(degrees) is clockwise in
    // that space, matching the model's clockwise-positive rotationDeg.
    val localX = (dx * cos(rad) + dy * sin(rad)).toFloat()
    val localY = (-dx * sin(rad) + dy * cos(rad)).toFloat()
    return Offset(localX, localY)
}

/** Local (un-rotated, centred) point -> canvas space, rotating by the model. */
internal fun PlacedOverlay.toCanvas(local: Offset): Offset {
    val rad = Math.toRadians(transform.rotationDeg.toDouble())
    val x = local.x * cos(rad) - local.y * sin(rad)
    val y = local.x * sin(rad) + local.y * cos(rad)
    return Offset(centerX + x.toFloat(), centerY + y.toFloat())
}

/**
 * The live overlay layer (v0.5.3 — Compose composable rendering).
 *
 * Rendering contract:
 *  - The CONTENT layer is a plain Compose [Box] ABOVE the PlayerView. It
 *    renders the CONTENT of every overlay active at the current playhead
 *    (startMs <= playhead < endMs, visible) — ALWAYS, selected or not,
 *    independent of selection and of the ExoPlayer GL effect list (which
 *    carries no overlay textures in the preview since v0.3.1). Text renders
 *    with `Text` composables, images with `Image` — standard Compose UI
 *    children of the composition tree, NOT draw-phase bitmaps: this is the
 *    fix for the device bug where active overlays produced zero pixels.
 *  - Content is CLIPPED to the content rect ([clipToBounds]): the export
 *    composites overlays per-clip (before Presentation), so nothing may
 *    bleed into the letterbox bars in either path (parity contract — see
 *    docs/PREVIEW_EXPORT_PARITY.md).
 *  - The selection chrome (bounds frame, rotate knob, delete chip, scale
 *    corner) lives in a SEPARATE layer — an unclipped [Canvas] with no
 *    pointer input on top of the content — drawn ONLY for the selected
 *    overlay (bounding box of its segments when animated). Touches pass
 *    through it to the content layer below.
 *  - Positions are the model's normalized coordinates (x, y in 0..1 of the
 *    content area, scale as a width fraction) evaluated by the SAME pure
 *    math the export composition uses ([KeyframeEvaluator] +
 *    [OverlayLayout]), so what is seen here is what the export composes.
 *    Text block geometry comes from [OverlayTextRender] — the same
 *    canonical block, wrap and metrics the export bitmap uses.
 *  - The playhead arrives as Compose state ([EditorViewModel.UiState
 *    .playheadMs] — the same state the timeline and transport use), so
 *    overlays appear/disappear in sync with the timeline and the player
 *    position without any extra rebuilding. In a project WITHOUT video the
 *    layer is driven by the clip-less clock in [PreviewStage] — the exact
 *    same code path (black 16:9 stage, no PlayerView content).
 *
 * Evidence: every active overlay is logged as OVERLAY_DRAW (id, kind, x, y,
 * scale, rotation, opacity, visible, bitmap/text size) ONLY when the drawn
 * state changes — the v0.9.4 gate lives at the op id (OverlayDrawLogGates),
 * so neither a parked preview nor a recreated composition can emit
 * duplicates (no timer; the v0.9.2 report's ~90 KB heartbeat is gone for
 * good).
 *
 * Gestures: tap to select/deselect, drag body to move, corner handle to
 * scale, top handle to rotate (clockwise-positive), delete chip to remove,
 * two-finger pinch/twist upgrade. Edits commit once per gesture so undo
 * stays usable. The gesture recogniser lives on the CONTENT layer and
 * hit-tests the same placements the layer renders.
 */
@Composable
internal fun OverlayLayer(
    overlays: List<OverlayItem>,
    playheadMs: () -> Long,
    contentAspect: () -> Float,
    contentWidthPx: () -> Float,
    contentHeightPx: () -> Float,
    selectedOverlayId: () -> String?,
    gestureOverride: () -> Pair<String, OverlayTransform>?,
    /**
     * v0.5.0: the UN-expanded overlays (project.overlays) — the gesture and
     * selection targets. Animated text blocks render as segments but are
     * always selected/transformed/deleted as their parent.
     */
    parents: () -> List<OverlayItem>,
    /** Preview correlation id for the OVERLAY_DRAW evidence events. */
    opId: String,
    /**
     * v0.5.9: segmentId -> plan from the SAME [ExpandedOverlays.build] that
     * produced [overlays] — routes animated-text segments through the shared
     * [AnimatedTextLayout.segmentPlacement] (preview == export layout).
     */
    segmentPlans: () -> Map<String, ExpandedOverlays.SegmentPlan> = { emptyMap() },
    /**
     * v0.9.0 (L2): the project camera — the SAME pure [CameraMath] the export
     * consumes; depth 0 rides the video plane exactly.
     */
    camera: () -> com.onevideog.editor.data.CameraState = {
        com.onevideog.editor.data.CameraState()
    },
    /**
     * v0.5.9 (PONTO C): false while the video is video=none/BUFFERING —
     * nothing is placed or drawn (and the draw evidence is suppressed) until
     * the video actually renders again. Clip-less projects always pass true.
     */
    drawOverlays: () -> Boolean = { true },
    /**
     * v0.12.2 (RONDA 5, PONTO 2 — «nada sobre a barra superior» /
     * «desenho e toque iguais»): the top-left corner of the CONTENT box
     * (the fitted video rect) in this layer's own coordinates. The layer
     * itself is the STAGE: its root — the gesture surface AND the chrome
     * canvas — fills the stage and is CLIPPED to it, so a handle can never
     * be drawn over the top bar or the transport, and whatever is drawn is
     * exactly what is touchable. The content keeps its own clipped box at
     * [contentOrigin] (the export parity contract — nothing bleeds into
     * the letterbox). Default `Offset.Zero` = the layer IS the content box
     * (the pre-v0.12.2 layout).
     */
    contentOrigin: () -> Offset = { Offset.Zero },
    onTap: (OverlayItem?) -> Unit,
    onGesture: (OverlayItem, OverlayTransform) -> Unit,
    onGestureEnd: (OverlayItem, OverlayTransform) -> Unit,
    onDelete: (OverlayItem) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    // Composition-time values — read fresh on every recomposition (the
    // parent recomposes on every playhead/state change).
    val parentsList = parents()
    val selectedId = selectedOverlayId()
    val override = gestureOverride()
    val contentW = contentWidthPx()
    val contentH = contentHeightPx()
    val contentAsp = contentAspect()
    val playhead = playheadMs()
    // v0.9.0 (L2): the project camera for this frame.
    val cameraState = camera()
    // v0.5.9 (PONTO C): overlays render only while the video actually does.
    val overlaysVisible = drawOverlays()

    // ---- image content: async decode state (cache-backed, never inline) ----
    // v0.2.5 rule kept: the render path must never decode on the UI thread;
    // failures back off instead of retrying every frame. The decode uses the
    // SAME shared cache the export pipeline populates.
    val imageBitmaps = remember { mutableStateMapOf<String, ImageBitmap>() }
    val failedImageIds = remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(overlays) {
        overlays
            .filter { it.kind == OverlayKind.IMAGE && it.id !in failedImageIds.value }
            .forEach { overlay ->
                val key = OverlayBitmapRenderer.contentKey(overlay)
                if (imageBitmaps.containsKey(key)) return@forEach
                val decoded = withContext(Dispatchers.Default) {
                    OverlayBitmapRenderer.imageBitmap(context, overlay)
                }
                if (decoded != null) {
                    imageBitmaps[key] = decoded.asImageBitmap()
                } else {
                    failedImageIds.value = failedImageIds.value + overlay.id
                }
            }
    }

    // ---- v0.9.0 (L1): styled overlays — async bake state (cache-backed) ----
    // The bake is CPU (pure OverlayStyleBake, one-off per content/style
    // state); it runs OFF the UI thread and the layer recomposes with the
    // baked bitmap when it lands. Until then the overlay renders UNSTYLED
    // (the raw content) — never blank, never a UI-thread bake.
    val styledBitmaps = remember { mutableStateMapOf<String, OverlayBitmapRenderer.StyledBitmap>() }
    LaunchedEffect(overlays) {
        overlays
            .filter { OverlayBitmapRenderer.effectiveStyle(it) != null }
            .forEach { overlay ->
                val key = OverlayBitmapRenderer.styledKey(overlay)
                if (styledBitmaps.containsKey(key)) return@forEach
                val baked = withContext(Dispatchers.Default) {
                    OverlayBitmapRenderer.styledBitmap(context, overlay)
                }
                if (baked != null) {
                    styledBitmaps[key] = baked
                }
            }
    }

    // ---- text content: canonical layout cache (per content key) ----
    val textLayouts = remember { mutableMapOf<String, OverlayTextRender.Layout>() }
    val textTypefaces = remember { mutableMapOf<String, Typeface>() }

    fun resolveRender(overlay: OverlayItem): OverlayRender? {
        // v0.9.0 (L1, decisão D1): styled overlays render from the ONE baked
        // bitmap (BakedImage) — preview and export share the instance. While
        // the async bake has not landed, fall through to the raw render
        // (never blank); when it lands the layer recomposes with the bake.
        if (OverlayBitmapRenderer.effectiveStyle(overlay) != null) {
            styledBitmaps[OverlayBitmapRenderer.styledKey(overlay)]?.let {
                return OverlayRender.BakedImage(it.bitmap.asImageBitmap(), it.boxScale)
            }
        }
        return when (overlay.kind) {
            OverlayKind.TEXT -> {
                val key = OverlayBitmapRenderer.contentKey(overlay)
                val layout = textLayouts.getOrPut(key) {
                    // v0.5.9: THE ONE shared measurer (OverlayBitmapRenderer
                    // .textMeasurer) — the exact paint the export block renderer
                    // measures/draws with; preview and export cannot drift.
                    val measurer = OverlayBitmapRenderer.textMeasurer(overlay)
                    OverlayTextRender.layout(overlay) { measurer.measureText(it) }
                }
                val typeface = textTypefaces.getOrPut(key) {
                    OverlayBitmapRenderer.typefaceFor(
                        overlay.fontFamily, overlay.bold, overlay.italic,
                    )
                }
                OverlayRender.TextBlock(layout, typeface)
            }
            OverlayKind.IMAGE ->
                imageBitmaps[OverlayBitmapRenderer.contentKey(overlay)]
                    ?.let { OverlayRender.ImageContent(it) }
        }
    }

    val rawPlacements = if (overlaysVisible) {
        computePlacements(
            overlays = overlays,
            playheadMs = playhead,
            contentAspect = contentAsp,
            contentWidth = contentW,
            contentHeight = contentH,
            resolveRender = ::resolveRender,
            selectedId = selectedId,
            parents = parentsList,
            segmentPlans = segmentPlans(),
            camera = cameraState,
        )
    } else {
        emptyList()
    }
    val placements = applyGestureOverride(
        raw = rawPlacements,
        override = override,
        parents = parentsList,
        playheadMs = playhead,
        contentWidth = contentW,
        contentHeight = contentH,
    )

    // ---- OVERLAY_DRAW evidence (on set/content change only) ----
    // v0.9.3: the old gate also logged once per second for an UNCHANGED set
    // (a parked preview filled the report with ~90 KB of duplicate events).
    // v0.9.4 (BUG 3, device op=pvw-8c2a1a5d): the gate state now LIVES at
    // the op id ([OverlayDrawLogGates]) — a recreated composition slot can
    // no longer reset it and re-log the same state (the surviving ~1 Hz
    // duplicate heartbeat) — and the signature covers EVERY logged field,
    // so identical logged output and identical signature are the same
    // thing. No timer.
    // v0.11.1 (BUG 5 — «deixar de gravar OVERLAY_DRAW por fotograma»): the
    // v0.9.4 signature included the PLAYHEAD-EVALUATED transform (x, y,
    // scale, rotation, opacity, box) — an ANIMATED overlay re-evaluates
    // every frame, so playback/scrub produced one OVERLAY_DRAW per frame
    // (the very flood the gate was built to stop). The trigger signature is
    // now the STATIC state — id + kind + CONTENT only
    // ([OverlayDrawLogGate.recordSignature]; content still catches async
    // image decodes and text/style edits). The LOGGED payload keeps the
    // evaluated values captured at log time, so the parity evidence is
    // unchanged; animation frames just no longer re-trigger the gate.
    val drawLogGate = remember { com.onevideog.editor.editor.OverlayDrawLogGates.gateFor(opId) }
    fun contentMetaOf(p: PlacedOverlay): String = when (val r = p.render) {
        is OverlayRender.TextBlock ->
            "text block=${r.layout.blockW}x${r.layout.blockH}" +
                " lines=${r.layout.lines.size}" +
                " chars=${r.layout.charCount}"
        is OverlayRender.ImageContent ->
            "image bitmap=${r.bitmap.width}x${r.bitmap.height}"
        is OverlayRender.BakedImage ->
            // v0.9.0 (L1): styled overlay evidence — the baked bitmap
            // px and the box factor the placement used.
            "styled bitmap=${r.bitmap.width}x${r.bitmap.height}" +
                " boxScale=${r.boxScale}"
    }
    // A STRING (compared by equals): the effect below only relaunches when
    // the static/content state genuinely changes — never per frame.
    val drawSig = placements.joinToString("|") { p ->
        com.onevideog.editor.editor.OverlayDrawLogGates.recordSignature(
            overlayId = p.parentId ?: p.overlay.id,
            kind = p.overlay.kind.name,
            contentMeta = contentMetaOf(p),
        )
    }
    LaunchedEffect(drawSig) {
        // v0.5.9 (PONTO C): no draw evidence while the gate hides the layer.
        if (!overlaysVisible) return@LaunchedEffect
        if (!drawLogGate.shouldLog(drawSig)) return@LaunchedEffect
        drawLogGate.log(drawSig)
        for (p in placements) {
            DiagnosticsLogger.d(
                "preview", ImageImportStages.OVERLAY_DRAW, opId,
                "overlay rendered by compose layer",
                meta = buildList {
                    // v0.5.5: parent-first id — OVERLAY_ADD/OVERLAY_TRANSFORM log
                    // the parent, so the report trail joins only if the draw
                    // does too. The segment id (animated text) rides in `seg`.
                    add("ovId" to DiagSanitizer.fingerprint(p.parentId ?: p.overlay.id))
                    if (p.parentId != null) {
                        add("seg" to DiagSanitizer.fingerprint(p.overlay.id))
                    }
                    add("kind" to p.overlay.kind.name)
                    add("x" to p.transform.x.toString())
                    add("y" to p.transform.y.toString())
                    add("scale" to p.transform.scale.toString())
                    add("rotDeg" to p.transform.rotationDeg.toString())
                    add("opacity" to p.transform.opacity.toString())
                    add("visible" to p.overlay.visible.toString())
                    add("boxPx" to "${p.widthPx.roundToInt()}x${p.heightPx.roundToInt()}")
                    add("content" to contentMetaOf(p))
                },
            )
        }
    }

    // ---- gesture-recogniser inputs (kept fresh via updated states) ----
    val currentPlacements = rememberUpdatedState(placements)
    val currentSelected = rememberUpdatedState(selectedId)
    val currentParents = rememberUpdatedState(parentsList)
    val currentPlayhead = rememberUpdatedState(playhead)
    val currentW = rememberUpdatedState(contentW)
    val currentH = rememberUpdatedState(contentH)
    // v0.12.2 (PONTO 2): the content box's origin inside the stage-sized
    // layer — pointer positions arrive in LAYER (stage) coordinates and are
    // taken into CONTENT coordinates before any geometry.
    val currentOrigin = rememberUpdatedState(contentOrigin())
    val currentOnTap = rememberUpdatedState(onTap)
    val currentOnGesture = rememberUpdatedState(onGesture)
    val currentOnGestureEnd = rememberUpdatedState(onGestureEnd)
    val currentOnDelete = rememberUpdatedState(onDelete)

    /** Maps a hit placement back to its gesture/selection target. */
    fun targetFor(placement: PlacedOverlay): OverlayItem? {
        val wantedId = placement.parentId ?: placement.overlay.id
        return currentParents.value.firstOrNull { it.id == wantedId }
            ?: placement.overlay.takeIf { it.id == wantedId }
    }

    // v0.12.2 (RONDA 5, PONTO 2 — «nada sobre a barra superior» e «desenho
    // e toque iguais»): the layer is the STAGE. Its root carries BOTH the
    // gesture surface and the chrome canvas and is CLIPPED to the stage, so
    // (a) a handle of a layer near the top edge can never be drawn over the
    // top bar / the transport, and (b) everything that is drawn is inside
    // the touch surface — before, the chrome was an UNCLIPPED canvas (handles
    // visible over the letterbox and the chrome) while the gesture surface
    // was the clipped content box (those same handles were dead to the
    // finger). The CONTENT keeps its own clipped box at [contentOrigin].
    val contentW_Dp = with(density) { contentW.toDp() }
    val contentH_Dp = with(density) { contentH.toDp() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = currentW.value
                    val h = currentH.value
                    // v0.12.2 (PONTO 2): pointer positions arrive in LAYER
                    // (stage) coordinates; the overlay geometry lives in
                    // CONTENT coordinates.
                    val origin = currentOrigin.value
                    val downContent = down.position - origin
                    // v0.12.2 (PONTO 2): the ONE zone radius — the drawing's
                    // (GizmoGeometry.TOUCH_RADIUS_DP), so what is drawn is
                    // exactly what is touched.
                    val zoneR = GizmoGeometry.TOUCH_RADIUS_DP.dp.toPx()
                        // v0.5.4: a degenerate content space (collapsed stage,
                        // e.g. the reported 53×30 px surface) must not host
                        // gestures — deltas divide by the content size, so a
                        // few px of drag corrupts the saved transform, and the
                        // 24 dp gizmo zones cover the whole box (a plain tap
                        // classifies as DELETE). Refuse the whole interaction;
                        // the layout guards make this unreachable in practice
                        // (docs/AUDIT_v0.5.3_problems.md §1/§6), this is the
                        // corruption hard-stop with evidence.
                        if (!OverlayLayout.isUsableContentSpace(w, h)) {
                            DiagnosticsLogger.d(
                                "preview", "OVERLAY_GESTURE_REJECTED", opId,
                                "overlay gesture rejected: degenerate content space",
                                meta = listOf(
                                    "contentW" to w.toString(),
                                    "contentH" to h.toString(),
                                ),
                            )
                            return@awaitEachGesture
                        }
                        val layerPlacements = currentPlacements.value
                        // v0.5.0: hit placement -> gesture/selection target
                        // (the PARENT for animated text segments, the overlay
                        // itself otherwise).
                        // v0.12.2 (PONTO 2 — «selecção mínima de 48dp»): the
                        // selection test never smaller than 48 dp around a
                        // small layer.
                        val hitTarget = layerPlacements
                            .lastOrNull { it.contains(downContent, zoneR) }
                            ?.let { targetFor(it) }
                        // v0.5.0: chrome/geometry for the SELECTED PARENT (the
                        // bounding box of its segment placements when animated).
                        val selectedChrome = parentChromeBox(
                            layerPlacements,
                            currentSelected.value,
                        )
                        var mode = GestureMode.IDLE
                        var base: OverlayTransform? = null
                        var moved = false
                        // v0.12.2 (RONDA 5, PONTO 9 — «no editor: gizmo»): the
                        // gesture's duration and move count (GIZMO_PERF).
                        val gestureStartMs = android.os.SystemClock.elapsedRealtime()
                        var gestureMoves = 0
                        var gestureTarget: OverlayItem? = null
                        // v0.4.0 incremental rotation state (D4): the handle
                        // angle is accumulated per event via [GizmoMath
                        // .angleDelta] so crossing the atan2 ±180° seam can
                        // never flip the model rotation by a full turn.
                        var rotateAccum = 0f
                        var lastHandleAngle = 0f
                        // v0.4.0 two-finger pinch/twist state (D3/D4).
                        var pinching = false
                        var pinchStartDist = 0f
                        var pinchBase: OverlayTransform? = null
                        var pinchStartCentroid = Offset.Zero
                        var lastPinchAngle = 0f
                        var pinchRotateAccum = 0f

                        if (hitTarget != null &&
                            hitTarget.id == currentSelected.value &&
                            selectedChrome != null &&
                            !hitTarget.locked
                        ) {
                            // The touched overlay's PARENT is already selected
                            // AND not locked: check handles. Locked overlays
                            // stay selectable (tap falls through to selection
                            // below) but never start a transform/delete
                            // gesture — v0.3.0 layer lock (segments inherit
                            // the parent's lock, so animated blocks behave the
                            // same). The zone radius is resolved above from
                            // GizmoGeometry.TOUCH_RADIUS_DP (the pointerInput
                            // scope is a Density — 24 dp in px).
                            gestureTarget = hitTarget
                            base = KeyframeEvaluator.evaluate(
                                hitTarget, currentPlayhead.value,
                            )
                            // v0.12.1 (RONDA 4, PONTO 9 — «gizmos como num
                            // motor de jogo»): ONE pure hit-test decides
                            // which handle owns the finger — the touch is
                            // taken into the chrome box's LOCAL (rotated)
                            // frame and classified by [GizmoGeometry.zoneAt]:
                            // the RED X arrow (axis-locked move), the GREEN Y
                            // arrow, the rotation ARC, one of the FOUR
                            // proportional corners, the SEPARATE delete chip,
                            // or the FREE body drag. Every handle's zone is
                            // 48 dp wide and the handles sit OUTSIDE the box
                            // on stems — a tiny layer still shows and hits
                            // every handle.
                            // v0.12.2 (RONDA 5, PONTO 2): the same call now
                            // decides the NEW rules — a touch INSIDE the
                            // content is always the free move (checked before
                            // any handle), and the handles sit on the 96 dp
                            // minimum frame, outside a small layer's content.
                            mode = when (selectedChrome.zoneOf(downContent, zoneR)) {
                                GizmoGeometry.Zone.DELETE -> GestureMode.DELETE
                                GizmoGeometry.Zone.ROTATE -> GestureMode.ROTATE
                                GizmoGeometry.Zone.RESIZE_NW,
                                GizmoGeometry.Zone.RESIZE_NE,
                                GizmoGeometry.Zone.RESIZE_SW,
                                GizmoGeometry.Zone.RESIZE_SE,
                                -> GestureMode.SCALE
                                GizmoGeometry.Zone.MOVE_X -> GestureMode.MOVE_AXIS_X
                                GizmoGeometry.Zone.MOVE_Y -> GestureMode.MOVE_AXIS_Y
                                else -> GestureMode.MOVE
                            }
                            if (mode == GestureMode.ROTATE) {
                                lastHandleAngle = angleDeg(
                                    selectedChrome.centerX,
                                    selectedChrome.centerY,
                                    downContent,
                                )
                            }
                            currentOnGesture.value(hitTarget, base)
                        }
                        // v0.12.2 (PONTO 2 — «redimensionar sem saltos»): the
                        // transform AT THE GESTURE'S START. The corner resize
                        // and the rotation are recomputed from IT on every
                        // event (the closed form — GizmoGeometry
                        // .resizeTransform / rotateTransform). The old code
                        // applied the ratio to the RUNNING value each event:
                        // `running × dist/start` compounded, so any outward
                        // drag slammed the scale to the maximum within a few
                        // frames and the rotation ran n× faster than the
                        // finger.
                        val gestureBase = base
                        val scaleStart = selectedChrome?.let {
                            distance(it.centerX, it.centerY, downContent)
                        } ?: 1f
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedPointers = event.changes.filter { it.pressed }
                            val pressed = pressedPointers.isNotEmpty()
                            val pan = event.calculatePan()
                            if (base != null && gestureTarget != null &&
                                mode != GestureMode.DELETE
                            ) {
                                // ---- two-finger pinch/twist upgrade (v0.4.0) ----
                                if (mode == GestureMode.MOVE &&
                                    pressedPointers.size >= 2 && !pinching
                                ) {
                                    val (a, b) = pressedPointers
                                        .take(2).map { it.position }
                                    pinching = true
                                    pinchBase = base
                                    pinchStartDist = twoFingerDistance(a, b)
                                    lastPinchAngle = twoFingerAngle(a, b)
                                    pinchStartCentroid = Offset(
                                        (a.x + b.x) / 2f,
                                        (a.y + b.y) / 2f,
                                    )
                                    pinchRotateAccum = 0f
                                }
                                if (pinching && pressedPointers.size < 2) {
                                    // Back to one finger: continue as a plain
                                    // move from the pinch-accumulated state.
                                    pinching = false
                                }
                                val next = if (pinching && pressedPointers.size >= 2) {
                                    val (a, b) = pressedPointers
                                        .take(2).map { it.position }
                                    val nowDist = twoFingerDistance(a, b)
                                    val nowCentroid = Offset(
                                        (a.x + b.x) / 2f,
                                        (a.y + b.y) / 2f,
                                    )
                                    val nowAngle = twoFingerAngle(a, b)
                                    pinchRotateAccum += GizmoMath.angleDelta(
                                        lastPinchAngle, nowAngle,
                                    )
                                    lastPinchAngle = nowAngle
                                    val pb = pinchBase ?: base
                                    pb.copy(
                                        x = (pb.x +
                                            (nowCentroid.x - pinchStartCentroid.x) / w)
                                            .coerceIn(0f, 1f),
                                        y = (pb.y +
                                            (nowCentroid.y - pinchStartCentroid.y) / h)
                                            .coerceIn(0f, 1f),
                                        scale = GizmoMath.pinchScale(
                                            pb.scale, pinchStartDist, nowDist,
                                        ),
                                        rotationDeg = pb.rotationDeg + pinchRotateAccum,
                                    )
                                } else {
                                    // v0.12.2 (PONTO 2): pointer positions are
                                    // LAYER (stage) coordinates — content
                                    // coordinates for the geometry below.
                                    val pointer = (
                                        pressedPointers.firstOrNull()?.position
                                            ?: down.position
                                        ) - origin
                                    when (mode) {
                                        GestureMode.MOVE -> base.copy(
                                            x = (base.x + pan.x / w).coerceIn(0f, 1f),
                                            y = (base.y + pan.y / h).coerceIn(0f, 1f),
                                        )
                                        // v0.12.1 (PONTO 9): the axis arrows LOCK
                                        // the layer's own axis — the finger's
                                        // drag projected onto the overlay's
                                        // ROTATED axis; the other coordinate
                                        // never moves (however the layer is
                                        // rotated).
                                        GestureMode.MOVE_AXIS_X -> base.copy(
                                            x = (base.x + GizmoGeometry.projectedAxisDelta(
                                                pan.x, pan.y,
                                                selectedChrome!!.transform.rotationDeg,
                                                GizmoGeometry.Axis.X,
                                            ) / w).coerceIn(0f, 1f),
                                        )
                                        GestureMode.MOVE_AXIS_Y -> base.copy(
                                            y = (base.y + GizmoGeometry.projectedAxisDelta(
                                                pan.x, pan.y,
                                                selectedChrome!!.transform.rotationDeg,
                                                GizmoGeometry.Axis.Y,
                                            ) / h).coerceIn(0f, 1f),
                                        )
                                        GestureMode.SCALE -> {
                                            val dist = distance(
                                                selectedChrome!!.centerX,
                                                selectedChrome.centerY,
                                                pointer,
                                            )
                                            // v0.12.1 (PONTO 9): the FOUR corner
                                            // pegs resize PROPORTIONALLY — the
                                            // shared, JVM-tested pure ratio
                                            // (uniform scale, aspect locked).
                                            // v0.12.2 (PONTO 2): from the GESTURE
                                            // START — the shared pure ratio applied
                                            // to the START scale (the closed form
                                            // of GizmoGeometry.resizeTransform),
                                            // never to the running value.
                                            gestureBase!!.copy(
                                                scale = GizmoGeometry.proportionalScale(
                                                    gestureBase!!.scale, scaleStart, dist,
                                                ),
                                            )
                                        }
                                        GestureMode.ROTATE -> {
                                            val angle = angleDeg(
                                                selectedChrome!!.centerX,
                                                selectedChrome.centerY,
                                                pointer,
                                            )
                                            // Incremental, seam-safe
                                            // accumulation (v0.4.0).
                                            rotateAccum += GizmoMath.angleDelta(
                                                lastHandleAngle, angle,
                                            )
                                            lastHandleAngle = angle
                                            // v0.12.2 (PONTO 2): the accumulated
                                            // angle is added to the GESTURE
                                            // START rotation — once, never to the
                                            // running value (rotateTransform).
                                            GizmoGeometry.rotateTransform(
                                                gestureBase!!,
                                                rotateAccum,
                                            )
                                        }
                                        else -> null
                                    }
                                }
                                if (next != null) {
                                    moved = true
                                    gestureMoves++
                                    base = next
                                    currentOnGesture.value(gestureTarget, next)
                                }
                            }
                            event.changes.forEach { it.consume() }
                            if (!pressed) break
                        }

                        if (gestureTarget != null && moved) {
                            DiagnosticsLogger.d(
                                "preview", "GIZMO_PERF", opId,
                                "overlay gesture",
                                meta = listOf(
                                    "mode" to mode.name,
                                    "ms" to (android.os.SystemClock.elapsedRealtime() - gestureStartMs).toString(),
                                    "moves" to gestureMoves.toString(),
                                ),
                            )
                        }
                        val target = gestureTarget
                        when {
                            target != null && mode == GestureMode.DELETE && !moved ->
                                currentOnDelete.value(target)
                            target != null && base != null && moved ->
                                currentOnGestureEnd.value(
                                    target, base.withClampedValues(),
                                )
                            hitTarget != null ->
                                // Plain tap (no drag) on an overlay: select
                                // its PARENT (v0.5.0 — segments select the
                                // block).
                                currentOnTap.value(hitTarget)
                            else ->
                                currentOnTap.value(null)
                        }
                    }
                },
    ) {
        // ------------- content box (at the content origin, clipped) -------------
        // Pass 1 — content: EVERY active overlay renders its pixels here,
        // always (v0.5.3 Compose children; children are composed in zOrder
        // order — placements are sorted ascending, matching the export's
        // texture FIFO). v0.12.2 (PONTO 2): the box is the CONTENT rect,
        // placed at [contentOrigin] inside the stage-sized layer and
        // clipped to it (the parity contract is unchanged — nothing bleeds
        // into the letterbox).
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        currentOrigin.value.x.roundToInt(),
                        currentOrigin.value.y.roundToInt(),
                    )
                }
                .size(contentW_Dp, contentH_Dp)
                .clipToBounds(),
        ) {
            placements.forEach { placed ->
                OverlayPlacementContent(placed, density)
            }
        }

        // ------------- chrome canvas (stage-sized, clipped by the root) -------------
        // Pass 2 — selection chrome: drawn ONLY for the selected PARENT
        // (bounding box of its segments when animated), on top of all
        // content so the handles sit above everything. A LOCKED layer draws
        // bounds-only chrome (no handles): the handles would be inert and
        // only invite dead taps (v0.4.0 — E3). No pointer input of its own:
        // the ROOT surface (above) owns the gesture, and the root's clip is
        // the canvas's clip — drawn ⇔ touchable.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val chrome = parentChromeBox(placements, selectedId)
                ?: return@Canvas
            val locked = parentsList
                .firstOrNull { it.id == (chrome.parentId ?: chrome.overlay.id) }
                ?.locked ?: chrome.overlay.locked
            // v0.12.2 (PONTO 2): the chrome geometry is in CONTENT
            // coordinates — drawn at the content origin inside the stage.
            val origin = currentOrigin.value
            translate(left = origin.x, top = origin.y) {
                drawSelectionChrome(chrome, interactive = !locked)
            }
        }
    }
}

/**
 * One placement's content: a positioned, sized, rotated, alpha-applied box
 * whose child is the resolved [OverlayRender]. Rotation pivots on the box
 * centre (graphicsLayer default), opacity applies to the WHOLE overlay —
 * exactly like the export applies OverlaySettings opacity to the bitmap.
 */
@Composable
private fun OverlayPlacementContent(placed: PlacedOverlay, density: Density) {
    val w = placed.widthPx
    val h = placed.heightPx
    if (w <= 0f || h <= 0f) return
    val left = placed.centerX - w / 2f
    val top = placed.centerY - h / 2f
    val widthDp = with(density) { w.toDp() }
    val heightDp = with(density) { h.toDp() }
    Box(
        modifier = Modifier
            .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
            .size(widthDp, heightDp)
            .graphicsLayer {
                rotationZ = placed.transform.rotationDeg
                alpha = placed.transform.opacity.coerceIn(0f, 1f)
            },
    ) {
        when (val render = placed.render) {
            is OverlayRender.TextBlock ->
                TextBlockContent(render, boxWidthPx = w, density = density)
            is OverlayRender.ImageContent -> Image(
                bitmap = render.bitmap,
                contentDescription = null,
                // The box aspect == the bitmap aspect (computePlacements),
                // so FillBounds maps it 1:1 like the export quad.
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            is OverlayRender.BakedImage -> Image(
                // v0.9.0 (L1): the ONE baked bitmap both pipelines consume —
                // the export draws THIS bitmap with the SAME box (scale x
                // boxScale), so the style pixels land identically.
                bitmap = render.bitmap,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Renders a text block with Compose `Text` primitives, scaled from the
 * canonical block frame to the placement box by the SAME factor the export
 * scales the block bitmap with (boxW / blockW). The lines are the EXACT
 * lines the export bitmap draws ([OverlayBitmapRenderer.wrapTextLines]),
 * rendered one-per-`Text` (maxLines=1) so Compose never re-wraps them —
 * line assignment parity by construction. Line height == font size and the
 * inter-line spacing == 0.22 × fontPx reproduce [OverlayBitmapRenderer
 * .blockSizePx]'s arithmetic; the optional background pill, padding,
 * corner radius, colour and soft shadow match renderTextBlock.
 */
@Composable
private fun TextBlockContent(
    render: OverlayRender.TextBlock,
    boxWidthPx: Float,
    density: Density,
) {
    val layout = render.layout
    val k = if (layout.blockW <= 0) 1f else boxWidthPx / layout.blockW
    val fontSp = with(density) { (layout.fontPx * k).toSp() }
    val lineSpacingDp = with(density) { (layout.lineSpacingPx * k).toDp() }
    val padXDp = with(density) { (layout.padXPx * k).toDp() }
    val padYDp = with(density) { (layout.padYPx * k).toDp() }
    val radiusDp = with(density) { (layout.radiusPx * k).toDp() }
    val hasBg = (layout.bgArgb ushr 24) != 0
    val style = TextStyle(
        color = Color(layout.colorArgb),
        fontSize = fontSp,
        lineHeight = fontSp,
        fontFamily = FontFamily(render.typeface),
        // renderTextBlock draws with a soft shadow (0.08 × fontPx blur,
        // 0.04 × fontPx down, 55% black).
        shadow = Shadow(
            color = Color(0x88000000.toInt()),
            offset = Offset(0f, layout.fontPx * k * 0.04f),
            blurRadius = layout.fontPx * k * 0.08f,
        ),
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (hasBg) {
                    Modifier.background(
                        Color(layout.bgArgb),
                        RoundedCornerShape(radiusDp),
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = padXDp, vertical = padYDp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(lineSpacingDp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            layout.lines.forEach { line ->
                Text(
                    text = line,
                    style = style,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                )
            }
        }
    }
}

private enum class GestureMode {
    IDLE, MOVE, MOVE_AXIS_X, MOVE_AXIS_Y, SCALE, ROTATE, DELETE
}

private fun distance(x: Float, y: Float, point: Offset): Float =
    kotlin.math.hypot((point.x - x).toDouble(), (point.y - y).toDouble()).toFloat()

/** Distance between two touch points (two-finger spread — v0.4.0 pinch). */
private fun twoFingerDistance(a: Offset, b: Offset): Float =
    kotlin.math.hypot(
        (b.x - a.x).toDouble(),
        (b.y - a.y).toDouble(),
    ).toFloat()

/** Clockwise-positive screen angle (y-down) of the a→b vector. */
private fun twoFingerAngle(a: Offset, b: Offset): Float =
    Math.toDegrees(
        kotlin.math.atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble()).toDouble(),
    ).toFloat()

/** Clockwise-positive screen angle (y-down) of [point] around (x, y). */
private fun angleDeg(x: Float, y: Float, point: Offset): Float =
    Math.toDegrees(
        atan2((point.y - y).toDouble(), (point.x - x).toDouble()).toDouble(),
    ).toFloat()

/*
 * Handle geometry: knob centres sit stemPx beyond the rotated bounding box;
 * the zone radius is resolved from density (24 dp) by the calling scope.
 */
private fun PlacedOverlay.stemPx(zone: Float): Float = zone * 1.1f

private fun PlacedOverlay.rotateHandlePos(zone: Float): Offset =
    toCanvas(Offset(0f, -heightPx / 2f - stemPx(zone)))

private fun PlacedOverlay.scaleHandlePos(): Offset =
    toCanvas(Offset(widthPx / 2f, heightPx / 2f))

private fun PlacedOverlay.deleteHandlePos(zone: Float): Offset =
    toCanvas(Offset(widthPx / 2f, -heightPx / 2f))

/**
 * v0.12.1 (RONDA 4, PONTO 9): the touch taken into the box's LOCAL frame
 * (its own rotation undone) and classified by the pure
 * [GizmoGeometry.zoneAt] — the game-engine handle set (arrows, arc, four
 * corners, separated delete, free body).
 */
internal fun PlacedOverlay.zoneOf(touch: Offset, zoneRadiusPx: Float): GizmoGeometry.Zone {
    val rad = Math.toRadians(transform.rotationDeg.toDouble())
    val cosR = kotlin.math.cos(rad).toFloat()
    val sinR = kotlin.math.sin(rad).toFloat()
    val dx = touch.x - centerX
    val dy = touch.y - centerY
    val localX = dx * cosR + dy * sinR
    val localY = -dx * sinR + dy * cosR
    return GizmoGeometry.zoneAt(
        localX, localY,
        halfW = widthPx / 2f,
        halfH = heightPx / 2f,
        zoneRadiusPx = zoneRadiusPx,
    )
}

private fun PlacedOverlay.isInRotateZone(point: Offset, zone: Float): Boolean =
    distanceTo(rotateHandlePos(zone)) <= zone

private fun PlacedOverlay.isInScaleZone(point: Offset, zone: Float): Boolean =
    distanceTo(scaleHandlePos()) <= zone

private fun PlacedOverlay.isInDeleteZone(point: Offset, zone: Float): Boolean =
    distanceTo(deleteHandlePos(zone)) <= zone

private fun PlacedOverlay.distanceTo(point: Offset): Float =
    kotlin.math.hypot(
        (point.x - centerX).toDouble(),
        (point.y - centerY).toDouble(),
    ).toFloat()

/**
 * Selection chrome — v0.12.1 (RONDA 4, PONTO 9) the GAME-ENGINE gizmo set
 * (editor-only, never exported):
 *
 *  - a RED horizontal arrow from the box's right edge (drags move along
 *    the layer's X axis ONLY);
 *  - a GREEN vertical arrow from the top edge (Y axis only);
 *  - a ROTATION knob above the green arrow with an ARC and a curved-arrow
 *    icon (NEVER an X);
 *  - FOUR proportional corner pegs;
 *  - the DELETE chip (the only X in the set) SEPARATE from everything,
 *    diagonally past the NE corner;
 *  - the box outline for free dragging.
 *
 * Every handle is drawn at the position [GizmoGeometry.localHandles] gives
 * the hit-test — what you SEE is what you TOUCH — and the handles sit on
 * stems OUTSIDE the box, so even a tiny layer shows every handle with its
 * full 48 dp touch zone. Locked layers draw bounds-only chrome (v0.4.0 —
 * E3: inert handles only invite dead taps).
 *
 * The legacy single-corner scale knob, top-centre rotate stem and in-box
 * delete chip are kept above as private helpers (no function disappears);
 * the drawing now consumes the GizmoGeometry layout exclusively.
 *
 * v0.12.2 (RONDA 5, PONTO 2 — «moldura mínima de cerca de 96dp, pegas fora
 * do conteúdo; desenho e toque iguais»): the outline and every stem start
 * from the FRAME — [GizmoGeometry.frameHalfExtents]: the content box,
 * never smaller than 96 dp. On a small text the orange frame is the 96 dp
 * minimum (the content's own box is drawn as a thin inner outline), and
 * the pegs/arrows/knob/chip all sit on it — OUTSIDE the content, exactly
 * where [GizmoGeometry.zoneAt] tests them.
 */
private fun DrawScope.drawSelectionChrome(placed: PlacedOverlay, interactive: Boolean) {
    val accent = Color(0xFFF23A12)
    // v0.12.1 (PONTO 9): the game-engine axis convention — RED = X axis,
    // GREEN = Y axis.
    val axisXColor = Color(0xFFE53935)
    val axisYColor = Color(0xFF43A047)
    val zone = GizmoGeometry.TOUCH_RADIUS_DP.dp.toPx()
    val handleR = zone * 0.5f
    val cx = placed.centerX
    val cy = placed.centerY
    val halfW = placed.widthPx / 2f
    val halfH = placed.heightPx / 2f
    // v0.12.2 (PONTO 2): the FRAME — the SAME pure extents the hit test
    // uses (GizmoGeometry.zoneAt → frameHalfExtents): draw == touch.
    val frame = GizmoGeometry.frameHalfExtents(halfW, halfH, zone)
    val h = GizmoGeometry.localHandles(frame.halfW, frame.halfH, zone)
    val left = cx - frame.halfW
    val top = cy - frame.halfH
    // True when the minimum frame grew the box (a small layer).
    val frameIsMin = frame.halfW > halfW + 0.5f || frame.halfH > halfH + 0.5f
    withTransform({
        rotate(degrees = placed.transform.rotationDeg, pivot = Offset(cx, cy))
    }) {
        // The FRAME outline (the 96 dp minimum on a small layer).
        drawRoundRect(
            color = if (interactive) accent else accent.copy(alpha = 0.5f),
            topLeft = Offset(left, top),
            size = Size(frame.halfW * 2f, frame.halfH * 2f),
            cornerRadius = CornerRadius(8f, 8f),
            style = Stroke(width = 2.5f),
        )
        // v0.12.2 (PONTO 2): the CONTENT's own box, as a thin inner outline,
        // whenever the frame is larger than it — the user sees both the
        // text/image limits and the handles' frame.
        if (frameIsMin) {
            drawRect(
                color = accent.copy(alpha = 0.45f),
                topLeft = Offset(cx - halfW, cy - halfH),
                size = Size(placed.widthPx, placed.heightPx),
                style = Stroke(width = 1.5f),
            )
        }
        if (!interactive) return@withTransform
        // ---- RED horizontal arrow (axis-locked X) — from the frame's edge ----
        val xTip = Offset(cx + h.moveX.first, cy)
        drawLine(
            color = axisXColor,
            start = Offset(cx + frame.halfW, cy),
            end = xTip - Offset(handleR * 0.8f, 0f),
            strokeWidth = 3f,
        )
        drawArrowHead(axisXColor, xTip, directionRad = 0f, sizePx = handleR * 1.1f)
        // ---- GREEN vertical arrow (axis-locked Y) — from the frame's edge ----
        val yTip = Offset(cx, cy + h.moveY.second)
        drawLine(
            color = axisYColor,
            start = Offset(cx, cy - frame.halfH),
            end = yTip + Offset(0f, handleR * 0.8f),
            strokeWidth = 3f,
        )
        drawArrowHead(
            axisYColor, yTip,
            directionRad = (-Math.PI / 2.0).toFloat(),
            sizePx = handleR * 1.1f,
        )
        // ---- Rotation knob: ring + ARC with a curved-arrow icon ----
        // (NEVER an X — the delete chip is the only X.)
        val knob = Offset(cx, cy + h.rotate.second)
        // v0.12.2 (PONTO 2): the stem starts at the FRAME's top edge.
        drawLine(color = accent, start = Offset(cx, cy - frame.halfH), end = knob, strokeWidth = 2.5f)
        drawCircle(color = Color(0xCC1B1C22), radius = handleR, center = knob)
        drawCircle(color = accent, radius = handleR, center = knob, style = Stroke(width = 2.5f))
        drawCurvedArrowIcon(knob, handleR, accent)
        // ---- FOUR proportional corner pegs ----
        for ((px, py) in listOf(h.nw, h.ne, h.sw, h.se)) {
            val c = Offset(cx + px, cy + py)
            drawCircle(color = Color(0xCC1B1C22), radius = handleR * 0.7f, center = c)
            drawCircle(
                color = accent,
                radius = handleR * 0.7f,
                center = c,
                style = Stroke(width = 2.5f),
            )
            drawCircle(color = accent, radius = handleR * 0.2f, center = c)
        }
        // ---- The SEPARATE delete chip (the only X) ----
        val del = Offset(cx + h.delete.first, cy + h.delete.second)
        drawCircle(color = Color(0xCCB3261E), radius = handleR, center = del)
        drawLine(
            Color.White,
            del + Offset(-handleR * 0.4f, -handleR * 0.4f),
            del + Offset(handleR * 0.4f, handleR * 0.4f),
            3f,
        )
        drawLine(
            Color.White,
            del + Offset(-handleR * 0.4f, handleR * 0.4f),
            del + Offset(handleR * 0.4f, -handleR * 0.4f),
            3f,
        )
    }
}

/** A filled triangular arrow head pointing along [directionRad]. */
private fun DrawScope.drawArrowHead(
    color: Color,
    tip: Offset,
    directionRad: Float,
    sizePx: Float,
) {
    val dx = kotlin.math.cos(directionRad.toDouble()).toFloat()
    val dy = kotlin.math.sin(directionRad.toDouble()).toFloat()
    val nx = -dy
    val ny = dx
    val base = tip - Offset(dx * sizePx, dy * sizePx)
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(base.x + nx * sizePx * 0.6f, base.y + ny * sizePx * 0.6f)
        lineTo(base.x - nx * sizePx * 0.6f, base.y - ny * sizePx * 0.6f)
        close()
    }
    drawPath(path, color)
}

/**
 * The rotation icon: an ARC sweeping most of the knob with a small arrow
 * head at its end — a CURVED arrow (never the crossing lines of an X).
 */
private fun DrawScope.drawCurvedArrowIcon(
    centre: Offset,
    knobR: Float,
    color: Color,
) {
    val arcR = knobR * 0.55f
    val startAngle = -60f
    val sweep = 280f
    val rect = androidx.compose.ui.geometry.Rect(
        centre.x - arcR, centre.y - arcR, centre.x + arcR, centre.y + arcR,
    )
    drawArc(
        color = color,
        startAngle = startAngle,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = rect.topLeft,
        size = rect.size,
        style = Stroke(width = 2.5f),
    )
    // The head at the arc's END angle (startAngle + sweep = 220°).
    val headAngleRad = Math.toRadians((startAngle + sweep).toDouble())
    val endX = centre.x + arcR * kotlin.math.cos(headAngleRad).toFloat()
    val endY = centre.y + arcR * kotlin.math.sin(headAngleRad).toFloat()
    // Tangent direction of the arc at its end (perpendicular to the
    // radius, sweeping positive): rotate the radius by +90°.
    val tangentRad = headAngleRad + Math.PI / 2.0
    drawArrowHead(color, Offset(endX, endY), tangentRad.toFloat(), knobR * 0.45f)
}
