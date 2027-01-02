package com.onevideog.editor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.onevideog.editor.R
import com.onevideog.editor.ui.common.OvgAlertDialog
import com.onevideog.editor.ui.theme.PosterButton
import com.onevideog.editor.ui.theme.LocalPosterVignette
import com.onevideog.editor.ui.theme.PosterSecondaryButton
import com.onevideog.editor.ui.theme.clickableNoRipple
import com.onevideog.editor.ui.theme.flameGlass
import com.onevideog.editor.editor.EditorViewModel
import com.onevideog.editor.editor.PlaybackErrorPolicy
import com.onevideog.editor.ui.home.formatDuration

/**
 * Editing screen: composition preview ([PreviewStage]), multi-track timeline
 * ([TimelineStrip]) and contextual tool sheets. Designed for one-handed
 * portrait use on phones with 4 GB RAM.
 *
 * v0.5.1 (empty project): the preview is ALWAYS composed — a project
 * without base video renders the black stage with its text/image overlays
 * and plays its audio tracks. Only a completely empty project shows the
 * hint, drawn OVER the black stage (never replacing it), and every clip
 * type is immediately addable (the duration floor is 5 s).
 */
@Composable
fun EditorScreen(
    projectId: String,
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onExport: (String) -> Unit,
) {
    val state by viewModel.ui.collectAsState()
    val context = LocalContext.current
    var activeTool by remember { mutableStateOf<Tool?>(null) }
    // v0.12.2 (RONDA 5, PONTO 9): when the current sheet was requested —
    // every sheet open goes through [openTool] (SHEET_OPEN measures it).
    var toolRequestedAt by remember { mutableStateOf(0L) }
    fun openTool(tool: Tool) {
        if (activeTool == null) toolRequestedAt = android.os.SystemClock.elapsedRealtime()
        activeTool = tool
    }
    // v0.11.0 (cartaz): a categoria aberta na barra de ferramentas
    // (Editar / Media / Áudio / Texto / Efeitos / Ajustar).
    var activeCategory by remember { mutableStateOf<ToolCategory?>(null) }
    // v0.6.0 (H5): the transition sheet is opened from the timeline badge
    // between two adjacent video clips (pair of clip ids).
    var transitionPair by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(projectId) { viewModel.open(projectId) }

    val project = state.project

    // v0.5.2: leaving the editor — through the top-bar back arrow OR the
    // system back gesture — flushes the pending save and auto-deletes the
    // project when it is completely empty (0 clips, 0 overlays, 0 audios).
    // Navigating to the EXPORT screen is not an exit: that project is kept.
    BackHandler(enabled = project != null) {
        viewModel.exitAndCleanup(onBack)
    }

    // v0.12.1 (RONDA 4, PONTO 6 — «gravar ao sair para segundo plano»):
    // ON_STOP saves IMMEDIATELY. The debounced 500 ms autosave may still be
    // PENDING (the last edit's delay didn't elapse) — process death in the
    // background would lose it. This observer watches the ACTIVITY
    // lifecycle (not the composition), so it fires only when the app really
    // goes to the background — never on in-app navigation (the NavHost
    // leaves the screen composed-free while the activity stays RESUMED).
    // The save is the crash-hardened [EditorViewModel.saveNow] (failure
    // logged, the editor stays alive) and every save keeps the PREVIOUS
    // generation as project.bak ([ProjectRepository]).
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                viewModel.saveNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val name = queryDisplayName(context, uri) ?: "video"
            viewModel.importVideo(uri, name)
        }
    }
    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val name = queryDisplayName(context, uri) ?: "audio"
            viewModel.addAudioClip(uri, name)
        }
    }

    // Import error snackbar mapping
    val importError by viewModel.importError.collectAsState()
    var errorText by remember { mutableStateOf<String?>(null) }
    // v0.9.1 (BUG B): the effect-processing failure dialog (own message +
    // "Recarregar pré-visualização" action — see PlaybackErrorPolicy).
    var showEffectProcessingError by remember { mutableStateOf(false) }
    LaunchedEffect(importError) {
        importError?.let {
            errorText = when (it) {
                com.onevideog.editor.editor.MediaImporter.ImportException.Kind.UNSUPPORTED ->
                    context.getString(R.string.error_unsupported_file)
                com.onevideog.editor.editor.MediaImporter.ImportException.Kind.NO_VIDEO ->
                    context.getString(R.string.error_no_video)
                com.onevideog.editor.editor.MediaImporter.ImportException.Kind.IMAGE_UNREADABLE ->
                    context.getString(R.string.error_image_unreadable)
                else -> context.getString(R.string.error_file_unreadable)
            }
            viewModel.consumeImportError()
        }
    }
    LaunchedEffect(state.loadError) {
        if (state.loadError) errorText = context.getString(R.string.error_project_load)
    }
    val audioPreviewError by viewModel.audioPreviewError.collectAsState()
    LaunchedEffect(audioPreviewError) {
        if (audioPreviewError != null) {
            errorText = context.getString(R.string.error_audio_preview)
            viewModel.consumeAudioPreviewError()
        }
    }
    val playbackError by viewModel.playbackError.collectAsState()
    LaunchedEffect(playbackError) {
        playbackError?.let {
            // v0.9.1 (BUG B): map BY ERROR CODE. The GL/video-frame-processing
            // family gets its own dialog with the "Recarregar pré-visualização"
            // action; every other code keeps the generic playback message.
            if (PlaybackErrorPolicy.classify(it) ==
                PlaybackErrorPolicy.Kind.EFFECT_PROCESSING
            ) {
                showEffectProcessingError = true
            } else {
                errorText = context.getString(R.string.error_playback)
            }
            viewModel.consumePlaybackError()
        }
    }
    val editError by viewModel.editError.collectAsState()
    LaunchedEffect(editError) {
        editError?.let {
            errorText = when (it) {
                EditorViewModel.EditError.NO_CLIP -> context.getString(R.string.split_no_clip)
                EditorViewModel.EditError.SPLIT_TOO_SHORT ->
                    context.getString(R.string.split_too_short)
            }
            viewModel.consumeEditError()
        }
    }

    // v0.5.4 (docs/AUDIT_v0.5.3_problems.md §1): the fixed chrome below the
    // stage (top bar + transform panel + transport + 220 dp timeline + tool
    // row ≈ 474 dp collapsed) can exceed the window height — landscape, and
    // portrait with the transform panel expanded — starving the weight(1f)
    // stage down to a 53×30 px sliver (the reported surface change) and
    // corrupting overlay gestures. Two guards:
    //  - compact windows (< 660 dp tall, e.g. landscape) render the editor
    //    in a vertically scrollable column with a fixed 200 dp stage — every
    //    control stays reachable and the preview keeps a usable size;
    //  - normal portrait keeps the exact v0.5.3 flex layout with a 140 dp
    //    hard floor so the preview can never collapse again.
    // v0.5.5: the second guard's floor was a no-op (weight measured the stage
    // with min=max=leftover, so heightIn could not lift it — the 53×30 sliver
    // recurred at 16:00:17 on v0.5.4). The flex branch now caps the chrome
    // below the stage (see the Ponto 2 comment at the cap); the floor holds
    // by construction. The v0.5.4 gesture hard-stop stays as defence-in-depth.
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compactWindow = maxHeight < 660.dp
        // Captured for the flex-branch chrome cap: BoxWithConstraintsScope
        // members are not readable through the outer Column's implicit
        // receiver (compiler: "cannot be called in this context").
        val windowMaxHeight = maxHeight

    Column(
        modifier = Modifier
            .fillMaxSize()
            // v0.11.0 (cartaz): editor escuro — radial #1D1B1A → #050505.
            .background(LocalPosterVignette.current),
    ) {
        EditorTopBar(
            canUndo = state.canUndo,
            canRedo = state.canRedo,
            onUndo = { viewModel.undo() },
            onRedo = { viewModel.redo() },
            onBack = {
                // v0.5.2: save + auto-delete-if-empty, then navigate.
                viewModel.exitAndCleanup(onBack)
            },
            onExport = { viewModel.saveNow { onExport(projectId) } },
        )

        if (project == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (!state.loadError) {
                    Text(stringResource(R.string.export_preparing))
                } else {
                    Text(stringResource(R.string.error_project_load))
                }
            }
            return@Column
        }

        // The stage + everything below it. ONE definition of each child so
        // the compact and flex branches can never drift.
        val stageContent: @Composable () -> Unit = {
            // v0.5.1: the preview stage (black background + overlay layer +
            // audio preview) exists for EVERY project — empty ones included.
            // v0.12.2 (RONDA 5, PONTO 3 — «painel da camada fora do
            // preview»): the stage box holds ONLY the preview. The layer
            // panel used to OVERLAY its bottom edge (v0.12.1, so a
            // selection could not shrink the preview); it now lives in the
            // chrome BELOW the stage (see chromeBelow) — the preview is
            // never covered, and the chrome cap (EditorLayout) keeps the
            // stage at 40% of the window no matter what the chrome holds.
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            PreviewStage(viewModel = viewModel)
            if (project.clips.isEmpty() && project.overlays.isEmpty() && project.audioClips.isEmpty()) {
                // Hint only — drawn over the black stage, not replacing it.
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(R.string.editor_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.editor_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            }
        }
        val chromeBelow: @Composable () -> Unit = {
            // v0.12.2 (PONTO 3): the contextual layer panel — OUTSIDE the
            // preview, between the stage and the transport bar. It only
            // appears with a selection; the chrome column below is capped
            // (EditorLayout.chromeMaxHeightDp) and scrolls, so the stage
            // keeps its 40% even with the panel expanded.
            TransformQuickPanel(
                viewModel = viewModel,
                onOpenEditor = { openTool(it) },
            )

            // Transport bar: play/pause + seek + project time, BELOW the canvas.
            // The preview area stays free for selecting/manipulating overlays.
            TransportBar(viewModel = viewModel)

            TimelineStrip(
                viewModel = viewModel,
                onAddAudio = { audioLauncher.launch(arrayOf("audio/*")) },
                onOpenTool = { openTool(it) },
                onOpenTransition = { pair -> transitionPair = pair },
            )

            // v0.12.2 (PONTO 3): ONE scrollable line instead of the 3×2 grid.
            CategoryBarRow(
                onImport = {
                    importLauncher.launch(arrayOf("video/*"))
                },
                onCategory = { activeCategory = it },
                onTool = { openTool(it) },
            )
        }

        if (compactWindow) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    stageContent()
                }
                chromeBelow()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(min = 140.dp),
                contentAlignment = Alignment.Center,
            ) {
                stageContent()
            }
            // v0.5.5 (docs/AUDIT_v0.5.4_report_followup.md §2): the v0.5.4
            // `heightIn(min = 140.dp)` above is a NO-OP exactly when it
            // matters — `weight(1f)` measures this Box with min = max = the
            // leftover space, so the heightIn min is coerced INTO
            // [leftover, leftover] and can never lift it (device evidence
            // 2026-10-21 16:00:17: containerH=30 px with the floor in the
            // build). Instead of fighting the weight, the chrome below is
            // CAPPED so the weighted stage always receives at least the
            // floor: non-weighted children are measured first, so the stage
            // gets `maxHeight - topBar - cap >= 140 dp` by construction. When
            // the chrome content (expanded quick panel + timeline + tool row)
            // exceeds the cap it scrolls internally — the same pattern the
            // compact branch already ships. Normal portrait (chrome ~ 420 dp
            // < cap ~ 590 dp) is layout-identical to v0.5.4.
            // v0.12.2 (RONDA 5, PONTO 3 — «preview grande, pelo menos 40% da
            // altura em retrato»): the cap is now the 40% rule itself
            // ([EditorLayout.chromeMaxHeightDp] — window × 60% minus the top
            // bar), was `window − 212 dp` (a 140 dp floor). With the compact
            // chrome of this round (one-line tools, compact timeline, the
            // layer panel inside the cap) the stage keeps ≥ 40% of the
            // window on every portrait phone — proven by EditorLayoutTest.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = com.onevideog.editor.editor.EditorLayout
                        .chromeMaxHeightDp(windowMaxHeight.value).dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                chromeBelow()
            }
        }
    }
    }

    activeTool?.let { tool ->
        ToolSheet(
            tool = tool,
            viewModel = viewModel,
            onDismiss = { activeTool = null },
            onOpenTool = { openTool(it) },
            requestedAtMs = toolRequestedAt,
        )
    }

    // v0.11.0 (cartaz): folha da categoria — lista as funções REAIS dessa
    // categoria, cada uma abre a folha da ferramenta existente.
    activeCategory?.let { category ->
        CategorySheet(
            category = category,
            onDismiss = { activeCategory = null },
            onTool = {
                activeCategory = null
                openTool(it)
            },
            onImportVideo = {
                activeCategory = null
                importLauncher.launch(arrayOf("video/*"))
            },
        )
    }

    // v0.6.0 (H5): the transition sheet for the tapped adjacent pair.
    transitionPair?.let { pair ->
        TransitionSheet(
            viewModel = viewModel,
            clipIdA = pair.first,
            clipIdB = pair.second,
            onDismiss = { transitionPair = null },
        )
    }

    errorText?.let { message ->
        OvgAlertDialog(
            onDismissRequest = { errorText = null },
            title = stringResource(R.string.error_generic),
            body = message,
            confirmLabel = stringResource(R.string.ok),
            onConfirm = { errorText = null },
        )
    }

    // v0.9.1 (BUG B): the effect-processing dialog — own message (the old
    // generic one claimed a missing/undecodable FILE) plus the reload
    // action that re-prepares the player at the current playhead and
    // re-arms the recovery budget (PreviewStage collects the request).
    // v0.9.3: themed through OvgAlertDialog (graphite + orange).
    if (showEffectProcessingError) {
        OvgAlertDialog(
            onDismissRequest = { showEffectProcessingError = false },
            title = stringResource(R.string.error_effect_processing_title),
            body = stringResource(R.string.error_effect_processing),
            confirmLabel = stringResource(R.string.reload_preview),
            onConfirm = {
                showEffectProcessingError = false
                viewModel.requestPreviewReload()
            },
            dismissLabel = stringResource(R.string.ok),
            onDismiss = { showEffectProcessingError = false },
        )
    }
}

@Composable
private fun EditorTopBar(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onBack: () -> Unit,
    onExport: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.a11y_back),
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onUndo, enabled = canUndo) {
            Icon(
                Icons.AutoMirrored.Filled.Undo,
                contentDescription = stringResource(R.string.a11y_undo),
                tint = if (canUndo) MaterialTheme.colorScheme.onBackground
                else MaterialTheme.colorScheme.outlineVariant,
            )
        }
        IconButton(onClick = onRedo, enabled = canRedo) {
            Icon(
                Icons.AutoMirrored.Filled.Redo,
                contentDescription = stringResource(R.string.a11y_redo),
                tint = if (canRedo) MaterialTheme.colorScheme.onBackground
                else MaterialTheme.colorScheme.outlineVariant,
            )
        }
        Spacer(Modifier.width(6.dp))
        // v0.11.0 (cartaz): EXPORTAR — botão primário com contorno e sombra
        // sólida; texto preto sobre laranja.
        PosterButton(
            onClick = onExport,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            shadowOffset = 3.dp,
        ) {
            Icon(
                Icons.Filled.IosShare,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.export_title),
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/**
 * Compact transport row placed directly below the preview canvas: play/pause,
 * ±10 s seek and the authoritative project time. Buttons keep ≥ 48 dp touch
 * targets for small phones.
 */
@Composable
private fun TransportBar(viewModel: EditorViewModel) {
    val state by viewModel.ui.collectAsState()
    val durationMs = state.project?.let { com.onevideog.editor.editor.ProjectMath.projectDurationMs(it) } ?: 0L
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // Toque mínimo 48dp (cartaz).
        IconButton(onClick = { viewModel.seekTo(state.playheadMs - 10_000) }, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Filled.Replay10,
                contentDescription = stringResource(R.string.a11y_back_10s),
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }
        IconButton(
            onClick = { viewModel.setPlaying(!state.isPlaying) },
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(
                    if (state.isPlaying) R.string.a11y_pause else R.string.a11y_play,
                ),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
        }
        IconButton(onClick = { viewModel.seekTo(state.playheadMs + 10_000) }, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Filled.Forward10,
                contentDescription = stringResource(R.string.a11y_forward_10s),
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.width(4.dp))
        // v0.11.0: timecode em mono — dígitos tabulares, não "saltam".
        Text(
            formatDuration(state.playheadMs) + " / " + formatDuration(durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (state.isScrubbing) {
            Text(
                stringResource(R.string.scrubbing_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * v0.11.0 (cartaz): a barra de ferramentas passou de 15 botões numa fila
 * (v0.8.1, scroll horizontal) para SEIS CATEGORIAS — Editar / Media /
 * Áudio / Texto / Efeitos / Ajustar — cada uma abrindo uma folha com as
 * funções REAIS dessa categoria. Nenhuma ferramenta desapareceu: a mapa
 * [TOOLS_BY_CATEGORY] cobre cada entrada do enum Tool (excepto KEYFRAMES,
 * que continua contextual no painel de transformação) — o
 * ToolBarCoverageTest fixa isso.
 *
 * MEDIA inclui a acção "Importar vídeo" (o mesmo importLauncher de sempre
 * — v0.5.2: o vídeo importado torna-se a base de um projecto sem vídeo
 * pelo MESMO caminho importVideo; projectos só se criam no Início).
 */
internal enum class ToolCategory(val labelRes: Int) {
    EDIT(R.string.tools_edit),
    MEDIA(R.string.tools_media),
    AUDIO(R.string.tools_audio),
    TEXT(R.string.tools_text),
    EFFECTS(R.string.tools_effects),
    ADJUST(R.string.tools_adjust),
}

internal val TOOL_CATEGORY_ICONS: Map<ToolCategory, androidx.compose.ui.graphics.vector.ImageVector> = mapOf(
    ToolCategory.EDIT to Icons.Filled.ContentCut,
    ToolCategory.MEDIA to Icons.Filled.Add,
    ToolCategory.AUDIO to Icons.Filled.AudioFile,
    ToolCategory.TEXT to Icons.Filled.TextFields,
    ToolCategory.EFFECTS to Icons.Filled.BlurOn,
    ToolCategory.ADJUST to Icons.Filled.Tune,
)

/** Ordem canónica das categorias na barra. */
internal val TOOL_CATEGORIES: List<ToolCategory> = ToolCategory.entries.toList()

/** Ícone de cada ferramenta (folhas de categoria e coverage test). */
internal val TOOL_ICONS: Map<Tool, androidx.compose.ui.graphics.vector.ImageVector> = mapOf(
    Tool.LAYERS to Icons.Filled.Layers,
    Tool.TRIM to Icons.Filled.ContentCut,
    Tool.SPLIT to Icons.Filled.Add,
    Tool.VOLUME to Icons.Filled.VolumeUp,
    Tool.SPEED to Icons.Filled.Speed,
    Tool.SPEED_RAMP to Icons.Filled.Timeline,
    Tool.ASPECT to Icons.Filled.AspectRatio,
    Tool.COLOR to Icons.Filled.Palette,
    Tool.CURVES to Icons.Filled.Tune,
    Tool.EFFECTS to Icons.Filled.BlurOn,
    Tool.DEPTH to Icons.Filled.ViewInAr,
    Tool.STYLE to Icons.Filled.AutoAwesome,
    Tool.TEXT to Icons.Filled.TextFields,
    Tool.IMAGE to Icons.Filled.Photo,
    Tool.AUDIO to Icons.Filled.AudioFile,
    // KEYFRAMES não está na barra (contextual, painel de transformação)
    // mas mantém ícone para completude do mapa.
    Tool.KEYFRAMES to Icons.Filled.LinearScale,
)

/**
 * Ferramentas por categoria — TOP-LEVEL para o ToolBarCoverageTest provar
 * que nenhuma entrada do enum Tool desapareceu silenciosamente.
 */
internal val TOOLS_BY_CATEGORY: Map<ToolCategory, List<Tool>> = mapOf(
    ToolCategory.EDIT to listOf(Tool.LAYERS, Tool.TRIM, Tool.SPLIT, Tool.SPEED, Tool.SPEED_RAMP),
    ToolCategory.MEDIA to listOf(Tool.IMAGE),
    ToolCategory.AUDIO to listOf(Tool.AUDIO),
    ToolCategory.TEXT to listOf(Tool.TEXT),
    ToolCategory.EFFECTS to listOf(Tool.EFFECTS, Tool.DEPTH, Tool.STYLE),
    ToolCategory.ADJUST to listOf(Tool.ASPECT, Tool.COLOR, Tool.CURVES, Tool.VOLUME),
)

/**
 * v0.12.0 (chama): as ferramentas passaram para DUAS FILAS de três — a
 * grelha 3×2 do mockup (Editar | Media | Áudio // Texto | Efeitos |
 * Ajustar). Botões quadrados 12dp, contorno #3A3533, label mono por baixo
 * do ícone. Tocar abre a folha da categoria (as funções reais mantêm-se —
 * a mapa TOOLS_BY_CATEGORY não muda).
 *
 * v0.12.2 (RONDA 5, PONTO 3 — «ferramentas numa linha com scroll»): UMA
 * fila com scroll horizontal em vez da grelha 3×2 — a segunda fila custava
 * ~70 dp de altura ao preview. Cada categoria mantém o seu botão
 * ([CategoryTile], largura fixa [TOOL_TILE_DP]); a ordem é a canónica
 * ([TOOL_CATEGORIES]); nenhuma ferramenta desaparece (ToolBarCoverageTest).
 */
internal val TOOL_TILE_DP = 104f

@Composable
private fun CategoryBarRow(
    onImport: () -> Unit,
    onCategory: (ToolCategory) -> Unit,
    onTool: (Tool) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 6.dp, horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TOOL_CATEGORIES.forEach { category ->
            CategoryTile(
                category = category,
                modifier = Modifier.width(TOOL_TILE_DP.dp),
                onClick = { onCategory(category) },
            )
        }
    }
}

/** Um botão quadrado da grelha — ícone + label mono, 12dp, contorno. */
@Composable
private fun CategoryTile(
    category: ToolCategory,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            // v0.12.2 (RONDA 5, PONTO 6 — glass): botão translúcido com
            // gradiente suave, borda clara fina e linha laranja no topo.
            .flameGlass()
            .clickableNoRipple(interaction, onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            TOOL_CATEGORY_ICONS.getValue(category),
            contentDescription = stringResource(category.labelRes),
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(category.labelRes).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            letterSpacing = 1.2.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/**
 * Folha da categoria: lista por linhas das funções reais — cada linha abre
 * a folha da ferramenta existente (ToolSheet); MEDIA inclui "Importar
 * vídeo" (o importLauncher partilhado). Cantos rectos, hairlines entre
 * linhas, labels mono.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategorySheet(
    category: ToolCategory,
    onDismiss: () -> Unit,
    onTool: (Tool) -> Unit,
    onImportVideo: () -> Unit,
) {
    // v0.12.2 (RONDA 5, PONTO 6 — glass): a folha comum translúcida (gradiente
    // suave, borda clara fina, linha laranja no topo) — nunca desfoque.
    com.onevideog.editor.ui.theme.FlameSheet(
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                stringResource(category.labelRes).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            // MEDIA: "Importar vídeo" primeiro — a acção de importação
            // partilhada (v0.5.2) que a barra antiga tinha como botão (+).
            if (category == ToolCategory.MEDIA) {
                CategorySheetRow(
                    icon = Icons.Filled.Videocam,
                    label = stringResource(R.string.tools_import_video_row),
                    onClick = onImportVideo,
                )
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
            TOOLS_BY_CATEGORY[category].orEmpty().forEach { tool ->
                CategorySheetRow(
                    icon = TOOL_ICONS[tool],
                    label = stringResource(tool.labelRes),
                    onClick = { onTool(tool) },
                )
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun CategorySheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    label: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickableNoRipple(interaction, onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(14.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Resolves a display name for a SAF document (best effort). */
internal fun queryDisplayName(context: android.content.Context, uri: android.net.Uri): String? {
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }.getOrNull()
}
