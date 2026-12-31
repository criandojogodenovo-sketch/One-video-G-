package com.onevideog.editor.ui.editor

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.onevideog.editor.R
import com.onevideog.editor.data.Clip
import com.onevideog.editor.editor.EditorViewModel
import com.onevideog.editor.editor.SpeedRampPlanner
import com.onevideog.editor.editor.ThumbFiles
import com.onevideog.editor.editor.ThumbStripMath
import com.onevideog.editor.editor.TimelineLogic
import com.onevideog.editor.editor.TimelineScale
import com.onevideog.editor.ui.home.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Multi-track timeline: scrub ruler, video track (proportional thumbnails),
 * independent audio track rows and deterministic overlay lanes share one
 * horizontal scroll space and playhead.
 *
 * Geometry: ONE [TimelineScale] (density-aware, zoom-aware) drives every
 * width, offset, pointer mapping and the playhead — the v0.2.1 mix of dp
 * layout and px pointer math (taps scrubbing to the wrong time at phone
 * densities, blocks misaligned with the ruler) is fixed by construction.
 *
 * Gesture contract:
 *  - The ruler is the ONLY scrub target (tap + drag), through the ViewModel
 *    scrub protocol so player updates can never fight the finger.
 *  - Tapping a clip/bar selects it; bar body drags move; edge handles trim.
 *  - While playing, the viewport follows the playhead; while scrubbing the
 *    finger owns the viewport (no auto-scroll).
 */
@Composable
fun TimelineStrip(
    viewModel: EditorViewModel,
    onAddAudio: () -> Unit,
    onOpenTool: (Tool) -> Unit,
    onOpenTransition: (Pair<String, String>) -> Unit = {},
) {
    val state by viewModel.ui.collectAsState()
    val project = state.project ?: return
    val density = LocalDensity.current
    val scale = remember(density.density, state.zoom) { TimelineScale(density.density, state.zoom) }
    val durationMs = com.onevideog.editor.editor.ProjectMath.projectDurationMs(project)
    // v0.3.0: the timeline renders out to the widest element so bars placed
    // past the video end stay visible and draggable (they render nothing in
    // preview/export — the ruler shades that region). The PLAYHEAD range
    // stays the project duration (video length): the two numbers are
    // intentionally different.
    val spanMs = com.onevideog.editor.editor.ProjectMath.timelineSpanMs(project)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // v0.11.0 (cartaz): timeline com contorno 1dp (linha clara).
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { viewModel.setZoom(TimelineScale.clampZoom(state.zoom / 1.4f)) }) {
                Icon(
                    Icons.Filled.Remove,
                    contentDescription = stringResource(R.string.a11y_zoom_out),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { viewModel.setZoom(TimelineScale.clampZoom(state.zoom * 1.4f)) }) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = stringResource(R.string.a11y_zoom_in),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(R.string.zoom_label) + " " + String.format("%.1fx", state.zoom),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.timeline_total) + " " + formatDuration(durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val scroll = rememberScrollState()
        val vScroll = rememberScrollState()
        // Real viewport width in px (v0.2.4): the auto-follow window was a
        // hard-coded 600 px — wrong at any density, thrash-prone on 720 px
        // devices like the realme C33. Now the follow window is the actual
        // container width.
        var viewportPx by remember { mutableStateOf(0f) }
        // Keep the playhead visible while playing (instant follow; scrubs do
        // not auto-scroll — the finger owns the viewport while dragging).
        LaunchedEffect(state.playheadMs, state.isPlaying) {
            if (state.isPlaying && !state.isScrubbing) {
                val targetPx = scale.timeToPx(state.playheadMs).toInt()
                val window = (viewportPx.takeIf { it > 0f } ?: 600f) * 0.8f
                if (targetPx < scroll.value || targetPx > scroll.value + window) {
                    scroll.scrollTo(targetPx.coerceAtLeast(0))
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .onGloballyPositioned { viewportPx = it.size.width.toFloat() },
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(vScroll)
                    .horizontalScroll(scroll)
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp),
            ) {
                // Scrub ruler: tap or drag ANYWHERE on it to move the
                // playhead. The one authoritative scrub target — works
                // paused or playing, at any zoom, over any track.
                ScrubRuler(
                    durationMs = durationMs,
                    spanMs = spanMs,
                    scale = scale,
                    viewModel = viewModel,
                    zoom = state.zoom,
                    scrollPx = { scroll.value },
                )
                // Video track — v0.6.0 (H4): between every adjacent pair a
                // TransitionBadge (⚡ when a transition exists, a dim + when
                // the pair has none) opens the TransitionSheet.
                // v0.10.1 (PARTE 3): blocks are POSITIONED ABSOLUTELY at
                // their ruler x (clipStartMs) — padding, transition badges
                // and the minimum width can no longer shift any clip's time
                // (the old Row flow accumulated their widths into the clip
                // offsets, so later blocks sat later than the ruler marked).
                // The track box spans the same width the ruler spans, so the
                // far end keeps the trailing drag space the old 240.dp spacer
                // provided.
                Box(
                    modifier = Modifier
                        .width(
                            with(density) {
                                scale.timeToPx(spanMs + 4_000L).toDp()
                            },
                        ),
                ) {
                    project.clips.forEachIndexed { index, clip ->
                        // The block's absolute timeline x — exactly where the
                        // ruler places this clip's t=0 (output durations).
                        val clipStartPx =
                            scale.timeToPx(TimelineLogic.clipStartMs(project.clips, index))
                        key(clip.id) {
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(clipStartPx.roundToInt(), 0) },
                            ) {
                                ClipBlock(
                                    clip = clip,
                                    index = index,
                                    clipStartPx = clipStartPx,
                                    scrollState = scroll,
                                    viewportPx = { viewportPx },
                                    selected = clip.id == state.selectedClipId,
                                    missing = clip.id in state.missingClipIds,
                                    scale = scale,
                                    projectId = project.id,
                                    thumbRevision = state.thumbRevision,
                                    viewModel = viewModel,
                                    onClick = {
                                        // v0.5.1: unified exclusive selection.
                                        viewModel.selectTimelineClip(
                                            com.onevideog.editor.editor.ClipKind.VIDEO,
                                            clip.id,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    // Transition badges are VIEW markers centered ON the seam
                    // between two clips (half their width each side) — they
                    // never displace the blocks' time positions.
                    project.clips.forEachIndexed { index, clip ->
                        if (index > 0) {
                            val previous = project.clips[index - 1]
                            val transition = project.transitions.firstOrNull {
                                it.betweenClipIds.first == previous.id &&
                                    it.betweenClipIds.second == clip.id
                            }
                            val seamPx =
                                scale.timeToPx(TimelineLogic.clipStartMs(project.clips, index))
                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            (seamPx - 11.dp.toPx()).roundToInt(),
                                            0,
                                        )
                                    },
                            ) {
                                TransitionBadge(
                                    hasTransition = transition != null,
                                    onClick = { onOpenTransition(previous.id to clip.id) },
                                )
                            }
                        }
                    }
                    if (project.clips.isEmpty()) {
                        Text(
                            stringResource(R.string.timeline_no_video),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
                        )
                    }
                }
                // Audio tracks — v0.8.0 (P2): clips are packed into lanes
                // by AudioLanePacker (deterministic; overlapping clips get
                // different rows, non-overlapping ones share). The lane is
                // DISPLAY-ONLY — it is computed here at render time and
                // never stored in the model; audio still overlaps and mixes
                // in preview/export exactly as before. Every clip stays
                // visible (no row cap — the v0.5.1 contract).
                val videoEndMs = com.onevideog.editor.editor.ProjectMath
                    .videoDurationMs(project.clips)
                val audioAssignments = remember(project.audioClips) {
                    com.onevideog.editor.editor.AudioLanePacker.pack(project.audioClips)
                }
                val audioLaneCount = (audioAssignments.maxOfOrNull { it.lane } ?: -1) + 1
                for (lane in 0 until audioLaneCount) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        audioAssignments
                            .filter { it.lane == lane }
                            .forEach { assignment ->
                                AudioTrackRow(
                                    audioClip = assignment.clip,
                                    scale = scale,
                                    selected = assignment.clip.id == state.selectedAudioClipId,
                                    viewModel = viewModel,
                                    onOpenTool = onOpenTool,
                                    videoEndMs = videoEndMs,
                                )
                            }
                    }
                }
                if (project.audioClips.isEmpty()) {
                    Text(
                        stringResource(R.string.timeline_add_audio_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .clickable(onClick = onAddAudio),
                    )
                }
                // Overlay lanes (deterministic lane packing)
                OverlayTrackLanes(
                    scale = scale,
                    viewModel = viewModel,
                    onOpenTool = onOpenTool,
                )
            }
            // Playhead line — a viewport overlay that tracks the horizontal
            // scroll; the lambda-offset is in px and the scale is px-based,
            // so it lines up with the ruler at every density and zoom.
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (scale.timeToPx(state.playheadMs) + 4.dp.toPx()).roundToInt() -
                                scroll.value,
                            0,
                        )
                    }
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * The time ruler used for scrubbing. Pointer x -> time via the SAME
 * [TimelineScale] as the tracks, clamped to [0, durationMs]. Every write
 * goes through the ViewModel scrub protocol ([EditorViewModel.beginScrub] /
 * [scrubTo] / [endScrub]) so the playhead can never be dragged back by
 * player updates.
 *
 * v0.3.0: the ruler spans [0, spanMs + 4 s] ([spanMs] = widest element) and
 * shades [durationMs, spanMs] as the INACTIVE region — elements placed there
 * persist but render nothing, so the user can see why and drag them back.
 * Scrubbing still clamps to [durationMs] (the playhead never enters the
 * inactive region — there is nothing to preview there).
 */
@Composable
private fun ScrubRuler(
    durationMs: Long,
    spanMs: Long,
    scale: TimelineScale,
    viewModel: EditorViewModel,
    zoom: Float,
    scrollPx: () -> Int,
) {
    val density = LocalDensity.current
    // Ruler covers the widest element plus 4 s of trailing space.
    val widthDp = with(density) { scale.timeToPx(spanMs + 4_000L).toDp() }
    Box(
        modifier = Modifier
            .width(widthDp)
            .height(26.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .pointerInput(durationMs, scale.zoom, density.density) {
                detectTapGestures(
                    onTap = { offset ->
                        viewModel.seekTo(scale.pxToTimeClamped(offset.x, durationMs))
                    },
                )
            }
            .pointerInput(durationMs, scale.zoom, density.density) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val mapped = scale.pxToTimeClamped(offset.x, durationMs)
                        // v0.2.4: full coordinate evidence — px, mapped time,
                        // scroll, zoom, density — so a device report can
                        // conclusively show whether the mapping or the finger
                        // produced a playhead position.
                        viewModel.beginScrub(
                            pointerXpx = offset.x,
                            mappedMs = mapped,
                            scrollPx = scrollPx(),
                            zoom = zoom,
                            density = density.density,
                            durationMs = durationMs,
                        )
                        viewModel.scrubTo(mapped)
                    },
                    onDragEnd = {
                        viewModel.endScrub(
                            scrollPx = scrollPx(),
                            zoom = zoom,
                            density = density.density,
                            durationMs = durationMs,
                        )
                    },
                    onDragCancel = {
                        viewModel.endScrub(
                            scrollPx = scrollPx(),
                            zoom = zoom,
                            density = density.density,
                            durationMs = durationMs,
                        )
                    },
                ) { change, _ ->
                    change.consume()
                    // Absolute position (not accumulated deltas) so a fast
                    // fling can never desync from the finger.
                    viewModel.scrubTo(scale.pxToTimeClamped(change.position.x, durationMs))
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pxPerSecond = scale.timeToPx(1_000L)
            // v0.3.0: inactive-region shading — from the video end to the
            // widest element, elements placed there render nothing.
            if (spanMs > durationMs) {
                val deadStart = scale.timeToPx(durationMs)
                drawRect(
                    color = androidx.compose.ui.graphics.Color(0x33F23A12),
                    topLeft = Offset(deadStart, 0f),
                    size = androidx.compose.ui.geometry.Size(
                        size.width - deadStart,
                        size.height,
                    ),
                )
                // Diagonal hatch marks the region as inactive.
                val step = (6 * density.density)
                var hx = deadStart
                var guard = 0
                while (hx < size.width && guard < 600) {
                    drawLine(
                        color = androidx.compose.ui.graphics.Color(0x55F23A12),
                        start = Offset(hx, size.height),
                        end = Offset(hx + size.height, 0f),
                        strokeWidth = 1f,
                    )
                    hx += step
                    guard++
                }
            }
            // Tick every second when zoomed in, every 5 s when zoomed out.
            val stepSeconds = if (pxPerSecond >= 10f) 1 else 5
            val labelStepSeconds = stepSeconds * 5
            val totalSeconds = (spanMs / 1000L).toInt() + 4
            var s = 0
            while (s <= totalSeconds) {
                val x = scale.timeToPx(s * 1000L * stepSeconds)
                if (x > size.width) break
                val isLabel = s % labelStepSeconds == 0
                drawLine(
                    color = if (isLabel) androidx.compose.ui.graphics.Color(0xFFC9C3BF)
                    else androidx.compose.ui.graphics.Color(0xFF6B6560),
                    start = Offset(x, if (isLabel) 6f else size.height - 8f),
                    end = Offset(x, size.height),
                    strokeWidth = 1.5f,
                )
                s += stepSeconds
            }
        }
        // Second labels (only when zoomed in enough to be readable); each
        // label's width is the px-consistent span of 5 seconds.
        if (scale.timeToPx(1_000L) >= 12f) {
            Row(modifier = Modifier.fillMaxHeight()) {
                val labelCount = ((spanMs / 1000L).toInt() + 4) / 5 + 1
                repeat(labelCount.coerceAtMost(600)) { i ->
                    Text(
                        formatDuration(i * 5_000L),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .width(with(density) { scale.timeToPx(5_000L).toDp() })
                            .padding(start = 2.dp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * v0.6.0 (H4): the marker between two adjacent video clips. ⚡ when a
 * transition exists (accent tint), a dim + when the pair has none. Tap opens
 * the TransitionSheet for the pair — the badge is a VIEW marker only: the
 * rendered transition lives in the shared effect pipeline (see
 * TransitionEffects), never in this composable.
 */
@Composable
private fun TransitionBadge(hasTransition: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(22.dp)
            .height(48.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (hasTransition) Icons.Filled.Bolt else Icons.Filled.Add,
            contentDescription = stringResource(R.string.a11y_transition_badge),
            tint = if (hasTransition) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            },
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * One video clip block. v0.9.3 (CapCut-style trim handles): tapping selects
 * the clip and draws the orange frame with TRIM PEGS on both ends; dragging
 * a peg cuts the start/end with LIVE block width, live duration chip and a
 * light haptic. v0.9.4 (BUG 1, device op=pvw-27375504): the drag NO LONGER
 * touches the player — the v0.9.3 boundary-frame "peek" seeked the preview
 * at EVERY drag frame and the decoder sat in permanent BUFFERING (screen
 * flicker/black). The gesture now runs through the pure [TrimDragSession]:
 *  - on drag start the preview is FROZEN once (ViewModel pauses playback;
 *    the SurfaceView keeps showing the last decoded frame — never cleared,
 *    never seeked);
 *  - every movement only advances Compose state (frame, pegs and the
 *    duration chip still update at 60 fps);
 *  - the gesture commits ONCE at the end through the existing
 *    [EditorViewModel.trimClip] (one undo step; the split tool and the TRIM
 *    sheet keep working exactly as before) followed by EXACTLY ONE seek to
 *    the dragged edge's frame in the new window.
 *
 * Drag math: px -> output ms through the shared [TimelineScale], output ->
 * source ms via the clip speed (exact for constant-speed clips; ramped
 * clips get a close approximation during the drag and the EXACT plan at
 * commit) — unchanged from v0.9.3, now inside the tested session.
 *
 * v0.10.1 (PARTE 3): the thumbnail strip is a row of FIXED-WIDTH CELLS —
 * one per 2 s of the clip's OUTPUT timeline (the ruler's time), tiled from
 * the block's left edge, each showing the frame of the instant the ruler
 * marks at its left edge (trim/speed/ramp aware — [ThumbStripMath]). The
 * LAST cell is cropped by the block edge, never stretched; the block has
 * NO horizontal padding on the strip, so cells land exactly on ruler x's.
 * No LazyRow, no strip-scroll of its own — a drag on the block body scrolls
 * the TIMELINE (the parent horizontal scroll owns the gesture once nothing
 * below consumes it). Only the cells intersecting the viewport are
 * composed ([ThumbStripMath.visibleCellRange] via derivedStateOf — the
 * recomposition granularity is one cell, not one scroll pixel), and the
 * decoded-bitmap cache is the bounded ViewModel LRU.
 */
@Composable
private fun ClipBlock(
    clip: Clip,
    index: Int,
    /** The block's absolute timeline x (px) — ruler position of the clip t=0. */
    clipStartPx: Float,
    scrollState: androidx.compose.foundation.ScrollState,
    viewportPx: () -> Float,
    selected: Boolean,
    missing: Boolean,
    scale: TimelineScale,
    projectId: String,
    thumbRevision: Int,
    viewModel: EditorViewModel,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    // Live trim (source ms) — local drag preview; committed once at the end.
    // v0.9.4: the values are owned by the pure [TrimDragSession]; the
    // composables below only mirror them into Compose state (60 fps chip).
    var session by remember(clip.id, clip.trimStartMs, clip.trimEndMs) {
        mutableStateOf<com.onevideog.editor.editor.TrimDragSession?>(null)
    }
    var liveTrimStart by remember(clip.id, clip.trimStartMs) { mutableStateOf<Long?>(null) }
    var liveTrimEnd by remember(clip.id, clip.trimEndMs) { mutableStateOf<Long?>(null) }
    val trimStartMs = liveTrimStart ?: clip.trimStartMs
    val trimEndMs = liveTrimEnd ?: clip.trimEndMs
    val dragging = liveTrimStart != null || liveTrimEnd != null

    val widthDp = with(density) {
        val liveClip = clip.withTrim(trimStartMs, trimEndMs)
        scale.spanToPx(SpeedRampPlanner.outputDurationMs(liveClip)).toDp().coerceAtLeast(56.dp)
    }

    /** Starts (or resumes) the drag session for [peg]. The clip start is
     *  captured ONCE per gesture (stable while the live state holds). */
    fun beginPegDrag(peg: com.onevideog.editor.editor.TrimDragSession.Peg) {
        if (session == null) {
            val clipStart = TimelineLogic.clipStartMs(
                viewModel.ui.value.project?.clips ?: emptyList(),
                index,
            )
            session = com.onevideog.editor.editor.TrimDragSession(
                clip, peg, scale, clipStart,
            )
            viewModel.beginTrimDrag() // freeze the preview ONCE per gesture
        }
    }

    fun commitLiveTrim() {
        val s = session ?: return
        val commit = s.commit()
        if (commit != null) {
            // The gesture's SINGLE outcome: one trim (one undo step) plus
            // EXACTLY ONE seek to the boundary frame of the new window.
            viewModel.trimClip(clip.id, commit.trimStartMs, commit.trimEndMs)
            viewModel.seekTo(commit.seekProjectMs)
        }
        session = null
        liveTrimStart = null
        liveTrimEnd = null
        viewModel.endTrimDrag() // unfreeze after the commit landed
    }

    fun cancelLiveTrim() {
        session?.cancel()
        session = null
        liveTrimStart = null
        liveTrimEnd = null
        viewModel.endTrimDrag()
    }

    Box(modifier = Modifier.width(widthDp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(androidx.compose.foundation.shape.RectangleShape)
                .then(
                    if (selected) {
                        Modifier.border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = androidx.compose.foundation.shape.RectangleShape,
                        )
                    } else {
                        Modifier
                    },
                )
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                    else MaterialTheme.colorScheme.surfaceVariant,
                )
                .clickable(onClick = onClick),
        ) {
            // v0.10.1 (PARTE 3): NO horizontal padding above — the strip
            // below must sit flush with the block's left edge so its cells
            // land exactly on the ruler's x's (the label carries its own).
            ThumbStrip(
                clip = clip,
                trimStartMs = trimStartMs,
                trimEndMs = trimEndMs,
                clipStartPx = clipStartPx,
                scrollState = scrollState,
                viewportPx = viewportPx,
                scale = scale,
                projectId = projectId,
                thumbRevision = thumbRevision,
                index = index,
                viewModel = viewModel,
            )
            Text(
                (if (missing) stringResource(R.string.editor_clip_missing) + " · " else "") +
                    formatDuration(trimStartMs) + "–" + formatDuration(trimEndMs) +
                    " · " + formatDuration(trimEndMs - trimStartMs) +
                    (if (clip.speed != 1f) " · " + String.format("%.2fx", clip.speed) else ""),
                style = MaterialTheme.typography.labelSmall,
                color = if (missing) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        // Trim pegs overlay the block edges; the duration chip floats above.
        // Only when the clip is selected — the CapCut interaction contract.
        // v0.9.4 (BUG 1): the pegs go through the pure TrimDragSession —
        // zero player seeks during the drag, ONE commit + ONE seek at the end.
        if (selected) {
            val pegShape = androidx.compose.foundation.shape.RectangleShape
            // Left peg: drags the clip START.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(22.dp)
                    .height(54.dp)
                    .pointerInput(clip.id, clip.trimStartMs, clip.trimEndMs) {
                        detectDragGestures(
                            onDragStart = { _ ->
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                beginPegDrag(
                                    com.onevideog.editor.editor.TrimDragSession.Peg.START,
                                )
                            },
                            onDragEnd = {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                commitLiveTrim()
                            },
                            onDragCancel = { cancelLiveTrim() },
                        ) { change, dragAmount ->
                            change.consume()
                            // Live values ONLY — the player stays frozen.
                            val s = session ?: return@detectDragGestures
                            val previous = s.liveTrimStartMs
                            s.update(dragAmount.x)
                            if (s.liveTrimStartMs == previous) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            liveTrimStart = s.liveTrimStartMs
                            liveTrimEnd = s.liveTrimEndMs
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(46.dp)
                        .clip(pegShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            // Right peg: drags the clip END.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(22.dp)
                    .height(54.dp)
                    .pointerInput(clip.id, clip.trimStartMs, clip.trimEndMs) {
                        detectDragGestures(
                            onDragStart = { _ ->
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                beginPegDrag(
                                    com.onevideog.editor.editor.TrimDragSession.Peg.END,
                                )
                            },
                            onDragEnd = {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                commitLiveTrim()
                            },
                            onDragCancel = { cancelLiveTrim() },
                        ) { change, dragAmount ->
                            change.consume()
                            // Live values ONLY — the player stays frozen.
                            val s = session ?: return@detectDragGestures
                            val previous = s.liveTrimEndMs
                            s.update(dragAmount.x)
                            if (s.liveTrimEndMs == previous) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            liveTrimStart = s.liveTrimStartMs
                            liveTrimEnd = s.liveTrimEndMs
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(46.dp)
                        .clip(pegShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            // Live duration chip (floats above the block while dragging).
            if (dragging) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-22).dp)
                        .clip(androidx.compose.foundation.shape.RectangleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.9f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        formatDuration(
                            SpeedRampPlanner
                                .outputDurationMs(clip.withTrim(trimStartMs, trimEndMs)),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

/**
 * v0.10.1 (PARTE 3) — the clip's thumbnail strip: fixed-width cells, one per
 * 2 s of OUTPUT timeline, tiled from the block's left edge (which sits at
 * [clipStartPx] of the timeline). Every property of the prescription lives
 * here or in the pure [ThumbStripMath]:
 *  - the strip has NO scroll of its own (the timeline's horizontal scroll
 *    owns gestures — a drag on the clip body scrolls the timeline);
 *  - each cell shows the frame of the instant the ruler marks at the cell's
 *    left edge — trim, speed and ramp aware ([ThumbStripMath.cellSourceMs]);
 *  - the LAST cell is CROPPED by the block's clip shape, never stretched;
 *  - only the cells intersecting the scroll viewport are composed — the
 *    range is a derivedStateOf on the scroll position, so recomposition
 *    happens per CELL crossing, not per scroll pixel, and a 10-minute clip
 *    at zoom 6x composes only what is on screen (memory stays bounded by
 *    the ViewModel's LRU thumbnail cache).
 */
@Composable
private fun ThumbStrip(
    clip: Clip,
    trimStartMs: Long,
    trimEndMs: Long,
    clipStartPx: Float,
    scrollState: androidx.compose.foundation.ScrollState,
    viewportPx: () -> Float,
    scale: TimelineScale,
    projectId: String,
    thumbRevision: Int,
    index: Int,
    viewModel: EditorViewModel,
) {
    val density = LocalDensity.current
    // The LIVE window (during a peg drag the strip follows the cut — cells
    // and their instants recompute from the live trims every drag frame).
    val liveClip = clip.withTrim(trimStartMs, trimEndMs)
    val outputDurationMs = SpeedRampPlanner.outputDurationMs(liveClip)
    val cellCount = ThumbStripMath.cellCount(outputDurationMs)
    val cellWidthPx = scale.timeToPx(ThumbStripMath.THUMB_INTERVAL_MS)
    val cellWidthDp = with(density) { cellWidthPx.toDp() }

    // v0.10.0 (BUG A): the file list key — identity + window + the thumbnail
    // GENERATION revision. The revision bumps when an async generation lands
    // (split halves, relink, trim/undo restore, import strip), which makes
    // this remember re-read the directory the moment the files are ready.
    val thumbFiles = remember(*ThumbFiles.rememberKey(clip, thumbRevision)) {
        viewModel.thumbFilesForClip(clip, projectId)
    }
    val presentCells = thumbFiles.associateBy { file ->
        Regex("_([0-9]+)\\.jpg$").find(file.name)?.groupValues?.get(1)?.toIntOrNull() ?: -1
    }

    // v0.10.1 (PARTE 3): the VISIBLE cell range as a derived state — reading
    // scrollState.value inside derivedStateOf means recomposition fires when
    // a cell crosses the viewport edge, not on every scroll pixel.
    val visibleCells by remember(
        clip.id, clipStartPx, cellWidthPx, cellCount,
    ) {
        derivedStateOf {
            ThumbStripMath.visibleCellRange(
                blockStartPx = clipStartPx,
                cellWidthPx = cellWidthPx,
                cellCount = cellCount,
                viewportStartPx = scrollState.value.toFloat(),
                viewportWidthPx = viewportPx().coerceAtLeast(1f),
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
        if (presentCells.isEmpty()) {
            // No files yet (fresh import/split-half): the labelled
            // placeholder keeps the strip's 48 dp height while the
            // background generation lands.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.clip_label, index + 1),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        for (cell in visibleCells) {
            // The cell's left edge sits at the ruler's x for the OUTPUT time
            // cell × 2 s — measured from the block's left edge, so a block
            // with NO horizontal padding keeps cells exactly on ruler x's.
            val cellLeftPx = cell * cellWidthPx
            ThumbCell(
                file = presentCells[cell],
                cellWidthDp = cellWidthDp,
                cellLeftPx = cellLeftPx,
                thumbRevision = thumbRevision,
                viewModel = viewModel,
            )
        }
    }
}

/** One fixed-width strip cell at [cellLeftPx] — crop, never stretch. */
@Composable
private fun ThumbCell(
    file: File?,
    cellWidthDp: androidx.compose.ui.unit.Dp,
    cellLeftPx: Float,
    thumbRevision: Int,
    viewModel: EditorViewModel,
) {
    // v0.10.0 (BUG A): the revision is part of BOTH keys — regeneration
    // overwrites the file IN PLACE (same path, new frames), so the state
    // and the effect must re-run to decode the new content.
    var bitmap by remember(file?.absolutePath, thumbRevision) {
        mutableStateOf<ImageBitmap?>(null)
    }
    androidx.compose.runtime.LaunchedEffect(file?.absolutePath, thumbRevision) {
        val path = file?.absolutePath ?: return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            viewModel.loadThumbnail(path)?.asImageBitmap()
        }
    }
    Box(
        modifier = Modifier
            .offset { IntOffset(cellLeftPx.roundToInt(), 0) }
            .width(cellWidthDp)
            .fillMaxHeight(),
    ) {
        if (bitmap != null) {
            androidx.compose.foundation.Image(
                bitmap = bitmap!!,
                contentDescription = null,
                // Crop: the frame keeps its aspect ratio and fills the cell —
                // the last cell extending past the block's edge is clipped
                // by the block's rounded-corner clip, never stretched.
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
            )
        }
    }
}
