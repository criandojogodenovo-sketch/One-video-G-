package com.onevideog.editor.ui.editor

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.ViewConfiguration
import com.onevideog.editor.R
import com.onevideog.editor.data.Clip
import com.onevideog.editor.editor.EditorViewModel
import com.onevideog.editor.editor.SpeedRampPlanner
import com.onevideog.editor.editor.ThumbFiles
import com.onevideog.editor.editor.ThumbStripMath
import com.onevideog.editor.editor.TimelineAxisLock
import com.onevideog.editor.editor.TimelineLogic
import com.onevideog.editor.editor.TimelineScale
import com.onevideog.editor.editor.TimelineViewMath
import com.onevideog.editor.ui.home.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt
import com.onevideog.editor.ui.theme.flameGlass

/**
 * Multi-track timeline: scrub ruler, video track (proportional thumbnails),
 * independent audio track rows and deterministic overlay lanes share ONE
 * content space under a FIXED-CENTRE playhead.
 *
 * Geometry: ONE [TimelineScale] (density-aware, zoom-aware) drives every
 * width, offset, pointer mapping and the playhead — the v0.2.1 mix of dp
 * layout and px pointer math (taps scrubbing to the wrong time at phone
 * densities, blocks misaligned with the ruler) is fixed by construction.
 *
 * v0.11.1 (BUG 4 — «arrastar na timeline (incluindo sobre os clips) deve
 * mover o tempo e o preview, com o cursor fixo ao centro»): the horizontal
 * scroll is GONE; the content is always PANNED so the playhead sits at the
 * CENTRE of the viewport ([TimelineViewMath.contentPanPx]) and the playhead
 * line is drawn ONCE at the centre. A drag ANYWHERE over the timeline
 * (ruler, clips, empty space — anything that isn't already consuming the
 * gesture: trim pegs, bar bodies, edge handles, keyframe dots) pans the
 * tape under the fixed cursor through the ViewModel scrub protocol; the
 * tape follows the finger, the time moves the opposite way, the preview
 * follows via [EditorViewModel.endScrub]'s single seek. Taps are unchanged:
 * ruler tap seeks absolutely, clip/bar taps select (and open the tool).
 * Zoom, pegs, handles and selection keep their own gesture consumers and
 * never reach the pan detector.
 *
 * v0.12.1 (RONDA 4, PONTO 1): the pan detector itself is now REAL — the
 * protocol's missing caller (beginScrub/scrubTo/endScrub) is the
 * pointerInput on the BODY Box below, driving the pure
 * [com.onevideog.editor.editor.ScrubDragSession] (JVM-tested).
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
    // The zoom evidence value the scrub protocol logs (re-read on restart —
    // the pan detector's pointerInput keys include scale.zoom).
    val zoom = state.zoom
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
            // v0.12.2 (RONDA 5, PONTO 6 — glass): painel translúcido com
            // gradiente suave e borda clara fina — sem desfoque.
            .flameGlass(accentEdge = false)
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

        val vScroll = rememberScrollState()
        // v0.12.1 (RONDA 4, PONTO 1 — «não há nenhum chamador de
        // beginScrub/scrubTo/endScrub»): the pan gesture's pure math —
        // created fresh on every drag START from the CURRENT playhead, so
        // the session can never run on a stale composition-time snapshot.
        var scrubSession by remember {
            mutableStateOf<com.onevideog.editor.editor.ScrubDragSession?>(null)
        }
        // v0.12.2 (RONDA 5, PONTO 9 — «no editor: scrub»): duration and
        // event count of ONE pan gesture (SCRUB_PERF).
        var scrubStartedAt by remember { mutableStateOf(0L) }
        var scrubEvents by remember { mutableStateOf(0) }
        fun logScrubPerf(how: String) {
            if (scrubStartedAt == 0L) return
            com.onevideog.editor.diag.DiagnosticsLogger.d(
                "timeline", "SCRUB_PERF", null,
                "timeline pan gesture",
                meta = listOf(
                    "how" to how,
                    "ms" to (android.os.SystemClock.elapsedRealtime() - scrubStartedAt).toString(),
                    "events" to scrubEvents.toString(),
                    "zoom" to zoom.toString(),
                ),
            )
            scrubStartedAt = 0L
        }
        // Real viewport width in px (v0.2.4): the follow window was once a
        // hard-coded 600 px — wrong at any density. Under the fixed-cursor
        // model the window IS the container width, always.
        var viewportPx by remember { mutableStateOf(0f) }
        // The content pan keeps the playhead at the viewport CENTRE (pure
        // math — TimelineViewMath.contentPanPx). Recomputed on every
        // playhead/zoom/viewport change; reading `state.playheadMs` inside
        // the offset lambda makes the placement state-aware (the tape slides
        // under the fixed cursor during playback without recomposition).
        val playheadPx = { scale.timeToPx(state.playheadMs) }
        val contentPanPx = {
            TimelineViewMath.contentPanPx(
                viewportWidthPx = viewportPx,
                playheadPx = playheadPx(),
            )
        }
        // Content coordinate at the viewport's left edge — what the
        // thumbnail visibility math consumes (was the scroll offset).
        val viewportStartPx = {
            TimelineViewMath.viewportStartPx(
                viewportWidthPx = viewportPx,
                playheadPx = playheadPx(),
            )
        }

        // v0.12.0 (interface): CABEÇALHOS DE PISTA — a coluna fixa à esquerda
        // lista as pistas com o BOTÃO DE OCULTAR (olho); o corpo da timeline
        // desloca para a direita (a régua, os clips e as barras mantêm as
        // coordenadas — só a origem x muda, o playhead fixo ao CENTRO da
        // ÁREA DO CORPO).
        // v0.12.1 (RONDA 4, PONTO 3 — «alinhar os nomes VID/TEX/IMA/SOM com
        // as pistas»): the heads are (name, heightDp) pairs computed by the
        // SAME packers as the body rows — VID/SOM/TEX/IMA in the BODY's draw
        // order, each label sitting exactly next to the rows it names.
        // v0.12.2 (RONDA 5, PONTO 4): the heads follow the BODY's visibility
        // rules for the hidden tracks (VID/SOM collapse; TEX/IMA stay).
        val hiddenTracks = state.hiddenTracks
        val trackHeadRows = remember(
            state.project?.overlays, state.project?.audioClips, state.project?.clips,
            hiddenTracks,
        ) {
            timelineTrackHeads(state.project, hiddenTracks)
        }
        // v0.12.3 (RONDA 6, PONTO 2 — «a linha "+ Adicionar faixa de áudio"
        // falta em timelineTrackHeads e na altura, o que desalinha os rótulos
        // e esconde faixas. Incluí-la»): the body draws that hint row between
        // the audio lanes and the text lanes whenever the project has no
        // audio — and the header and the strip height now count it
        // ([timelineBodyRows]: the track heads + the hint row, in the BODY's
        // order). Before, the strip was one row shorter than its content:
        // TEX/IMA labels sat one row above their lanes and the last lane
        // needed a scroll to be seen.
        val trackHeads = remember(trackHeadRows, state.project?.audioClips) {
            timelineBodyRows(trackHeadRows, state.project)
        }
        // v0.12.2 (RONDA 5, PONTO 1 — «VÍDEO ENCURTADO»): the REAL content
        // width (pure — TimelineViewMath.contentWidthPx). The ruler, the
        // video track and EVERY audio/overlay lane measure exactly this, so
        // they can never be clamped to the viewport again.
        val contentWidthDp = with(density) {
            TimelineViewMath.contentWidthPx(spanMs, scale).toDp()
        }
        // v0.12.2 (RONDA 5, PONTO 3 — «timeline compacta»): the body is as
        // tall as the rows the project HAS (ruler + its tracks), capped at
        // EditorLayout.TIMELINE_COMPACT_MAX_DP (170 dp) — it scrolls inside
        // beyond the cap. Was a fixed 220 dp: a video-only project gives
        // 130 dp back to the preview. Pure — EditorLayoutTest.
        val timelineHeightDp = com.onevideog.editor.editor.EditorLayout
            .timelineHeightDp(trackHeads.map { it.second }, videoRowVisible = TRACK_VIDEO !in hiddenTracks)
        // v0.12.3 (RONDA 6, PONTO 2 — «bloquear o eixo no início do gesto»):
        // the strip-level AXIS LOCK. A vertical drag scrolls the lanes from
        // ANY point of the strip — empty space, bars, the ruler, the headers
        // — because the strip consumes it in the INITIAL pass, before any
        // child drag handler (bars, trim pegs, keyframe dots) can claim it;
        // a horizontal drag is left to the timeline pan and the children's
        // own gestures, exactly as before. The axis is decided once, at the
        // touch slop ([TimelineAxisLock]).
        val axisLockContext = LocalContext.current
        val axisLockDecay = rememberSplineBasedDecay<Float>()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(timelineHeightDp.dp)
                .onGloballyPositioned { viewportPx = it.size.width.toFloat() }
                .pointerInput(vScroll, axisLockDecay) {
                    detectTimelineAxisLock(
                        scroll = vScroll,
                        decay = axisLockDecay,
                        touchSlop = viewConfiguration.touchSlop,
                        minFlingVelocity = ViewConfiguration.get(axisLockContext)
                            .scaledMinimumFlingVelocity
                            .toFloat(),
                    )
                },
        ) {
            TimelineTrackHeads(
                viewModel = viewModel,
                heads = trackHeads,
                onAddAudio = onAddAudio,
                // v0.12.2 (PONTO 4): the header scrolls WITH the body — the
                // labels stay beside their lanes at any scroll position.
                scrollPx = { vScroll.value.toFloat() },
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onGloballyPositioned { viewportPx = it.size.width.toFloat() }
                    // v0.12.2 (PONTO 1): the viewport CLIPS — the content is
                    // wider than the phone (real width, see below) and only
                    // the part under the viewport is drawn or touchable.
                    .clipToBounds()
                    // v0.12.1 (RONDA 4, PONTO 1): the timeline PAN — the
                    // missing caller of the scrub protocol. A drag anywhere
                    // over the timeline BODY (ruler, clip bodies, empty
                    // space) drives the fixed-cursor scrub: the tape pans
                    // under the centre playhead, the time moves the OPPOSITE
                    // way, the preview freezes for the gesture and follows
                    // with ONE seek at the end ([EditorViewModel.endScrub] —
                    // the PlayheadGate pipeline was already waiting for these
                    // calls since v0.2.4). Children that consume the gesture
                    // FIRST (trim pegs, bar bodies/edge handles, keyframe
                    // dots, taps) never reach this detector — the child
                    // handler consumes the moves, so the pan's touch-slop
                    // watch cancels and the specialised gesture wins.
                    .pointerInput(scale.zoom, density.density, durationMs) {
                        detectDragGestures(
                            onDragStart = { start ->
                                scrubStartedAt = android.os.SystemClock.elapsedRealtime()
                                scrubEvents = 0
                                scrubSession = com.onevideog.editor.editor
                                    .ScrubDragSession(
                                        viewModel.ui.value.playheadMs,
                                        durationMs,
                                        scale.msPerPx,
                                    )
                                viewModel.beginScrub(
                                    pointerXpx = start.x,
                                    mappedMs = viewModel.ui.value.playheadMs,
                                    zoom = scale.zoom,
                                    density = density.density,
                                    durationMs = durationMs,
                                )
                            },
                            onDragEnd = {
                                logScrubPerf("end")
                                scrubSession = null
                                viewModel.endScrub(
                                    mappedMs = viewModel.ui.value.playheadMs,
                                    zoom = scale.zoom,
                                    density = density.density,
                                    durationMs = durationMs,
                                )
                            },
                            onDragCancel = {
                                logScrubPerf("cancel")
                                scrubSession = null
                                viewModel.endScrub(
                                    mappedMs = viewModel.ui.value.playheadMs,
                                    zoom = scale.zoom,
                                    density = density.density,
                                    durationMs = durationMs,
                                )
                            },
                        ) { change, dragAmount ->
                            change.consume()
                            scrubEvents++
                            val s = scrubSession ?: return@detectDragGestures
                            viewModel.scrubTo(s.drag(dragAmount.x))
                        }
                    },
            ) {
                Column(
                    modifier = Modifier
                        // v0.12.2 (RONDA 5, PONTO 1 — «o conteúdo fica limitado
                        // à largura do viewport»): the content measures its
                        // REAL width. Before: this Column was measured with the
                        // viewport's maximum width, and `Modifier.width(w)`
                        // HONOURS the incoming constraints — the ruler
                        // (`.width(spanDp)`), the video track and the lanes
                        // were all silently clamped to the phone's width, so a
                        // 5-minute project (or any project at a high zoom)
                        // rendered as a viewport-wide stub: the video looked
                        // SHORTENED and nothing slid under the playhead.
                        // `unbounded = true` measures the content with NO
                        // maximum width (the children get their true size);
                        // the viewport Box above clips, and the offset below
                        // pans the whole real width under the fixed-centre
                        // playhead ([TimelineViewMath.contentPanPx]).
                        .wrapContentWidth(unbounded = true, align = Alignment.Start)
                        .verticalScroll(vScroll)
                        .offset {
                            IntOffset(contentPanPx().roundToInt(), 0)
                        }
                        .fillMaxHeight(),
                ) {
                // v0.12.0 (interface): HIDDEN tracks skip their rows — the
                // eye of the track header (view density only; the project,
                // preview and export are untouched).
                val hidden = state.hiddenTracks
                // Scrub ruler: TAP to move the playhead absolutely. Drags
                // on it fall through to the timeline pan (BUG 4) — the ruler
                // no longer carries its own drag detector, so its absolute
                // finger mapping can't fight the fixed-cursor panning.
                ScrubRuler(
                    durationMs = durationMs,
                    spanMs = spanMs,
                    scale = scale,
                    viewModel = viewModel,
                )
                // (a pista VÍDEO oculta colapsa abaixo — ver o guarda do Box)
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
                if (TRACK_VIDEO !in hidden) Box(
                    modifier = Modifier
                        // v0.12.1 (PONTO 3): a FIXED row height (was the
                        // clips' natural height) — the VID header's 64dp is
                        // now 1:1 with the body row, always.
                        .height(TRACK_VIDEO_ROW_DP.dp)
                        // v0.12.2 (PONTO 1): the REAL content width (was the
                        // same time span, but clamped by the viewport's max).
                        .width(contentWidthDp),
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
                                    viewportStartPx = viewportStartPx,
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
                val audioLaneCount = if (TRACK_AUDIO in hidden) 0
                else (audioAssignments.maxOfOrNull { it.lane } ?: -1) + 1
                for (lane in 0 until audioLaneCount) {
                    // v0.12.2 (PONTO 1): the lane spans the REAL content
                    // width (was `fillMaxWidth()` — a no-op once the content
                    // is measured unbounded, which would have left the lane
                    // as wide as its widest BAR instead of the ruler).
                    Box(modifier = Modifier.width(contentWidthDp)) {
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
                                    // v0.12.2 (PONTO 1): the row measures the
                                    // real content width.
                                    contentWidthDp = contentWidthDp,
                                )
                            }
                    }
                }
                if (project.audioClips.isEmpty()) {
                    // v0.12.3 (PONTO 2): a FIXED row height — the header's
                    // "+ SOM" cell is 1:1 with it at any font scale (was the
                    // text's natural height, unknown to the header/height).
                    Box(
                        modifier = Modifier
                            .height(TRACK_ADD_AUDIO_ROW_DP.dp)
                            .width(contentWidthDp)
                            .clickable(onClick = onAddAudio),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            stringResource(R.string.timeline_add_audio_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
                // PR#34 (ponto 5): a hidden TEXT/IMAGE track keeps its
                // lanes DRAWN — esbatida (dimmed) — so the user can see and
                // RE-activate it; the eye now hides the track from the
                // PREVIEW (OverlayLayer), not from the timeline.
                // v0.12.1 (PONTO 3): TEX lanes and IMA lanes are SEPARATE
                // groups (each kind packs its own lanes) so the TEX and IMA
                // labels sit exactly on their own rows — text first, images
                // after, matching the header order.
                OverlayTrackLanes(
                    scale = scale,
                    viewModel = viewModel,
                    onOpenTool = onOpenTool,
                    textOnly = true,
                    dimmed = TRACK_TEXT in hidden,
                    contentWidthDp = contentWidthDp,
                )
                OverlayTrackLanes(
                    scale = scale,
                    viewModel = viewModel,
                    onOpenTool = onOpenTool,
                    textOnly = false,
                    dimmed = TRACK_IMAGE in hidden,
                    contentWidthDp = contentWidthDp,
                )
                }
                // The FIXED-CENTRE playhead — drawn ONCE at the BODY's centre
                // (BUG 4: «o cursor fixo ao centro»); the content pans under it.
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (viewportPx / 2f - 1.dp.toPx()).roundToInt(),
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
}

/**
 * v0.12.0 (interface): the CANONICAL track names of the timeline.
 * v0.12.1 (RONDA 4, PONTO 3 — «alinhar os nomes VID/TEX/IMA/SOM com as
 * pistas»): the names are the 3-letter set VID/SOM/TEX/IMA — and they now
 * follow the ORDER the BODY draws the rows (video, then AUDIO lanes, then
 * the TEXT lanes, then the IMAGE lanes) so every label sits next to ITS
 * rows. Pure — JVM-tested by TimelineTrackNamesTest.
 */
internal fun visibleTrackNames(project: com.onevideog.editor.data.OvgProject?): List<String> {
    return timelineTrackHeads(project).map { it.first }
}

/**
 * v0.12.1 (PONTO 3): the track-header rows — (name, heightDp) — aligned
 * 1:1 with the BODY rows of the timeline (the same packers decide the
 * lane counts): VID (64 dp), SOM (38 dp × visible audio lanes), TEX
 * (30 dp × visible text lanes), IMA (30 dp × visible image lanes). Pure —
 * JVM-tested.
 *
 * v0.12.2 (RONDA 5, PONTO 4 — «o rótulo TEX cobre todas as faixas de
 * texto; IMA só imagens»): the header now follows the SAME visibility the
 * BODY applies to [hiddenTracks] — the body collapses the VIDEO row and the
 * AUDIO rows when their track is hidden, while TEX/IMA lanes stay drawn
 * (dimmed). The header used to keep VID/SOM no matter what, so hiding
 * either shifted every label below it onto the WRONG lanes (TEX beside the
 * image lanes, IMA below everything). Each label is one cell that spans
 * ALL the lanes of its kind, and sits exactly beside them.
 */
internal fun timelineTrackHeads(
    project: com.onevideog.editor.data.OvgProject?,
    hiddenTracks: Set<String> = emptySet(),
): List<Pair<String, Float>> {
    if (project == null) {
        return if (TRACK_VIDEO in hiddenTracks) emptyList() else listOf(TRACK_VIDEO to TRACK_VIDEO_ROW_DP)
    }
    val audioLanes = if (project.audioClips.isEmpty() || TRACK_AUDIO in hiddenTracks) 0
    else ((com.onevideog.editor.editor.AudioLanePacker.pack(project.audioClips)
        .maxOfOrNull { it.lane } ?: -1) + 1)
    val textOverlays = project.overlays.filter { it.isText }
    val imageOverlays = project.overlays.filter { !it.isText }
    val textLanes = visibleOverlayLanes(textOverlays)
    val imageLanes = visibleOverlayLanes(imageOverlays)
    return buildList {
        if (TRACK_VIDEO !in hiddenTracks) add(TRACK_VIDEO to TRACK_VIDEO_ROW_DP)
        if (audioLanes > 0) add(TRACK_AUDIO to TRACK_AUDIO_ROW_DP * audioLanes)
        if (textLanes > 0) add(TRACK_TEXT to TRACK_OVERLAY_ROW_DP * textLanes)
        if (imageLanes > 0) add(TRACK_IMAGE to TRACK_OVERLAY_ROW_DP * imageLanes)
    }
}

/** v0.12.3 (RONDA 6, PONTO 2): the "+ Adicionar faixa de áudio" hint row. */
internal const val TRACK_ADD_AUDIO = "+SOM"

/** v0.12.3 (PONTO 2): the hint row's height (dp) — fixed, shared by the body row and the header cell. */
internal const val TRACK_ADD_AUDIO_ROW_DP = 36f

/**
 * v0.12.3 (RONDA 6, PONTO 2): the rows the BODY of the timeline draws, in its
 * order — [heads] (the track heads) plus the "+ Adicionar faixa de áudio"
 * hint row, which the body draws between the audio lanes and the text lanes
 * whenever the project has no audio clips. The header column and the strip
 * height BOTH consume this list, so every label sits beside its own row and
 * the strip is never shorter than its content. Pure — JVM-tested
 * (TimelineBodyRowsTest).
 */
internal fun timelineBodyRows(
    heads: List<Pair<String, Float>>,
    project: com.onevideog.editor.data.OvgProject?,
): List<Pair<String, Float>> {
    if (project == null || project.audioClips.isNotEmpty()) return heads
    val hint = TRACK_ADD_AUDIO to TRACK_ADD_AUDIO_ROW_DP
    // The body's order: video, audio lanes, the hint, text lanes, image
    // lanes — after the SOM head when there is one, else before the first
    // overlay head (the video head may be hidden too), else at the end.
    val afterAudio = heads.indexOfFirst { it.first == TRACK_AUDIO }
    val firstOverlay = heads.indexOfFirst { it.first == TRACK_TEXT || it.first == TRACK_IMAGE }
    val index = when {
        afterAudio >= 0 -> afterAudio + 1
        firstOverlay >= 0 -> firstOverlay
        else -> heads.size
    }
    return heads.toMutableList().apply { add(index, hint) }
}

/** Visible lanes of a packed overlay group (the body caps at 4 per kind). */
internal fun visibleOverlayLanes(overlays: List<com.onevideog.editor.data.OverlayItem>): Int {
    if (overlays.isEmpty()) return 0
    val laneCount = (com.onevideog.editor.editor.LanePacker.pack(overlays)
        .maxOfOrNull { it.lane } ?: -1) + 1
    return laneCount.coerceAtMost(com.onevideog.editor.editor.LanePacker.MAX_LANES_DRAWN)
}

/** Row heights (dp) shared by the body rows and the header column. */
internal const val TRACK_VIDEO_ROW_DP = 64f
internal const val TRACK_AUDIO_ROW_DP = 38f
internal const val TRACK_OVERLAY_ROW_DP = 30f

internal const val TRACK_VIDEO = "VID"
internal const val TRACK_TEXT = "TEX"
internal const val TRACK_IMAGE = "IMA"
internal const val TRACK_AUDIO = "SOM"

/**
 * v0.12.3 (RONDA 6, PONTO 2): the strip-level gesture that gives every
 * timeline drag ONE axis ([TimelineAxisLock]):
 *
 *  - the pointer is followed in the [PointerEventPass.Initial] — the strip
 *    sees every move BEFORE its children;
 *  - under the touch slop nothing happens (taps, long-presses and the
 *    children's own gestures are untouched);
 *  - once the slop is crossed the axis is locked: a VERTICAL drag is
 *    CONSUMED here (so every child drag handler — bar bodies, trim pegs,
 *    keyframe dots, the pan, the content's own scrollable — cancels, which
 *    is what Compose does for a consumed change) and scrolls [scroll]
 *    through its non-suspending dispatchRawDelta; a
 *    HORIZONTAL drag is left alone — the timeline pan and the children's
 *    horizontal gestures work exactly as before;
 *  - on release, a fast vertical drag flings the lanes (the platform's
 *    minimum fling velocity; a spline decay, like a scrollable).
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTimelineAxisLock(
    scroll: androidx.compose.foundation.ScrollState,
    decay: DecayAnimationSpec<Float>,
    touchSlop: Float,
    minFlingVelocity: Float,
) {
    // Compose 1.7's PointerInputScope is not a CoroutineScope on purpose —
    // the fling gets its own structured scope here (cancelled with the
    // pointerInput, and by the next touch).
    coroutineScope {
        var flingJob: kotlinx.coroutines.Job? = null
        while (true) {
            // The gesture itself runs in the pointer-event scope (which only
            // allows its own awaiting calls — the scroll is driven with the
            // non-suspending dispatchRawDelta); the fling it produces is
            // launched OUTSIDE, in this coroutine scope.
            val flingVelocity = awaitPointerEventScope {
                val down = awaitFirstDown(requireUnconsumed = false)
                flingJob?.cancel() // a new touch stops a fling in progress
                val lock = TimelineAxisLock(touchSlop)
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                var last = down.position
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val axis = lock.onMove(
                        dxFromDown = change.position.x - down.position.x,
                        dyFromDown = change.position.y - down.position.y,
                    )
                    if (axis == TimelineAxisLock.Axis.VERTICAL) {
                        scroll.dispatchRawDelta(lock.scrollDeltaFor(change.position.y - last.y))
                        change.consume()
                    }
                    tracker.addPosition(change.uptimeMillis, change.position)
                    last = change.position
                }
                val velocity = tracker.calculateVelocity().y
                if (lock.axis == TimelineAxisLock.Axis.VERTICAL &&
                    lock.shouldFling(velocity, minFlingVelocity)
                ) {
                    lock.flingVelocityFor(velocity)
                } else {
                    null
                }
            }
            if (flingVelocity != null) {
                flingJob = launch { flingTimeline(scroll, flingVelocity, decay) }
            }
        }
    }
}

/** The lanes' fling after a fast vertical drag (content velocity in px/s). */
private suspend fun flingTimeline(
    scroll: androidx.compose.foundation.ScrollState,
    startVelocity: Float,
    decay: DecayAnimationSpec<Float>,
) {
    var last = 0f
    val animation = Animatable(0f)
    scroll.scroll {
        animation.animateDecay(startVelocity, decay) {
            scrollBy(value - last)
            last = value
        }
    }
}

/**
 * v0.12.0 (interface): the track-header column — each row: the NAME (mono,
 * secundário) + the EYE (hide/show that track's rows in the timeline; a
 * hidden track keeps editing/preview/export untouched — this is view
 * density, not data).
 * v0.12.1 (RONDA 4, PONTO 3): the row heights come from
 * [timelineTrackHeads] (the SAME packers/caps the body uses), so every label
 * is vertically 1:1 with the rows it names.
 */
@Composable
private fun TimelineTrackHeads(
    viewModel: EditorViewModel,
    heads: List<Pair<String, Float>>,
    /**
     * v0.12.2 (RONDA 5, PONTO 4): the BODY's vertical scroll (px). The
     * header column scrolls WITH it — before, a body taller than the
     * strip (many lanes; far more common with the compact timeline) slid
     * its lanes under a FIXED header, so TEX/IMA ended up beside the wrong
     * rows. The column is clipped to the header box so it never draws over
     * the zoom row or the tools.
     */
    scrollPx: () -> Float = { 0f },
    /** v0.12.3 (PONTO 2): the "+ SOM" cell adds an audio track, like the body's hint row. */
    onAddAudio: () -> Unit = {},
) {
    val state by viewModel.ui.collectAsState()
    Box(
        modifier = Modifier
            .width(56.dp)
            .fillMaxHeight()
            .clipToBounds(),
    ) {
    Column(
        modifier = Modifier
            .offset { IntOffset(0, -scrollPx().roundToInt()) }
            .padding(top = 26.dp), // alinha com o corpo (por baixo da régua)
    ) {
        heads.forEach { (name, heightDp) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (name == TRACK_ADD_AUDIO) {
                    // v0.12.3 (PONTO 2): the hint row's cell — no label, no
                    // eye; a "+" that adds an audio track.
                    IconButton(onClick = onAddAudio, modifier = Modifier.size(24.dp)) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = stringResource(R.string.timeline_add_audio_hint),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    return@Row
                }
                Text(
                    name,
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { viewModel.toggleTrackHidden(name) },
                    modifier = Modifier.size(24.dp),
                ) {
                    Icon(
                        if (name in state.hiddenTracks) {
                            Icons.Filled.VisibilityOff
                        } else {
                            Icons.Filled.Visibility
                        },
                        contentDescription = name,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
    }
}

/**
 * The time ruler. TAP: pointer x -> time via the SAME [TimelineScale] as the
 * tracks, clamped to [0, durationMs], through [EditorViewModel.seekTo].
 *
 * v0.11.1 (BUG 4): the ruler no longer carries its own drag detector — a
 * drag on it falls through to the TIMELINE PAN (the fixed-cursor scrub of
 * [TimelineStrip]); its old absolute finger mapping would have fought the
 * panning content (the ruler under a moving finger changes meaning every
 * frame). The tap stays absolute and instant; drags anywhere — ruler
 * included — scrub through the ViewModel protocol.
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
) {
    val density = LocalDensity.current
    // Ruler covers the widest element plus 4 s of trailing space.
    // v0.12.2 (PONTO 1): the SAME real width as every track (pure helper)
    // — never clamped, because the content Column measures unbounded.
    val widthDp = with(density) {
        TimelineViewMath.contentWidthPx(spanMs, scale).toDp()
    }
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
 * No LazyRow, no strip-scroll of its own — a drag on the block body pans
 * the TIMELINE (BUG 4: the fixed-cursor scrub owns the gesture once
 * nothing below consumes it). Only the cells intersecting the viewport are
 * composed ([ThumbStripMath.visibleCellRange] via derivedStateOf — the
 * recomposition granularity is one cell, not one scroll pixel), and the
 * decoded-bitmap cache is the bounded ViewModel LRU.
 *
 * v0.11.1 (BUG 3 — «clips curtos sobrepõem rótulos e pegas»): the block
 * renders at its TRUE width (a 12 dp visibility floor only — the old 56 dp
 * floor stretched short clips over their NEIGHBOURS); the label DEGRADES
 * (full → duration-only → hidden — [TimelineViewMath.clipLabelMode]) and
 * the trim pegs SHRINK to fit ([TimelineViewMath.clipPegWidthDp]) so a
 * short clip never draws labels/pegs over the next clip.
 */
@Composable
private fun ClipBlock(
    clip: Clip,
    index: Int,
    /** The block's absolute timeline x (px) — ruler position of the clip t=0. */
    clipStartPx: Float,
    viewportStartPx: () -> Float,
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
        scale.spanToPx(SpeedRampPlanner.outputDurationMs(liveClip)).toDp()
            .coerceAtLeast(TimelineViewMath.MIN_BLOCK_WIDTH_DP.dp)
    }
    // BUG 3: the label degrades instead of clipping mid-number over the
    // pegs; the pegs shrink to fit the block.
    val labelMode = TimelineViewMath.clipLabelMode(widthDp.value)
    val pegWidthDp = TimelineViewMath.clipPegWidthDp(widthDp.value)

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
                .clip(androidx.compose.ui.graphics.RectangleShape)
                .then(
                    if (selected) {
                        Modifier.border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = androidx.compose.ui.graphics.RectangleShape,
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
                viewportStartPx = viewportStartPx,
                viewportPx = viewportPx,
                scale = scale,
                projectId = projectId,
                thumbRevision = thumbRevision,
                index = index,
                viewModel = viewModel,
            )
            // v0.11.1 (BUG 3): the label degrades with the block width —
            // full label, duration only, or NOTHING (never clipped
            // mid-number over the pegs/the next clip).
            when (labelMode) {
                TimelineViewMath.ClipLabelMode.FULL -> Text(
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
                TimelineViewMath.ClipLabelMode.DURATION_ONLY -> Text(
                    (if (missing) stringResource(R.string.editor_clip_missing) + " " else "") +
                        formatDuration(trimEndMs - trimStartMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (missing) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
                TimelineViewMath.ClipLabelMode.HIDDEN -> Unit
            }
        }

        // Trim pegs overlay the block edges; the duration chip floats above.
        // Only when the clip is selected — the CapCut interaction contract.
        // v0.9.4 (BUG 1): the pegs go through the pure TrimDragSession —
        // zero player seeks during the drag, ONE commit + ONE seek at the end.
        if (selected) {
            val pegShape = androidx.compose.ui.graphics.RectangleShape
            // v0.11.1 (BUG 3): the peg hit zone shrinks with the block
            // ([TimelineViewMath.clipPegWidthDp]) — a short clip's pegs never
            // overlap each other or the neighbour's block.
            val pegZoneWidthDp = pegWidthDp.dp
            // Left peg: drags the clip START.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(pegZoneWidthDp)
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
                    .width(pegZoneWidthDp)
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
                        .clip(androidx.compose.ui.graphics.RectangleShape)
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
    /** Content coordinate at the viewport's left edge (fixed-cursor pan). */
    viewportStartPx: () -> Float,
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

    // v0.10.1 (PARTE 3) / v0.11.1 (BUG 4): the VISIBLE cell range as a
    // derived state — reading the viewport start (now the fixed-cursor pan
    // position, still a snapshot read: the playhead) inside derivedStateOf
    // means recomposition fires when a cell crosses the viewport edge, not
    // on every pan pixel.
    val visibleCells by remember(
        clip.id, clipStartPx, cellWidthPx, cellCount,
    ) {
        derivedStateOf {
            ThumbStripMath.visibleCellRange(
                blockStartPx = clipStartPx,
                cellWidthPx = cellWidthPx,
                cellCount = cellCount,
                viewportStartPx = viewportStartPx(),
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
