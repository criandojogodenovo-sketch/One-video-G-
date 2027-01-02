package com.onevideog.editor.editor

import kotlin.math.roundToLong

/**
 * v0.11.1 (BUG 3 — «clips curtos sobrepõem rótulos e pegas») — pure UI
 * geometry of the timeline track elements, in DENSITY-INDEPENDENT dp so the
 * decisions are testable on the JVM.
 *
 * The bug: a short clip's block was padded to a FIXED 56 dp minimum — its
 * true time-span was far narrower — so neighbouring short blocks OVERLAPPED
 * each other (labels and pegs drawn over the next clip's thumbnails), and
 * audio/overlay bars drew 24 dp handles + a full label on bars a few dp
 * wide (the handles covered the neighbours and each other).
 *
 * The fix, all decided here:
 *  - a video block renders at its TRUE width (a visible sliver floor only),
 *    so sequential blocks never overlap each other;
 *  - the trim pegs SHRINK to fit the block (2×peg + a body gap ≤ width);
 *  - the clip label DEGRADES (full → duration-only → hidden) instead of
 *    clipping mid-number over the pegs;
 *  - audio/overlay bar handles shrink the same way, and the bar label
 *    hides below a readable width.
 *
 * Preview/export math is untouched — this is purely how the timeline RENDERS.
 */
object TimelineViewMath {

    /**
     * The floor width of a video clip block (dp). Deliberately SMALL: a
     * sub-second clip shows as a narrow but VISIBLE block at its TRUE
     * timeline position — the previous 56 dp floor stretched short clips
     * over their neighbours. Zoom in to edit precisely (the pegs shrink to
     * fit, see [clipPegWidthDp]).
     */
    const val MIN_BLOCK_WIDTH_DP = 12f

    /** Full trim-peg hit target (dp) — the CapCut-style peg zone. */
    const val PEG_TARGET_DP = 22f

    /** Body gap kept between the two pegs of the narrowest block (dp). */
    const val PEG_BODY_GAP_DP = 8f

    /**
     * Peg hit width that FITS the block: 2×peg + gap ≤ width. Full target
     * while it fits; below that the pegs shrink (never the two pegs
     * overlapping each other or the centre body).
     */
    fun clipPegWidthDp(blockWidthDp: Float): Float {
        if (blockWidthDp <= 0f) return 0f
        return ((blockWidthDp - PEG_BODY_GAP_DP) / 2f)
            .coerceIn(0f, PEG_TARGET_DP)
    }

    /** Label rendering mode of a clip block as its width shrinks. */
    enum class ClipLabelMode {
        /** Trim window + duration (+ speed) — the full CapCut-style label. */
        FULL,
        /** Duration only ("0:04") — fits medium blocks. */
        DURATION_ONLY,
        /** Hidden — a short block shows no overlapping label. */
        HIDDEN,
    }

    /** Full label from this width up (dp). */
    const val FULL_LABEL_MIN_DP = 96f

    /** Duration-only label from this width up (dp); below — hidden. */
    const val DURATION_LABEL_MIN_DP = 34f

    fun clipLabelMode(blockWidthDp: Float): ClipLabelMode = when {
        blockWidthDp >= FULL_LABEL_MIN_DP -> ClipLabelMode.FULL
        blockWidthDp >= DURATION_LABEL_MIN_DP -> ClipLabelMode.DURATION_ONLY
        else -> ClipLabelMode.HIDDEN
    }

    /** Audio/overlay bar trim-handle hit target (dp). */
    const val BAR_HANDLE_TARGET_DP = 24f

    /** Body gap kept between the two handles of a narrow bar (dp). */
    const val BAR_HANDLE_GAP_DP = 6f

    /**
     * Bar handle hit width that FITS the bar (2×handle + gap ≤ width) — a
     * narrow bar's handles never cover each other or the neighbours.
     */
    fun barHandleWidthDp(barWidthDp: Float): Float {
        if (barWidthDp <= 0f) return 0f
        return ((barWidthDp - BAR_HANDLE_GAP_DP) / 2f)
            .coerceIn(0f, BAR_HANDLE_TARGET_DP)
    }

    /** Bar name/duration label visible only from this width up (dp). */
    const val BAR_LABEL_MIN_DP = 48f

    fun barLabelVisible(barWidthDp: Float): Boolean = barWidthDp >= BAR_LABEL_MIN_DP

    // ------------------------------------------------- real content width

    /**
     * v0.12.2 (RONDA 5, PONTO 1 — «VÍDEO ENCURTADO: em TimelineStrip o
     * conteúdo fica limitado à largura do viewport»): the trailing space the
     * timeline renders past its widest element (v0.3.0 — bars placed after
     * the video end stay visible and draggable). One constant, consumed by
     * the ruler, the video track, the audio/overlay lanes AND the tests.
     */
    const val TRAILING_SPACE_MS = 4_000L

    /**
     * v0.12.2 (RONDA 5, PONTO 1): the REAL width of the timeline content in
     * device px — the widest element plus the trailing space, mapped by the
     * SAME [TimelineScale] the ruler uses. This is the width every track
     * row MUST measure: before this round the content Column was measured
     * with the VIEWPORT's maximum width, and `Modifier.width(w)` honours
     * the incoming constraints — so a 5-minute project (or any project at a
     * high zoom) had its ruler, video track and lanes silently clamped to
     * the phone's width: the video looked SHORTENED and nothing slid under
     * the playhead. The strip now measures its content UNBOUNDED
     * (`wrapContentWidth(unbounded = true)`) and panning moves the whole
     * real width under the fixed-centre playhead.
     *
     * Pure — JVM-tested by TimelineContentWidthTest (30 s and 5 min at
     * every zoom).
     */
    fun contentWidthPx(spanMs: Long, scale: TimelineScale): Float =
        scale.timeToPx(spanMs + TRAILING_SPACE_MS)

    /**
     * v0.12.2 (PONTO 1): the width the OLD layout gave a child that asked
     * for [wantedPx] inside a viewport of [viewportWidthPx] — the clamp the
     * bug consisted of. Kept as the RED oracle of the tests: the real
     * content width must equal [wantedPx] for EVERY viewport.
     */
    fun clampedToViewportPx(wantedPx: Float, viewportWidthPx: Float): Float =
        wantedPx.coerceAtMost(viewportWidthPx)

    // ------------------------------------------------- fixed-cursor scrub

    /**
     * v0.11.1 (BUG 4 — «arrastar na timeline move o tempo, cursor fixo ao
     * centro»): the horizontal PAN of the timeline content so the playhead
     * sits at the CENTRE of the viewport — the fixed-cursor model. The
     * content offset (screen px added to every content x): a point at
     * content x renders at screen x + [contentPanPx]; solving screen(center)
     * = pan + timeToPx(playhead) gives pan = centre − playheadPx.
     */
    fun contentPanPx(
        viewportWidthPx: Float,
        playheadPx: Float,
    ): Float = viewportWidthPx / 2f - playheadPx

    /**
     * The content coordinate at the LEFT EDGE of the viewport (the
     * "viewport start" the thumbnail visibility math consumes) under the
     * fixed-cursor model: screen 0 = pan + contentX → contentX = −pan.
     */
    fun viewportStartPx(
        viewportWidthPx: Float,
        playheadPx: Float,
    ): Float = playheadPx - viewportWidthPx / 2f

    /**
     * The scrub-time delta of a horizontal drag under the fixed-cursor
     * model: dragging the STRIP right moves the time UNDER the fixed
     * cursor BACKWARDS (and vice-versa) — the tape follows the finger.
     */
    fun dragDeltaMs(dragPx: Float, msPerPx: Float): Long =
        (-dragPx * msPerPx).roundToLong()
}
