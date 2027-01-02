package com.onevideog.editor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.onevideog.editor.R
import com.onevideog.editor.data.OverlayTransform
import com.onevideog.editor.data.ProjectAspect
import com.onevideog.editor.diag.DiagContext
import com.onevideog.editor.diag.DiagSanitizer
import com.onevideog.editor.diag.DiagnosticsLogger
import com.onevideog.editor.diag.OpRegistry
import com.onevideog.editor.editor.AudioPreviewController
import com.onevideog.editor.editor.ClipEffectPlan
import com.onevideog.editor.editor.ClipEffectsFactory
import com.onevideog.editor.editor.EditorViewModel
import com.onevideog.editor.editor.PlaybackDomains
import com.onevideog.editor.editor.OverlayDrawGate
import com.onevideog.editor.editor.OverlayLayout
import com.onevideog.editor.editor.PlaybackErrorInfo
import com.onevideog.editor.editor.PlaybackErrorPolicy
import com.onevideog.editor.editor.PlayheadGate
import com.onevideog.editor.editor.PreviewEffectFamily
import com.onevideog.editor.editor.PreviewEffectSuspension
import com.onevideog.editor.editor.PreviewProcessingPolicy
import com.onevideog.editor.editor.PreviewRebuildPolicy
import com.onevideog.editor.editor.PreviewRecoveryBudget
import com.onevideog.editor.editor.ProjectMath
import com.onevideog.editor.editor.SpeedRampPlanner
import com.onevideog.editor.editor.TimelineLogic
import com.onevideog.editor.editor.ViewportGeometryTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collect

/** Bounded playback-state name for diagnostics (no reflection, no churn). */
private fun playbackStateName(state: Int): String = when (state) {
    Player.STATE_IDLE -> "IDLE"
    Player.STATE_BUFFERING -> "BUFFERING"
    Player.STATE_READY -> "READY"
    Player.STATE_ENDED -> "ENDED"
    else -> "#$state"
}

/**
 * v0.7.0 (K4): the preview playback speed for [clip] at [playheadMs] — the
 * ramp segment's speed at the playhead (ramp-aware; EXACTLY [Clip.speed]
 * for clips without valid ramps, so pre-v0.7.0 behaviour is unchanged).
 */
private fun rampAwareSpeed(
    clip: com.onevideog.editor.data.Clip,
    playheadMs: Long,
    clipStartMs: Long,
): Float {
    if (clip.speedRamps.isEmpty()) return clip.speed
    return SpeedRampPlanner.speedAtProjectLocalMs(
        clip,
        (playheadMs - clipStartMs).coerceAtLeast(0),
    )
}

private fun mediaItemFor(clip: com.onevideog.editor.data.Clip): MediaItem =
    MediaItem.Builder()
        .setUri(android.net.Uri.parse(clip.uri))
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(clip.trimStartMs)
                .setEndPositionMs(clip.trimEndMs)
                .build(),
        )
        .build()

/**
 * Real-time composition preview.
 *
 * Rendering pipeline (v0.3.1): the active clip's video, speed and colour
 * adjustments are rendered by the Media3 GL pipeline through
 * `ExoPlayer.setVideoEffects(...)` from the SAME factory the export
 * composition builds ([ClipEffectsFactory]) — one shared implementation, no
 * duplicated timeline/effect math. Overlay pixels are drawn by the Compose
 * [OverlayLayer] on top of the PlayerView, ALWAYS visible for every overlay
 * active at the current playhead (v0.3.1 device fix — the ExoPlayer GL
 * pipeline did not composite overlay textures on the affected device, so
 * overlays only appeared while selected/manipulated; the export path was
 * unaffected). Both renderers share the normalized-position model, so the
 * preview matches the exported frame.
 *
 * Effects lifecycle (verified against Media3 1.4.1 sources):
 *  - `setVideoEffects` MUST be called before `prepare` for the first item;
 *  - a changed effect list applies at the NEXT input stream, so after any
 *    colour/speed/aspect edit the list is rebuilt and the current item is
 *    re-prepared at the current position (one decoder init per commit).
 *    v0.3.1: overlay edits do NOT rebuild — the preview list has no
 *    OverlayEffect and the Compose layer re-renders from project state.
 *
 * Playback contract (unchanged from v0.2.1):
 * - The ViewModel owns ONE authoritative playhead (`state.playheadMs`).
 * - `state.isPlaying` is mirrored to the player in its own effect.
 * - While `state.isScrubbing`, the pointer owns the playhead; the periodic
 *   publisher refuses to publish unless the player is actually playing, so
 *   an async seek can never drag the playhead back to the old position.
 * - Same-clip seeks call `player.seekTo` (keeps the decoder); the media item
 *   is only rebuilt when the active clip (or the effects) change.
 * - Audio: [AudioPreviewController] is driven from one main-thread loop and
 *   reports decoder failures via [EditorViewModel.audioPreviewError].
 * - The transport row lives in [EditorScreen] BELOW the canvas.
 */
@Composable
fun PreviewStage(viewModel: EditorViewModel) {
    val state by viewModel.ui.collectAsState()
    val project = state.project ?: return
    val context = LocalContext.current

    val durationMs = ProjectMath.projectDurationMs(project)
    val clipIndex = TimelineLogic.clipIndexAt(project.clips, state.playheadMs)
    val currentClip = project.clips.getOrNull(clipIndex)
    val clipStart = TimelineLogic.clipStartMs(project.clips, clipIndex)

    // Content aspect: project aspect, or the active clip's source aspect.
    // The preview effect list ends with the same Presentation the export
    // applies, so the GL frame geometry matches the exported frame exactly.
    val contentAspect = when (val aspect = project.aspectEnum) {
        ProjectAspect.SOURCE -> currentClip?.sourceAspect ?: 16f / 9f
        else -> aspect.ratio() ?: 16f / 9f
    }

    // ------------------------------ audio preview -----------------------------
    val audioController = remember {
        AudioPreviewController(context).apply {
            onClipError = { _, code -> viewModel.audioPreviewError.value = code }
        }
    }

    // ------------------------------ video player ------------------------------
    // v0.2.4: the surface detach timeout is raised from the 2 s default for
    // this device class. Media3 1.4.1 (ExoPlayerImpl.setVideoOutputInternal)
    // blocks up to detachSurfaceTimeoutMs waiting for the playback thread to
    // detach the TextureView; the GL effects pipeline re-init on a Unisoc
    // T612 can exceed 2 s, which produced the reported
    // ExoTimeoutException("Detaching surface timed out.") via onPlayerError.
    //
    // v0.10.1 (PARTE 2): the player is COMPOSE STATE, not a remember-fixed
    // instance — a wedged pipeline (owner evidence 10:22:00 / 10:22:33:
    // consecutive curves/camera edits leave the player in BUFFERING forever)
    // is recovered by RECREATING the player: a fresh instance, the effects
    // attached BEFORE prepare, at the SAME video instant. The old instance is
    // released through the guarded rc.2 BUG C teardown sequence.
    var playerViewRef by remember {
        mutableStateOf<androidx.media3.ui.PlayerView?>(null)
    }
    val buildPlayer: () -> ExoPlayer = {
        ExoPlayer.Builder(context)
            .setDetachSurfaceTimeoutMs(10_000)
            .build()
            .apply { repeatMode = Player.REPEAT_MODE_OFF }
    }
    var player by remember { mutableStateOf(buildPlayer()) }
    // One preview correlation id per composition instance: every effect
    // rebuild / player error / activation event of this session shares it.
    val previewOpId = remember { OpRegistry.newOpId("pvw") }
    DisposableEffect(Unit) {
        onDispose {
            // v0.2.4 dispose sequence: quiesce BEFORE release so the playback
            // thread is not mid-frame when the surface detaches (reduces the
            // detach-timeout window), then release. A release failure on a
            // slow GL pipeline is RECORDED with full detail and must not
            // crash composition teardown — the player keeps releasing in the
            // background; rethrowing here would kill the editor AFTER the
            // player is already gone. Not a silent swallow: it is logged.
            //
            // v0.10.0 (BUG C — owner reproduction op=pvw-4d8cd7f1: edit
            // câmara/curvas -> sair do editor -> "Detaching surface timed
            // out"): teardown ORDER — clear the video surface binding and
            // STOP the player BEFORE the navigation destroys the PlayerView
            // surface, so release() has nothing left to detach from a dying
            // surface and no longer blocks on the GL pipeline re-init.
            // Android-only (surface/thread plumbing) — NÃO TESTADO em JVM,
            // verificado no dispositivo em rc.2.
            // v0.10.1 (PARTE 2): the delegated `player` reads the CURRENT
            // instance — a recreated session releases its LAST player here.
            val toRelease = player
            runCatching { toRelease.playWhenReady = false }
            playerViewRef?.let { runCatching { it.player = null } }
            runCatching { toRelease.clearVideoSurface() }
            runCatching { toRelease.stop() }
            try {
                toRelease.release()
            } catch (t: Throwable) {
                DiagnosticsLogger.e(
                    "playback", "PLAYER_RELEASE", previewOpId,
                    "player release threw (surface detach timed out; " +
                        "release continues in background)",
                    t,
                )
            }
            audioController.release()
        }
    }

    // v0.2.5 geometry evidence: the three REAL dimension sources are tracked
    // separately (master-prompt item 2 — "PREVIEW_RENDER w=0 h=0"):
    //   video  = decoder output geometry (onVideoSizeChanged)
    //   surface= the TextureView/PlayerView layout size
    //   viewport = the fitted content box inside the stage container
    var videoSize by remember { mutableStateOf(VideoSize.UNKNOWN) }
    var surfaceSize by remember { mutableStateOf(0 to 0) }
    // v0.5.9 (PONTO C): bounded playback state as COMPOSE state — drives the
    // overlay-draw gate below (overlays hidden while the player is
    // BUFFERING, i.e. the video frame on screen is stale/absent).
    var playerState by remember { mutableStateOf(Player.STATE_IDLE) }
    val geometryTracker = remember { ViewportGeometryTracker() }
    // v0.9.4 (BUG 3): PREVIEW_RENDER is change-only — onVideoSizeChanged
    // fires on every (re)prepare and the SAME decoder geometry must not
    // re-emit the evidence event.
    val renderLogGate = remember { com.onevideog.editor.editor.PreviewRenderLogGate() }
    // v0.5.7 (ponto 5): the CLIP's declared video geometry (probed at import
    // and persisted with the project) is authoritative when the decoder has
    // not reported a size (video=none in every VIEWPORT_GEOMETRY of the
    // 2026-10-21 report — onVideoSizeChanged never fired even with clips).
    // The preview layout never depended on the player (fitRect uses
    // contentAspect); this makes the reported GEOMETRY equally independent.
    val clipVideoSize = remember(currentClip?.id) {
        val c = currentClip
        if (c != null && c.width > 0 && c.height > 0) {
            VideoSize(c.width, c.height, 0, 1f)
        } else {
            VideoSize.UNKNOWN
        }
    }
    val effectiveVideoSize =
        if (videoSize.width > 0 && videoSize.height > 0) videoSize else clipVideoSize
    // The clip currently prepared in the player (null until the first load).
    // Declared BEFORE the player listener so the v0.5.7 error recovery can
    // read it (the listener outlives one composition's captured values).
    var loadedClipId by remember { mutableStateOf<String?>(null) }
    // v0.5.7 (ponto 4): last effect list handed to the player + bounded
    // recovery budget. onPlayerError re-attaches the list, re-prepares at the
    // playhead and lets the user resume — instead of stalling on a dead GL
    // pipeline. STATE_READY refunds the budget so a healthy session never
    // runs out; a persistently broken stream stops after MAX tries (no loop).
    // v0.9.1 (BUG B): the budget is a testable object ([PreviewRecoveryBudget])
    // and a MANUAL reload re-arms it (onManualReload) — the device report
    // showed the editor staying dead after the budget drained because
    // nothing ever refilled it outside a READY that could never happen.
    var lastEffects by remember {
        mutableStateOf<List<androidx.media3.common.Effect>?>(null)
    }
    val recoveryBudget = remember { PreviewRecoveryBudget() }
    // v0.9.3: the processing-fault policy — the SAME poisoned effect chain
    // must never be re-prepared three times (the v0.9.2 report: 3x
    // VIDEO_FRAME_PROCESSING_FAILED, then the recovery churn itself threw
    // "Detaching surface timed out", a GENERIC code that skipped the degrade
    // path and left the player dead in IDLE). One quick retry, then the
    // repeat suspends the preview GL effects (banner + working player).
    val processingPolicy = remember { PreviewProcessingPolicy() }
    // v0.9.3: the list instance CURRENTLY registered with the player —
    // a redundant setVideoEffects of the SAME instance is skipped (the
    // re-prepare alone forces the new input stream; less GL churn on the
    // affected device class).
    var attachedEffects by remember {
        mutableStateOf<List<androidx.media3.common.Effect>?>(null)
    }
    // v0.10.1 (PARTE 2): the per-effect PREVIEW suspension — replaces the
    // v0.9.1 whole-chain glEffectsSuspended. A repeat processing failure
    // suspends ONLY the family the exception points to (stack frames name the
    // app's shader programs), or the next family of the deterministic
    // fallback order when the culprit is unknown. The PROJECT is never
    // touched (the export list is always the full one); speed/Presentation
    // (timing + geometry) are never suspended.
    val effectSuspension = remember { PreviewEffectSuspension() }
    var suspendedFamilies by remember {
        mutableStateOf<Set<PreviewEffectFamily>>(emptySet())
    }
    // Forward reference holder: the (later-declared) recreate function is
    // invoked from the player listener; Kotlin locals need this one hop.
    val recreateHook = remember {
        mutableStateOf<(
            (
                com.onevideog.editor.data.Clip,
                List<androidx.media3.common.Effect>,
                Long, Long, Boolean, String,
                ) -> Unit
            )?>(null)
    }

    // Keep the icon/state and the player in lock-step: STATE_ENDED and decode
    // errors flip `isPlaying` off so the UI never shows a phantom "playing".
    // v0.10.1 (PARTE 2): the listener is a remembered OBJECT so a recreated
    // player can register it IMMEDIATELY (before the recomposition runs the
    // DisposableEffect below) — errors in that window are not lost.
    val playerListener = remember {
        object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                // v0.5.9 (PONTO C): publish the state for the overlay gate.
                playerState = playbackState
                // Keep the icon/state and the player in lock-step: STATE_ENDED
                // flips `isPlaying` off so the UI never shows a phantom
                // "playing" (and pressing play can restart the item).
                if (playbackState == Player.STATE_ENDED) viewModel.setPlaying(false)
                // v0.5.7 (ponto 4): a READY pipeline proves the current
                // effect list + media item work — refund the recovery budget.
                // v0.9.3: READY also proves the processing fault stretch is
                // over (the processing-fault counter resets).
                if (playbackState == Player.STATE_READY) {
                    recoveryBudget.onReady()
                    processingPolicy.onPipelineProven()
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                // v0.2.4: real-render evidence — this fires when the decoder
                // has output configured for the surface, distinguishing
                // "frame actually produced" from "item prepared/effects list
                // attached". v0.2.5: a 0x0 callback is NO LONGER reported as
                // geometry (it means no video track was decoded for this
                // item — e.g. an audio-only item) so the report cannot
                // misread w=0 as a decode failure without evidence.
                // v0.3.0: the event carries the playback context (state +
                // playhead vs video range) so "parked at the end / player
                // stopped" can never be misread as "the video was lost".
                // v0.9.4 (BUG 3): change-only — the same geometry (or a
                // repeated no-video-track callback) emits ONCE; only a REAL
                // geometry change logs again.
                videoSize = size
                if (!renderLogGate.shouldLog(size.width, size.height, size.pixelWidthHeightRatio)) {
                    return
                }
                if (size.width <= 0 || size.height <= 0) {
                    // v0.10.1 (PARTE 2): read the CURRENT project through the
                    // `state` delegate — the remembered listener outlives the
                    // composition that created it.
                    val clips = state.project?.clips ?: emptyList()
                    val videoEnd = ProjectMath.videoDurationMs(clips)
                    DiagnosticsLogger.d(
                        "preview", "PREVIEW_RENDER", previewOpId,
                        "no video track geometry for this item (video=none)",
                        meta = listOf(
                            "video" to "none",
                            "playerState" to playbackStateName(player.playbackState),
                            "playheadMs" to state.playheadMs.toString(),
                            "videoEndMs" to videoEnd.toString(),
                            "playheadInsideVideo" to
                                (state.playheadMs < videoEnd && clips.isNotEmpty())
                                    .toString(),
                        ),
                    )
                } else {
                    DiagnosticsLogger.d(
                        "preview", "PREVIEW_RENDER", previewOpId,
                        "decoder produced output geometry",
                        meta = listOf(
                            "w" to size.width.toString(),
                            "h" to size.height.toString(),
                            "pixelWH" to (size.pixelWidthHeightRatio.toString()),
                        ),
                    )
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                viewModel.setPlaying(false)
                DiagnosticsLogger.e(
                    "playback", "PLAYER_ERROR", previewOpId,
                    "preview player error",
                    throwable = error,
                    meta = listOf("code" to error.errorCodeName),
                    // v0.10.1 (PARTE 4): the full stack of EVERY cause — the
                    // device reports must identify the failing GL program
                    // without a debugger attached.
                    fullStack = true,
                )
                val isProcessingError =
                    PlaybackErrorPolicy.classify(error.errorCode) ==
                        PlaybackErrorPolicy.Kind.EFFECT_PROCESSING

                // The re-prepare sequence shared by the automatic recovery and
                // the manual reload (v0.9.1) — ONE implementation, no drift.
                // v0.9.3: setVideoEffects only when the registered instance
                // actually differs — a re-prepare alone forces the new input
                // stream, so re-attaching the SAME list is pure GL churn.
                fun reprepareAtPlayhead(
                    clips: List<com.onevideog.editor.data.Clip>,
                    clip: com.onevideog.editor.data.Clip,
                    index: Int,
                    playheadMs: Long,
                ) {
                    player.playWhenReady = false
                    val toAttach = lastEffects
                    if (toAttach != null && toAttach !== attachedEffects) {
                        player.setVideoEffects(toAttach)
                        attachedEffects = toAttach
                    }
                    val clipStartMs = TimelineLogic.clipStartMs(clips, index)
                    val localMs = ProjectMath.projectToItemLocalMs(
                        clip,
                        (playheadMs - clipStartMs).coerceAtLeast(0),
                    )
                    player.setMediaItem(
                        mediaItemFor(clip),
                        PlaybackDomains.clampItemPositionMs(clip, localMs),
                    )
                    player.setPlaybackSpeed(rampAwareSpeed(clip, playheadMs, clipStartMs))
                    player.prepare()
                }

                // v0.9.3 policy decision (BEFORE surfacing any dialog):
                //  - processing family: the 1st failure gets ONE quick retry;
                //    the REPEAT suspends the failing preview effects immediately;
                //  - a TIMEOUT while a processing fault is suspected (the
                //    recovery churn of the poisoned pipeline — the device
                //    report's "Detaching surface timed out") suspends too;
                //  - every other code follows the bounded budget path.
                val isTimeout =
                    error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT
                val suspendNow = when {
                    suspendedFamilies.size >= PreviewEffectFamily.values().size -> false
                    isProcessingError -> processingPolicy.onProcessingError()
                    isTimeout && processingPolicy.hasProcessingFault ->
                        processingPolicy.onTimeoutDuringProcessingFault()
                    else -> false
                }

                // v0.10.1 (PARTE 2 — per-effect degradation, replaces the
                // v0.9.1 whole-chain suspension): on the REPEAT failure,
                // suspend ONLY the family the exception points at (its stack
                // frames name this app's shader programs), or the next
                // family of the deterministic fallback order when the culprit
                // is unknown — and revive the preview with a FRESH player
                // that attaches the reduced list BEFORE prepare, at the SAME
                // video instant (never a re-apply on the instance that just
                // failed). The project is never touched — the export keeps
                // every effect (PARITY.md), and the banner names what the
                // preview dropped.
                if (suspendNow) {
                    val ui = viewModel.ui.value
                    val proj = ui.project
                    val index = proj?.let { TimelineLogic.clipIndexAt(it.clips, ui.playheadMs) } ?: -1
                    val clip = proj?.clips?.getOrNull(index)
                    if (proj != null && clip != null) {
                        val families = effectSuspension.onProcessingFailure(error)
                        suspendedFamilies = families
                        val clipStartMs = TimelineLogic.clipStartMs(proj.clips, index)
                        val partial = DiagContext.withOp(previewOpId) {
                            ClipEffectsFactory.effectsFor(
                                context = context,
                                project = proj,
                                clip = clip,
                                clipStartMs = clipStartMs,
                                forPreview = true,
                                previewSuspension = families,
                            )
                        }
                        lastEffects = partial
                        attachedEffects = partial
                        runCatching {
                            recreateHook.value?.invoke(
                                clip, partial, ui.playheadMs, clipStartMs,
                                /* wasPlaying = */ false,
                                "processing-fault-repeat",
                            )
                        }.onSuccess {
                            processingPolicy.onPipelineProven()
                            DiagnosticsLogger.w(
                                "playback", "PREVIEW_EFFECT_SUSPENDED", previewOpId,
                                "preview-only suspension of failing effect families; " +
                                    "player recreated with the reduced list, export intact",
                                meta = listOf(
                                    "code" to error.errorCodeName,
                                    "families" to families.joinToString(","),
                                    "culprit" to (
                                        com.onevideog.editor.editor.PreviewEffectFamilies
                                            .culpritFromThrowable(error)?.name ?: "unknown"
                                        ),
                                    "playheadMs" to ui.playheadMs.toString(),
                                    "clip" to DiagSanitizer.fingerprint(clip.id),
                                ),
                            )
                            return
                        }.onFailure { t ->
                            DiagnosticsLogger.e(
                                "playback", "PREVIEW_GL_SUSPEND_FAILED", previewOpId,
                                "reduced-preview player recreation threw",
                                t,
                                meta = listOf("code" to error.errorCodeName),
                            )
                        }
                    }
                }

                // v0.9.1 (BUG B): structured error → the UI maps BY CODE. The
                // GL/video-frame-processing family (7000/7001) gets its own
                // dialog with a reload action; everything else keeps the
                // generic message. v0.9.3: the auto-suspended path stays
                // DIALOG-FREE — the honest banner ("Pré-visualização sem
                // efeitos...") is the user-facing response and the player
                // keeps working; the dialog only appears when the degradation
                // itself failed (the reload action is then genuinely needed).
                viewModel.playbackError.value = PlaybackErrorInfo(
                    code = error.errorCode,
                    codeName = error.errorCodeName,
                )

                // v0.5.7 (ponto 4): recover instead of stalling. The GL
                // pipeline occasionally dies with GlException 0x3006
                // (EGL_BAD_CONTEXT) reported as
                // VIDEO_FRAME_PROCESSING_FAILED — usually when the effect
                // list / surface churned while the player was BUFFERING.
                // Recovery: re-attach the last known-good effect list,
                // re-prepare the loaded clip AT THE PLAYHEAD and leave
                // playing to the user. Bounded attempts (no error loop);
                // fresh state comes from the ViewModel, never stale captures.
                // v0.9.3: processing faults no longer reach this path until
                // the policy has already suspended them (one retry + repeat
                // rule) — the budget is reserved for the other families.
                if (!recoveryBudget.canAttempt()) {
                    DiagnosticsLogger.w(
                        "playback", "PLAYER_RECOVERY_SKIPPED", previewOpId,
                        "recovery budget exhausted for this session stretch",
                        meta = listOf("code" to error.errorCodeName),
                    )
                    return
                }
                val ui = viewModel.ui.value
                val proj = ui.project
                val clipId = loadedClipId
                if (proj == null || clipId == null) return
                val index = TimelineLogic.clipIndexAt(proj.clips, ui.playheadMs)
                val clip = proj.clips.getOrNull(index) ?: return
                if (clip.id != clipId) return
                recoveryBudget.onAttempt()
                runCatching {
                    reprepareAtPlayhead(proj.clips, clip, index, ui.playheadMs)
                }.onSuccess {
                    DiagnosticsLogger.i(
                        "playback", "PLAYER_RECOVERED", previewOpId,
                        "player re-prepared at playhead after error",
                        meta = listOf(
                            "code" to error.errorCodeName,
                            "attempt" to recoveryBudget.attempts.toString(),
                            "clip" to DiagSanitizer.fingerprint(clip.id),
                            "playheadMs" to ui.playheadMs.toString(),
                        ),
                    )
                }.onFailure { t ->
                    DiagnosticsLogger.e(
                        "playback", "PLAYER_RECOVERY_FAILED", previewOpId,
                        "recovery prepare threw",
                        t,
                        meta = listOf("code" to error.errorCodeName),
                    )
                }
            }
        }
    }
    // v0.10.1 (PARTE 2): remove-then-add is idempotent — a player recreated
    // mid-session already registered this listener (see recreate below); the
    // effect re-run can never double-register it.
    DisposableEffect(player) {
        player.removeListener(playerListener)
        player.addListener(playerListener)
        onDispose { player.removeListener(playerListener) }
    }

    // v0.10.1 (PARTE 2): THE player recreation — the recovery for a WEDGED
    // pipeline. A fresh ExoPlayer (same builder profile), the effect list
    // attached BEFORE prepare (the Media3 contract), at the SAME video
    // instant; the old instance goes through the guarded rc.2 BUG C teardown
    // sequence. Pure plumbing — the DECISION is PreviewRebuildPolicy.
    fun recreatePlayerWithEffects(
        clip: com.onevideog.editor.data.Clip,
        effects: List<androidx.media3.common.Effect>,
        playheadMs: Long,
        clipStartMs: Long,
        wasPlaying: Boolean,
        reason: String,
    ) {
        val old = player
        DiagnosticsLogger.i(
            "playback", "PREVIEW_PLAYER_RECREATED", previewOpId,
            "wedged player replaced: fresh instance, effects BEFORE prepare, same instant",
            meta = listOf(
                "reason" to reason,
                "clip" to DiagSanitizer.fingerprint(clip.id),
                "playheadMs" to playheadMs.toString(),
                "effects" to effects.size.toString(),
                "oldState" to playbackStateName(old.playbackState),
                "suspended" to suspendedFamilies.joinToString(","),
            ),
        )
        // The guarded rc.2 BUG C teardown order for the old instance.
        runCatching { old.playWhenReady = false }
        playerViewRef?.let { runCatching { it.player = null } }
        runCatching { old.clearVideoSurface() }
        runCatching { old.stop() }
        try {
            old.release()
        } catch (t: Throwable) {
            DiagnosticsLogger.e(
                "playback", "PLAYER_RELEASE", previewOpId,
                "old-player release threw during recreation (background release)",
                t,
            )
        }
        // Fresh instance, listener registered IMMEDIATELY (before the
        // recomposition rebinds the view — errors in that window are kept),
        // effects BEFORE prepare, at the same video instant.
        val fresh = buildPlayer()
        fresh.addListener(playerListener)
        player = fresh
        loadedClipId = clip.id
        fresh.setVideoEffects(effects)
        attachedEffects = effects
        lastEffects = effects
        val localMs = ProjectMath.projectToItemLocalMs(
            clip,
            (playheadMs - clipStartMs).coerceAtLeast(0),
        )
        fresh.setMediaItem(
            mediaItemFor(clip),
            PlaybackDomains.clampItemPositionMs(clip, localMs),
        )
        fresh.setPlaybackSpeed(rampAwareSpeed(clip, playheadMs, clipStartMs))
        fresh.prepare()
        fresh.playWhenReady = wasPlaying
    }
    // The forward reference the player listener uses to reach this function.
    recreateHook.value = { clip, effects, playheadMs, clipStartMs, wasPlaying, reason ->
        recreatePlayerWithEffects(clip, effects, playheadMs, clipStartMs, wasPlaying, reason)
    }

    // v0.10.1 (PARTE 2 — "Detaching surface timed out", pvw-4d8cd7f1 /
    // pvw-516f3f89): handle SECOND PLANO (background) and the return to the
    // screen. ON_STOP arrives BEFORE the system destroys the PlayerView
    // surface — pausing and unbinding the surface THERE (the rc.2 BUG C
    // teardown order) means surfaceDestroyed finds nothing to detach, so the
    // blocking detach (ExoPlayerImpl.setVideoOutputInternal, bounded by
    // detachSurfaceTimeoutMs) cannot fire as a TIMEOUT error on a pipeline
    // that is mid-processing in the background. ON_START re-binds the view.
    // Android-only (surface/thread plumbing) — NÃO TESTADO em JVM.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    DiagnosticsLogger.i(
                        "playback", "PREVIEW_BACKGROUND", previewOpId,
                        "app backgrounded: paused and unbound the video surface before " +
                            "surfaceDestroyed",
                        meta = listOf(
                            "playerState" to playbackStateName(player.playbackState),
                            "suspended" to suspendedFamilies.joinToString(","),
                        ),
                    )
                    runCatching { player.playWhenReady = false }
                    playerViewRef?.let { runCatching { it.player = null } }
                    runCatching { player.clearVideoSurface() }
                }
                Lifecycle.Event.ON_START -> {
                    DiagnosticsLogger.i(
                        "playback", "PREVIEW_FOREGROUND", previewOpId,
                        "app returned: video surface re-bound",
                    )
                    playerViewRef?.let { runCatching { it.player = player } }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // v0.9.1 (BUG B): the error dialog's "Recarregar pré-visualização"
    // action lands here. It re-prepares the player at the CURRENT playhead
    // with the last effect list and RE-ARMS the automatic recovery budget
    // (the user explicitly re-entered the loop — the editor is never dead
    // again until the project is reopened).
    LaunchedEffect(Unit) {
        viewModel.previewReloadRequests.collect {
            recoveryBudget.onManualReload()
            // v0.9.3: a manual reload is an explicit fresh start — the
            // processing-fault stretch resets with the budget.
            processingPolicy.onPipelineProven()
            // v0.10.1 (PARTE 2): a manual reload also re-arms the PREVIEW
            // effect suspension — the user explicitly re-enters the loop, so
            // the full list gets another chance.
            effectSuspension.onManualReload()
            suspendedFamilies = emptySet()
            val ui = viewModel.ui.value
            val proj = ui.project ?: return@collect
            val index = TimelineLogic.clipIndexAt(proj.clips, ui.playheadMs)
            val clip = proj.clips.getOrNull(index) ?: return@collect
            runCatching {
                player.playWhenReady = false
                // v0.9.3: skip the redundant re-attach of the SAME instance.
                val toAttach = lastEffects
                if (toAttach != null && toAttach !== attachedEffects) {
                    player.setVideoEffects(toAttach)
                    attachedEffects = toAttach
                }
                val clipStartMs = TimelineLogic.clipStartMs(proj.clips, index)
                val localMs = ProjectMath.projectToItemLocalMs(
                    clip,
                    (ui.playheadMs - clipStartMs).coerceAtLeast(0),
                )
                player.setMediaItem(
                    mediaItemFor(clip),
                    PlaybackDomains.clampItemPositionMs(clip, localMs),
                )
                player.setPlaybackSpeed(rampAwareSpeed(clip, ui.playheadMs, clipStartMs))
                player.prepare()
                loadedClipId = clip.id
            }.onSuccess {
                DiagnosticsLogger.i(
                    "playback", "PREVIEW_RELOADED", previewOpId,
                    "manual preview reload re-prepared the player at the playhead",
                    meta = listOf(
                        "playheadMs" to ui.playheadMs.toString(),
                        "clip" to DiagSanitizer.fingerprint(clip.id),
                    ),
                )
            }.onFailure { t ->
                DiagnosticsLogger.e(
                    "playback", "PREVIEW_RELOAD_FAILED", previewOpId,
                    "manual reload prepare threw",
                    t,
                )
            }
        }
    }

    // ------------------- shared effect pipeline (preview) ---------------------
    // v0.2.5 revision key: the EFFECTIVE signature for THIS clip
    // ([ClipEffectPlan.effectiveSignature]) — clip identity/trim/speed/colour
    // + aspect. Overlays are NOT an input (v0.3.1): the preview GL list has
    // no OverlayEffect — overlay pixels come from the Compose layer, which
    // re-reads project state every frame, so keyframe/transform value edits
    // can never require a GL rebuild.
    // Recomputed every recomposition (cheap; overlay counts are small) so a
    // new project snapshot with an unchanged effective config keeps the same
    // Int key and LaunchedEffect does NOT restart.
    val effectsRevision =
        ClipEffectPlan.effectiveSignature(project, currentClip, clipStart)

    // v0.5.7 (keyframe preview crash hardening — GlException 0x3006
    // EGL_BAD_CONTEXT -> PLAYER_ERROR VIDEO_FRAME_PROCESSING_FAILED):
    // revision already applied to the player. A restart with the SAME
    // revision must never re-attach/re-prepare (ponto 1: an identical list
    // is a no-op at best and an EGL hazard at worst).
    var lastAppliedRevision by remember { mutableStateOf<Int?>(null) }

    // v0.5.9 (PONTO D — user prescription): the LATEST revision the
    // composition has seen, written FIRST on every recomposition (before any
    // effect body runs). A rebuild body that wakes up for a revision that is
    // no longer the current one (e.g. its 300 ms debounce outlived a newer
    // edit wave) is IGNORED — an older effect list can never overwrite a
    // newer one. Flips are logged (PREVIEW_REBUILD_SKIPPED).
    var latestSeenRevision by remember { mutableStateOf(effectsRevision) }
    latestSeenRevision = effectsRevision

    // Effect application — MUST run before the media-load effect below so the
    // first prepare() happens with the effects already set.
    // v0.5.7 hardening of the LIVE-pipeline rebuild path (pontos 1–3):
    //  1. no-op guard — the same revision is never re-attached;
    //  2. a same-clip rebuild debounces 300 ms and PAUSES the player before
    //     the re-attach (restored afterwards) — the decoder is no longer
    //     hit mid-BUFFERING; every player call runs on the player's own
    //     application-looper thread (the build is trivial since v0.3.1 — the
    //     preview list is video-only — so it stays on that thread too);
    //  3. the debounce is a suspension point: a newer revision cancels this
    //     coroutine (LaunchedEffect key change) and applies instead — two
    //     rebuilds can never run in parallel, the last one wins.
    //  4. v0.10.1 (PARTE 2 — replaces the rc.2 READY gate): a same-clip
    //     rebuild NEVER re-attaches against a BUFFERING player. It waits a
    //     bounded [PreviewRebuildPolicy.BUFFERING_WAIT_MS]; if the player
    //     never left BUFFERING it is WEDGED — the rebuild RECREATES the
    //     player with the effects attached BEFORE prepare at the SAME video
    //     instant (PreviewRebuildPolicy.actionFor), instead of the rc.2
    //     behaviour of re-applying on the wedged player anyway. First attach /
    //     clip change stays immediate (no debounce, no gate) so the fresh
    //     list is always set BEFORE the media-load effect prepares the item
    //     (the Media3 contract). The rc.2 SURFACE GATE and FIRST-LOAD LATCH
    //     (BUG A gates) are REMOVED — no proven effect, and the root cause
    //     they aimed at was the PARTE 1 uniform NPE, now fixed at the source.
    LaunchedEffect(effectsRevision, player, state.isScrubbing) {
        val clip = currentClip ?: return@LaunchedEffect
        if (lastAppliedRevision == effectsRevision) return@LaunchedEffect
        if (effectsRevision != latestSeenRevision) {
            // v0.5.9 (PONTO D): stale rebuild — a newer revision is already
            // the current one; never attach the older effect list.
            DiagnosticsLogger.d(
                "preview", "PREVIEW_REBUILD_SKIPPED", previewOpId,
                "stale effect revision ignored (newer revision already seen)",
                meta = listOf(
                    "revision" to effectsRevision.toString(),
                    "latest" to latestSeenRevision.toString(),
                ),
            )
            return@LaunchedEffect
        }
        // v0.11.1 (BUG 5 — travagens no scrub): mid-scrub the playhead walks
        // clips freely and effectsRevision changes at EVERY boundary —
        // rebuilding the GL chain (setVideoEffects + re-prepare) per crossing
        // stalled the whole editor. While the finger owns the playhead the
        // rebuild is DEFERRED: the effect returns early and the key change on
        // isScrubbing=false (endScrub) re-runs it ONCE for the final clip —
        // the same single rebuild a tap-seek to another clip already paid.
        if (state.isScrubbing) return@LaunchedEffect
        val sameClipRebuild = loadedClipId == clip.id
        if (sameClipRebuild) {
            delay(300)
            if (!isActive) return@LaunchedEffect
            // v0.10.1 (PARTE 2): bounded wait for the BUFFERING gate — then
            // the PreviewRebuildPolicy decision: never re-apply effects on a
            // player that never became READY; recreate it instead.
            if (PreviewRebuildPolicy.actionFor(player.playbackState) ==
                PreviewRebuildPolicy.Action.RECREATE_PLAYER
            ) {
                val waitStartMs = android.os.SystemClock.elapsedRealtime()
                while (
                    PreviewRebuildPolicy.isStillWedged(player.playbackState) &&
                    android.os.SystemClock.elapsedRealtime() - waitStartMs <
                        PreviewRebuildPolicy.BUFFERING_WAIT_MS
                ) {
                    delay(50)
                    if (!isActive) return@LaunchedEffect
                }
                DiagnosticsLogger.d(
                    "preview", "PREVIEW_REBUILD_READY_GATE", previewOpId,
                    "same-clip rebuild waited for the pipeline (BUFFERING gate)",
                    meta = listOf(
                        "playerState" to playbackStateName(player.playbackState),
                        "waitedMs" to
                            (android.os.SystemClock.elapsedRealtime() - waitStartMs)
                                .toString(),
                    ),
                )
                if (PreviewRebuildPolicy.isStillWedged(player.playbackState)) {
                    // WEDGED: recreate the player — effects BEFORE prepare, at
                    // the same video instant; the same revision is APPLIED to
                    // the fresh instance (marked applied below).
                    val effects = DiagContext.withOp(previewOpId) {
                        ClipEffectsFactory.effectsFor(
                            context = context,
                            project = project,
                            clip = clip,
                            clipStartMs = clipStart,
                            forPreview = true,
                            previewSuspension = suspendedFamilies,
                        )
                    }
                    val wasPlaying = player.playWhenReady
                    recreatePlayerWithEffects(
                        clip, effects,
                        state.playheadMs, clipStart, wasPlaying,
                        "buffering-wedged-rebuild",
                    )
                    lastAppliedRevision = effectsRevision
                    return@LaunchedEffect
                }
            }
        }
        val effects = DiagContext.withOp(previewOpId) {
            ClipEffectsFactory.effectsFor(
                context = context,
                project = project,
                clip = clip,
                clipStartMs = clipStart,
                forPreview = true,
                // v0.10.1 (PARTE 2): the preview-only suspension set — empty
                // on a healthy session (the full list), families dropped only
                // after a repeated processing failure named them.
                previewSuspension = suspendedFamilies,
            )
        }
        val wasPlaying = player.playWhenReady
        if (sameClipRebuild) {
            // Pause BEFORE touching the effect list: re-attach + re-prepare
            // happen against a quiesced pipeline.
            player.playWhenReady = false
        }
        player.setVideoEffects(effects)
        attachedEffects = effects
        // v0.5.7 (ponto 4): keep the list for the error-recovery re-attach.
        lastEffects = effects
        DiagnosticsLogger.i(
            "preview", "PREVIEW_REBUILD", previewOpId,
            "preview effect list rebuilt and attached",
            meta = listOf(
                "clip" to DiagSanitizer.fingerprint(clip.id),
                "overlays" to project.overlays.size.toString(),
                "revision" to effectsRevision.toString(),
                "debounced" to sameClipRebuild.toString(),
                "thread" to Thread.currentThread().name,
            ),
        )
        if (sameClipRebuild) {
            // Same clip: force a new input stream so the pending list applies
            // immediately, at the current position; restore the play state
            // the pause suspended.
            val pos = runCatching { player.currentPosition }.getOrDefault(0L).coerceAtLeast(0)
            player.setMediaItem(mediaItemFor(clip), pos)
            // v0.7.0 (K4): the segment speed at the position the playhead maps
            // to (ramp-aware; exactly clip.speed without ramps).
            val projectLocal = ProjectMath.itemLocalToProjectMs(clip, pos)
            player.setPlaybackSpeed(
                SpeedRampPlanner.speedAtProjectLocalMs(clip, projectLocal),
            )
            player.prepare()
            player.playWhenReady = wasPlaying
        }
        lastAppliedRevision = effectsRevision
    }

    LaunchedEffect(
        currentClip?.id,
        viewModel.seekToken.collectAsState().value,
        player,
        // v0.11.1 (BUG 5 — travagens no scrub): the playhead crossing a clip
        // boundary mid-scrub changed currentClip?.id and this effect tore the
        // decoder down (setMediaItem + prepare) per crossing. Keyed on
        // isScrubbing too, it now returns early while the finger owns the
        // playhead; endScrub() bumps the seek token and THIS effect runs
        // ONCE for the final clip (loaded at its position, like any seek).
        state.isScrubbing,
    ) {
        if (currentClip == null) {
            player.stop()
            loadedClipId = null
            return@LaunchedEffect
        }
        if (state.isScrubbing) return@LaunchedEffect
        // Stage K evidence (cold: once per seek/clip change): which overlays
        // are active at the playhead this seek lands on.
        DiagnosticsLogger.d(
            "preview", "ACTIVATION", previewOpId,
            "seek applied",
            meta = listOf(
                "playheadMs" to state.playheadMs.toString(),
                "activeOverlays" to project.overlays
                    .count { state.playheadMs >= it.startMs && state.playheadMs < it.endMs }
                    .toString(),
                "clip" to DiagSanitizer.fingerprint(currentClip.id),
            ),
        )
        // Item position is 0-based within the clip window (Media3 resets
        // timestamps at the clipping start), scaled by playback speed.
        val localMs = ProjectMath.projectToItemLocalMs(
            currentClip,
            (state.playheadMs - clipStart).coerceAtLeast(0),
        )
        if (loadedClipId == currentClip.id) {
            // Same clip: a seek is enough — never tear the decoder down.
            // v0.7.0 (K4): ramp-aware playback speed (the segment the playhead
            // lands in; exactly clip.speed without ramps).
            player.setPlaybackSpeed(
                rampAwareSpeed(currentClip, state.playheadMs, clipStart),
            )
            player.seekTo(PlaybackDomains.clampItemPositionMs(currentClip, localMs))
            player.playWhenReady = state.isPlaying
        } else {
            // v0.10.1 (PARTE 2): the rc.2 FIRST-LOAD LATCH (5 s wait for the
            // gated attach) is REMOVED — no proven effect, and the surface
            // gate it compensated for is gone too. The attach-before-prepare
            // ordering now holds by construction: the attach effect above is
            // declared FIRST and its first-load path has no suspension point
            // (no debounce, no gate), so it completes synchronously before
            // this effect's coroutine starts (single-threaded applier).
            player.setMediaItem(
                mediaItemFor(currentClip),
                PlaybackDomains.clampItemPositionMs(currentClip, localMs),
            )
            player.setPlaybackSpeed(
                rampAwareSpeed(currentClip, state.playheadMs, clipStart),
            )
            player.prepare()
            player.playWhenReady = state.isPlaying
            loadedClipId = currentClip.id
        }
    }

    // Play/Pause MUST reach the player even when nothing else changed —
    // this dedicated effect is the actual button → player wiring.
    // v0.3.0 replay-after-end fix: ExoPlayer with REPEAT_MODE_OFF stays in
    // STATE_ENDED when playWhenReady is set on an ended player — pressing
    // play after playback finished silently did NOTHING (device-reported
    // "bug ao reproduzir"). A play request on an ENDED player restarts the
    // item from position 0.
    LaunchedEffect(state.isPlaying, player) {
        if (state.isPlaying && player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
        }
        player.playWhenReady = state.isPlaying
    }

    // Frame-driven playhead updates while playing (smooth keyframe animation,
    // throttled to ~30fps to stay light on 4 GB devices). Guards:
    // - `state.isScrubbing`: the finger owns the playhead;
    // - `!player.isPlaying`: seeking/buffering/ended — publishing the stale
    //   player position here is exactly the "scrub reverts" bug;
    // - v0.2.4 [PlayheadGate]: even when the player reports playing, a pending
    //   async seek leaves currentPosition at the OLD position (device evidence:
    //   scrub ended at 120 ms, playhead snapped back to ~10163 ms). Publishing
    //   is skipped while the mapped position is far from the authoritative
    //   playhead — it resumes once the seek lands.
    LaunchedEffect(state.isPlaying, loadedClipId, player) {
        var lastPublish = 0L
        while (isActive && state.isPlaying) {
            val now = withFrameNanos { it }
            if (state.isScrubbing) continue
            val clip = currentClip ?: break
            if (!player.isPlaying) continue
            val pos = player.currentPosition
            val projectPos = clipStart + ProjectMath.itemLocalToProjectMs(clip, pos)
            if (!PlayheadGate.shouldPublish(state.playheadMs, projectPos)) continue
            // v0.7.0 (K4): follow the ramp across segment boundaries —
            // playbackSpeed is a LIVE player parameter (no decoder rebuild,
            // no effect re-attach); the speed INSIDE a segment stays constant
            // (jumps between segments — documented in PREVIEW_EXPORT_PARITY).
            val segSpeed = SpeedRampPlanner.speedAtProjectLocalMs(clip, projectPos - clipStart)
            if (kotlin.math.abs(player.playbackParameters.speed - segSpeed) > 0.01f) {
                runCatching { player.setPlaybackSpeed(segSpeed) }
            }
            // v0.11.1 (BUG 8 — «vídeo parece encurtado ao editar»): the
            // player walks the SOURCE window (Media3 clipping + speed as a
            // playback parameter), whatever the speed — so the end-of-clip
            // threshold is [PlaybackDomains.clipEndPlayerMs]. The previous
            // non-ramped branch compared against the OUTPUT duration
            // (effectiveDurationMs): at 2x the clip advanced at HALF its
            // content (early jump — "shortened"); at 0.5x the threshold sat
            // beyond the item, STATE_ENDED won and playback STOPPED
            // mid-project. Timeline, preview and export now agree: the
            // timeline/export sum the output footprints, the preview plays
            // every clip for its whole source window.
            val endPos = PlaybackDomains.clipEndPlayerMs(clip)
            if (pos >= endPos - 40) {
                if (clipIndex < project.clips.lastIndex) {
                    viewModel.seekTo(clipStart + endPos)
                } else {
                    viewModel.setPlaying(false)
                    // v0.12.1 (RONDA 4, PONTO 5 — «preview preto no fim do
                    // vídeo»): park a HAIR BEFORE the end (PlaybackEndPolicy)
                    // — the exact terminal position has no decodable frame on
                    // several decoder/surface combos and the stage went BLACK
                    // (the black stage + the overlay draw-gate hiding on a
                    // non-rendering player). The paused preview keeps the
                    // final real frame; the replay-from-0 on PLAY is the
                    // untouched v0.3.0 path.
                    viewModel.seekTo(
                        com.onevideog.editor.editor.PlaybackEndPolicy
                            .parkPositionMs(durationMs),
                    )
                }
                break
            } else if (now - lastPublish >= 33_000_000L) {
                lastPublish = now
                viewModel.setPlayhead(
                    clipStart + ProjectMath.itemLocalToProjectMs(clip, pos),
                )
            }
        }
    }

    // ------------------------ audio preview sync (main) -----------------------
    val audioClips = project.audioClips
    val videoDurationMs = ProjectMath.videoDurationMs(project.clips)
    // v0.9.4 (BUG 2): the loop RESTARTS on every seek token / audio clip /
    // video duration change — the restart's first sync() call IS the
    // immediate post-commit sync (no wait for the 100 ms tick). The keys
    // cover every commit family: seeks + scrub end (seekToken), audio
    // trim/move (audioClips), video trim (videoDurationMs — the audio must
    // re-clamp to the new video end immediately, the v0.2.5 contract).
    // v0.10.0 (BUG B — owner reproduction: play with an audio track ->
    // apply Desfoque/curvas/câmara -> video BUFFERING with the target
    // frozen -> 12 audio re-seeks / 4 s, targetMs=2403 fixed): the sync now
    // carries the video-READY gate — while the video pipeline is rebuilding
    // the audio HOLDS (paused, no re-seeks, no AUDIO_SYNC spam) and resumes
    // synchronized on the first READY decision (AudioPreviewSync.decide,
    // pure + injected clock, RED->GREEN in AudioPreviewSyncRebuildGateTest).
    // Clip-less projects have no video player to wait for — always ready.
    LaunchedEffect(
        state.isPlaying,
        audioClips,
        videoDurationMs,
        viewModel.seekToken.collectAsState().value,
    ) {
        while (isActive) {
            val videoReady =
                project.clips.isEmpty() || playerState == Player.STATE_READY
            audioController.sync(
                audioClips, state.playheadMs, state.isPlaying, videoDurationMs,
                videoReady = videoReady,
            )
            delay(100)
        }
    }

    // -------------------- clip-less playback (v0.3.0) -------------------------
    // Audio/overlay-only projects have no video publisher: without this
    // driver the playhead froze at 0 while audio played, and the audio
    // scheduler then drift-seeked the clip back every ~300 ms (stutter).
    // With clips present the frame publisher below owns the playhead and
    // this loop is idle, so the two can never fight each other.
    // NOTE: the state is re-read from the ViewModel every frame — the
    // composition-captured `state` object is stale inside a long loop.
    if (project.clips.isEmpty()) {
        LaunchedEffect(state.isPlaying, durationMs) {
            if (!state.isPlaying || durationMs <= 0L) return@LaunchedEffect
            // v0.5.2 replay-after-end (same rule as the video path's v0.3.0
            // fix): a play request while parked AT the end must restart from
            // 0 — otherwise the clock's very next frame sees
            // next >= durationMs and stops again, so play appears dead.
            if (viewModel.ui.value.playheadMs >= durationMs) {
                viewModel.setPlayhead(0)
            }
            var lastFrame = 0L
            while (isActive) {
                val now = withFrameNanos { it }
                val current = viewModel.ui.value
                if (!current.isPlaying || current.isScrubbing) break
                if (lastFrame != 0L) {
                    val next = current.playheadMs + (now - lastFrame) / 1_000_000L
                    if (next >= durationMs) {
                        viewModel.setPlaying(false)
                        // v0.12.1 (PONTO 5): same end-park rule as the video
                        // publisher — never the exact terminal position.
                        viewModel.seekTo(
                            com.onevideog.editor.editor.PlaybackEndPolicy
                                .parkPositionMs(durationMs),
                        )
                        break
                    }
                    viewModel.setPlayhead(next)
                }
                lastFrame = now
            }
        }
    }

    // ------------------------------ viewport ----------------------------------
    // v0.5.9 (PONTO C — user prescription): do NOT draw overlays while the
    // video is not actually being rendered — video=none (no decoder geometry
    // AND no clip probe dims), the player BUFFERING (the frame on screen is
    // stale), or the player IDLE (v0.9.1 BUG C: no real frame AT ALL — the
    // device report showed the gate resuming on the DEAD player after the
    // blur crash, drawing ghost overlays over an IDLE player). Projects
    // WITHOUT clips keep drawing ALWAYS (the clip-less clock drives the
    // playhead; no video player is involved). The pure decision lives in
    // [OverlayDrawGate] (JVM-tested); the gate flips are logged as
    // OVERLAY_GATE so the device report can distinguish "hidden by the
    // gate" from "missing".
    val overlaysDrawn = OverlayDrawGate.shouldDraw(
        hasClips = project.clips.isNotEmpty(),
        hasVideoGeometry = effectiveVideoSize.width > 0,
        playerState = playerState,
    )
    var lastGateLogged by remember { mutableStateOf(overlaysDrawn) }
    LaunchedEffect(overlaysDrawn) {
        if (overlaysDrawn != lastGateLogged) {
            lastGateLogged = overlaysDrawn
            val videoSourceName =
                if (videoSize.width > 0 && videoSize.height > 0) "decoder"
                else if (clipVideoSize.width > 0) "clip" else "none"
            DiagnosticsLogger.i(
                "preview", "OVERLAY_GATE", previewOpId,
                if (overlaysDrawn) "overlay drawing resumed"
                else "overlay drawing suspended (video=none/BUFFERING/IDLE)",
                meta = listOf(
                    "drawing" to overlaysDrawn.toString(),
                    "videoSource" to videoSourceName,
                    "playerState" to playbackStateName(playerState),
                    "clips" to project.clips.size.toString(),
                ),
            )
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val containerW = with(density) { maxWidth.toPx() }
        val containerH = with(density) { maxHeight.toPx() }
        val fitted = OverlayLayout.fitRect(containerW, containerH, contentAspect)
        val fittedW = with(density) { fitted.width.toDp() }
        val fittedH = with(density) { fitted.height.toDp() }

        Box(
            modifier = Modifier
                .width(fittedW)
                .height(fittedH),
        ) {
            AndroidView(
                factory = { ctx ->
                    (android.view.LayoutInflater.from(ctx)
                        .inflate(R.layout.view_player, null, false) as
                        androidx.media3.ui.PlayerView).apply {
                        // v0.2.5: surface target dimensions (the view that
                        // hosts the video surface) tracked for the geometry
                        // evidence event.
                        addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                            surfaceSize = v.width to v.height
                        }
                        // v0.10.1 (PARTE 2): the lifecycle/background observer
                        // and the player recreation both reach the view through
                        // this reference.
                        playerViewRef = this
                    }
                },
                update = { view ->
                    view.player = player
                },
                // v0.10.0 (BUG C — op=pvw-4d8cd7f1): unbind the PlayerView
                // from the player when the composition leaves — the surface
                // stops being owned BEFORE the navigation destroys the view,
                // complementing the player-side clearVideoSurface() in the
                // dispose sequence above.
                onRelease = { view ->
                    runCatching { view.player = null }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        // v0.12.2 (RONDA 5, PONTO 2 — «nada sobre a barra superior»; «desenho
        // e toque iguais»): the fitted video rect's top-left corner inside the
        // STAGE (BoxWithConstraints, contentAlignment = Center). The overlay
        // layer is now the stage-sized sibling below: its gesture surface and
        // its chrome canvas are the whole stage, CLIPPED to it — a handle of a
        // layer near the top edge is drawn (and touched) in the letterbox,
        // never over the top bar. The overlay CONTENT keeps the fitted rect
        // (clipped to it — the export parity contract is unchanged).
        val contentOrigin = androidx.compose.ui.geometry.Offset(
            (containerW - fitted.width) / 2f,
            (containerH - fitted.height) / 2f,
        )

        var gestureState by remember {
            mutableStateOf<Pair<String, OverlayTransform>?>(null)
        }
        // v0.2.5: one bounded evidence event whenever ANY of the three
        // dimension sources changes (deduped by the tracker — layout
        // passes fire far more often than the geometry actually moves).
        LaunchedEffect(effectiveVideoSize, surfaceSize, containerW, containerH, fitted.width, fitted.height, contentAspect) {
            if (geometryTracker.shouldLog(
                    ViewportGeometryTracker.Geometry(
                        videoW = effectiveVideoSize.width,
                        videoH = effectiveVideoSize.height,
                        surfaceW = surfaceSize.first,
                        surfaceH = surfaceSize.second,
                        viewportW = fitted.width.toInt(),
                        viewportH = fitted.height.toInt(),
                        contentAspect = contentAspect,
                    ),
                )
            ) {
                // v0.5.7 (ponto 5): videoSource names the geometry origin —
                // "decoder" (onVideoSizeChanged fired) or "clip" (the
                // clip's persisted probe dims) — so the next device report
                // can never misread video=none as a lost video track.
                val videoSource =
                    if (videoSize.width > 0 && videoSize.height > 0) "decoder"
                    else if (clipVideoSize.width > 0) "clip" else "none"
                DiagnosticsLogger.i(
                    "preview", "VIEWPORT_GEOMETRY", previewOpId,
                    "video vs surface vs viewport dimensions",
                    meta = listOf(
                        "videoW" to effectiveVideoSize.width.toString(),
                        "videoH" to effectiveVideoSize.height.toString(),
                        "videoSource" to videoSource,
                        // v0.5.5 (docs/AUDIT_v0.5.4_report_followup.md §5):
                        // the 2026-10-21 report had videoW=0 in EVERY
                        // geometry event, even for projects with clips,
                        // and no PREVIEW_RENDER with w>0 — the decoder
                        // never reported a size. playerState at log time
                        // distinguishes "player not prepared yet" from
                        // "prepared but the size callback never fired".
                        "playerState" to playbackStateName(player.playbackState),
                        "surfaceW" to surfaceSize.first.toString(),
                        "surfaceH" to surfaceSize.second.toString(),
                        "viewportW" to fitted.width.toInt().toString(),
                        "viewportH" to fitted.height.toInt().toString(),
                        "contentAspect" to contentAspect.toString(),
                        "containerW" to containerW.toInt().toString(),
                        "containerH" to containerH.toInt().toString(),
                    ),
                )
            }
        }

        // v0.5.0 (G4): ONE expansion for the preview render list — text
        // overlays with an entrance animation render as word/letter
        // segments; everything else passes through unchanged. The build
        // is memoised per project revision (overlay edits never touch
        // the decoder — effectiveSignature excludes overlays, v0.3.1).
        // PR#34 (ponto 5): the EYE now also hides the layer from the
        // PREVIEW — the hidden TEXT/IMAGE tracks' overlays (and their
        // segments) are filtered OUT of the render list. The EXPORT
        // keeps the FULL list (the layer is in the project — unchanged
        // without warning; the export screen warns, see below).
        val hiddenTracks = state.hiddenTracks
        val expanded = remember(project, hiddenTracks) {
            val full = com.onevideog.editor.editor.ExpandedOverlays.build(project)
            val hideText = com.onevideog.editor.ui.editor.TRACK_TEXT in hiddenTracks
            val hideImage = com.onevideog.editor.ui.editor.TRACK_IMAGE in hiddenTracks
            if (!hideText && !hideImage) {
                full
            } else {
                // Render list: hidden kinds drop (segments with them).
                val overlays = full.overlays.filter { ov ->
                    when (ov.kind) {
                        com.onevideog.editor.data.OverlayKind.TEXT -> !hideText
                        com.onevideog.editor.data.OverlayKind.IMAGE -> !hideImage
                    }
                }
                // Segment plans/parent links of hidden parents drop too.
                val keptParents = project.overlays.filter { ov ->
                    when (ov.kind) {
                        com.onevideog.editor.data.OverlayKind.TEXT -> !hideText
                        com.onevideog.editor.data.OverlayKind.IMAGE -> !hideImage
                    }
                }.map { it.id }.toSet()
                val plans = full.segmentPlans.filterKeys { segId ->
                    val parentId = com.onevideog.editor.editor.ExpandedOverlays
                        .parentIdOf(segId) ?: segId
                    parentId in keptParents
                }
                val parentOf = full.parentOfSegment.filterValues { it in keptParents }
                full.copy(overlays = overlays, segmentPlans = plans, parentOfSegment = parentOf)
            }
        }

        OverlayLayer(
            overlays = expanded.overlays,
            playheadMs = { state.playheadMs },
            contentAspect = { contentAspect },
            contentWidthPx = { fitted.width },
            contentHeightPx = { fitted.height },
            selectedOverlayId = { state.selectedOverlayId },
            gestureOverride = { gestureState },
            parents = { project.overlays },
            // v0.5.9: the SAME layout function as the export composite —
            // segments are placed per frame through
            // AnimatedTextLayout.segmentPlacement (project-frame reference).
            segmentPlans = { expanded.segmentPlans },
            // v0.9.0 (L2): the project camera — the SAME pure CameraMath
            // the export consumes (overlays ride the video plane per depth).
            camera = { project.camera },
            // v0.5.9 (PONTO C): overlays are not drawn while the video is
            // video=none/BUFFERING/IDLE (see the gate above).
            drawOverlays = { overlaysDrawn },
            // v0.12.2 (PONTO 2): the layer is the STAGE; the content
            // box sits at the fitted rect's origin (see contentOrigin).
            contentOrigin = { contentOrigin },
            opId = previewOpId,
            onTap = { overlay ->
                // Clear any stale gesture override (a tap ends the
                // gesture without committing a transform). The overlay
                // here is already the gesture/selection TARGET (the
                // parent for animated text segments).
                gestureState = null
                if (overlay == null) {
                    // v0.5.1: unified exclusive selection (tap on empty
                    // stage clears every kind).
                    viewModel.clearSelection()
                } else {
                    viewModel.selectTimelineClip(
                        if (overlay.isText) {
                            com.onevideog.editor.editor.ClipKind.TEXT
                        } else {
                            com.onevideog.editor.editor.ClipKind.IMAGE
                        },
                        overlay.id,
                    )
                }
            },
            onGesture = { overlay, transform ->
                gestureState = overlay.id to transform
            },
            onGestureEnd = { overlay, transform ->
                gestureState = null
                DiagnosticsLogger.d(
                    "timeline", "OVERLAY_TRANSFORM", previewOpId,
                    "overlay transform committed",
                    meta = listOf(
                        "ovId" to DiagSanitizer.fingerprint(overlay.id),
                        "x" to transform.x.toString(),
                        "y" to transform.y.toString(),
                        "scale" to transform.scale.toString(),
                        "rotDeg" to transform.rotationDeg.toString(),
                        "opacity" to transform.opacity.toString(),
                    ),
                )
                // v0.5.0 (F1): auto-key commit — with keyframes the
                // gesture lands on the keyframe at the playhead (or
                // creates one); without, it writes the base transform
                // exactly as v0.4.0. ONE undo step per gesture.
                viewModel.applyTransformEdit(overlay.id) {
                    transform.withClampedValues()
                }
            },
            onDelete = { overlay ->
                // v0.5.1: unified selection — deleting deselects every kind.
                viewModel.clearSelection()
                viewModel.removeOverlay(overlay.id)
            },
        )

        // v0.10.1 (PARTE 2): the honest banner over the reduced preview —
        // NAMES the suspended families (one preview-only drop, project and
        // export intact — the parity contract documented in
        // PREVIEW_EXPORT_PARITY.md).
        if (suspendedFamilies.isNotEmpty()) {
            // stringResource must resolve in composable context — the map
            // below is built HERE, not inside the joinToString lambda.
            val familyLabels = mapOf(
                PreviewEffectFamily.BLUR to stringResource(R.string.effect_family_blur),
                PreviewEffectFamily.VIGNETTE to stringResource(R.string.effect_family_vignette),
                PreviewEffectFamily.SHARPEN to stringResource(R.string.effect_family_sharpen),
                PreviewEffectFamily.CURVES to stringResource(R.string.effect_family_curves),
                PreviewEffectFamily.COLOR to stringResource(R.string.effect_family_color),
                PreviewEffectFamily.TRANSITION to stringResource(R.string.effect_family_transition),
                PreviewEffectFamily.CAMERA to stringResource(R.string.effect_family_camera),
            )
            val names = suspendedFamilies.joinToString(" · ") { family ->
                familyLabels.getValue(family)
            }
            Text(
                text = stringResource(R.string.preview_effects_suspended, names),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}
