package com.onevideog.editor.ui.export

import android.Manifest
import android.content.Context
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.core.content.ContextCompat
import com.onevideog.editor.R
import com.onevideog.editor.data.ExportResolutionEnum
import com.onevideog.editor.data.SettingsRepository
import com.onevideog.editor.editor.EditorViewModel
import com.onevideog.editor.editor.ExportBus
import com.onevideog.editor.editor.ExportConfig
import com.onevideog.editor.editor.ExportManager
import com.onevideog.editor.editor.ExportService
import com.onevideog.editor.editor.ExportVideoOptions
import com.onevideog.editor.editor.ProjectMath
import com.onevideog.editor.ui.common.OvgTopBar
import com.onevideog.editor.ui.home.formatDuration
import com.onevideog.editor.ui.theme.PosterButton
import com.onevideog.editor.ui.theme.LocalPosterVignette
import com.onevideog.editor.ui.theme.PosterSecondaryButton

/** Localized, actionable failure descriptions for the export state machine. */
@Composable
internal fun exportFailureText(failure: ExportManager.Failure?): String = when (failure) {
    ExportManager.Failure.INSUFFICIENT_STORAGE -> stringResource(R.string.error_storage)
    ExportManager.Failure.IO_READ -> stringResource(R.string.error_read_source)
    ExportManager.Failure.IO_WRITE -> stringResource(R.string.error_write_output)
    ExportManager.Failure.ENCODING -> stringResource(R.string.error_encoding)
    ExportManager.Failure.DECODING -> stringResource(R.string.error_decoding)
    ExportManager.Failure.MUXING -> stringResource(R.string.error_muxing)
    ExportManager.Failure.EXPORT_ERROR -> stringResource(R.string.error_export_failed)
    // v0.12.3 (RONDA 6, PONTO 1 — «a mensagem de erro tem de dizer a causa
    // real»): a COPY failure is a WRITE failure (it used to read «não foi
    // possível ler o ficheiro»), and a verification failure has its own
    // category — [ExportManager.Failure.VERIFY_FAILED] carries the
    // localized cause (resolution, codec, duration…) as its detail.
    ExportManager.Failure.COPY_ERROR -> stringResource(R.string.error_copy_failed)
    ExportManager.Failure.VERIFY_FAILED -> stringResource(R.string.error_verify_failed)
    ExportManager.Failure.VALIDATION_FAILED -> stringResource(R.string.error_no_video)
    null, ExportManager.Failure.GENERIC -> stringResource(R.string.error_generic)
}

/**
 * v0.12.0 (ronda de INTERFACE — «EXPORTAR», mockup): the export screen
 * rebuilt —
 *
 *  - RESOLUÇÃO 720p / 1080p / 2K (2K só quando o aparelho codifica 1440p —
 *    [deviceSupport] lê o MediaCodecList);
 *  - FPS 24 / 30 / 60 (60 só quando suportado);
 *  - QUALIDADE (BITRATE) 8 / 12 / 20 Mbps;
 *  - MODO VBR / CBR (com a nota do mockup);
 *  - CODEC H.264 / H.265 (só os que o aparelho codifica);
 *  - TAMANHO ESTIMADO ≈ (bitrate × duração, VBR com −10%);
 *  - o pedido segue por [ExportService.startIntent] com as opções
 *    completas — VideoEncoderSettings (bitrate/CBR) e setVideoMimeType +
 *    setVideoFrameRate no Transformer (ver ExportManager).
 *
 * O fluxo anterior mantém-se por construção: SAF CreateDocument, serviço
 * foreground, ExportBus, mapeamento de falhas — só a CONFIGURAÇÃO cresceu.
 */
@Composable
fun ExportScreen(
    projectId: String,
    viewModel: EditorViewModel,
    settings: SettingsRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.ui.collectAsState()
    val project = state.project
    val defaultRes by settings.defaultResolution.collectAsState()

    // The device's encoder capabilities — MediaCodecList read ONCE (pure
    // decisions in ExportVideoOptions.deviceSupport).
    val support = remember { deviceSupport() }

    var resolution by remember { mutableStateOf(defaultRes) }
    var fps by remember { mutableStateOf(ExportVideoOptions.Fps.FPS30) }
    var bitrate by remember { mutableStateOf(ExportVideoOptions.Bitrate.B12) }
    var mode by remember { mutableStateOf(ExportVideoOptions.BitrateMode.VBR) }
    var codec by remember { mutableStateOf(ExportVideoOptions.Codec.H264) }
    var fileName by remember { mutableStateOf("") }

    LaunchedEffect(projectId) {
        if (viewModel.ui.value.project?.id != projectId) viewModel.open(projectId)
        fileName = ExportConfig.sanitizeFileName(viewModel.ui.value.project?.name ?: "one-video-g")
    }

    val bus by ExportBus.snapshot.collectAsState()
    val busState = if (bus.projectId == projectId) bus.state else ExportManager.State.Idle

    // Keep the screen on while the user watches the export screen (the
    // foreground service keeps the export alive regardless).
    DisposableEffect(Unit) {
        val window = (context as? android.app.Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4"),
    ) { uri ->
        if (uri != null && uri != Uri.EMPTY) {
            val currentProject = viewModel.ui.value.project ?: return@rememberLauncherForActivityResult
            viewModel.saveNow {
                com.onevideog.editor.diag.DiagnosticsLogger.i(
                    "export", "REQUEST", null,
                    "user requested export",
                    meta = listOf(
                        "resolution" to resolution.name,
                        "fps" to fps.name,
                        "bitrate" to bitrate.name,
                        "mode" to mode.name,
                        "codec" to codec.name,
                        "durationMs" to ProjectMath.projectDurationMs(currentProject).toString(),
                        "clips" to currentProject.clips.size.toString(),
                        "overlays" to currentProject.overlays.size.toString(),
                        "audio" to currentProject.audioClips.size.toString(),
                    ),
                )
                if (Build.VERSION.SDK_INT >= 33) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                // A 2K pick on a device that lost the capability mid-flight:
                // fall to 1080p (the same gate the chips apply).
                val resolvedRes = if (
                    resolution == ExportResolutionEnum.P1440 && !support.can2K
                ) {
                    ExportResolutionEnum.P1080
                } else {
                    resolution
                }
                ContextCompat.startForegroundService(
                    context,
                    ExportService.startIntent(
                        context,
                        currentProject.id,
                        ExportManager.VideoOptions(
                            resolution = resolvedRes,
                            fps = fps,
                            bitrate = bitrate,
                            mode = mode,
                            codec = codec,
                        ),
                        uri,
                    ),
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalPosterVignette.current),
    ) {
        OvgTopBar(title = stringResource(R.string.export_title), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (project != null) {
                val durationMs = ProjectMath.projectDurationMs(project)
                Text(
                    stringResource(
                        R.string.clips_and_duration,
                        project.clips.size,
                        formatDuration(durationMs),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // PR#34 (ponto 5): an EXPORTED file KEEPS layers the user
                // hid with the eye (view-only state) — say it out loud,
                // never silently change what gets exported.
                val hidden = state.hiddenTracks
                val hasHiddenLayers = hidden.isNotEmpty() && (
                    com.onevideog.editor.ui.editor.TRACK_TEXT in hidden ||
                        com.onevideog.editor.ui.editor.TRACK_IMAGE in hidden
                    )
                if (hasHiddenLayers) {
                    Text(
                        stringResource(R.string.export_hidden_layers_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // v0.12.0: TAMANHO ESTIMADO — the mockup's info bar.
                val estimated = ExportVideoOptions.estimatedBytes(bitrate, mode, durationMs)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.export_estimated_size).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        ExportVideoOptions.formatEstimatedSize(estimated),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            OptionGroup(
                title = stringResource(R.string.export_resolution),
                note = if (support.can2K) null else ({ OptionNote(stringResource(R.string.export_2k_note)) }),
            ) {
                ExportResolutionEnum.entries.forEach { res ->
                    // v0.12.0: 2K only when the device encodes 1440p.
                    if (res != ExportResolutionEnum.P1440 || support.can2K) {
                        ExportChip(
                            selected = resolution == res,
                            onClick = { resolution = res },
                            label = stringResource(res.labelRes),
                        )
                    }
                }
            }

            // PR#34 (ponto 3): honest scope note — Media3 1.4.1 applies the
            // frame rate to image-based items; video items keep their
            // source's rate. No pretending.
            OptionGroup(title = stringResource(R.string.export_fps), note = {
                OptionNote(stringResource(R.string.export_fps_note))
            }) {
                ExportVideoOptions.Fps.entries.forEach { f ->
                    // 60 fps only when the device reaches it.
                    if (f != ExportVideoOptions.Fps.FPS60 || support.can60fps) {
                        ExportChip(
                            selected = fps == f,
                            onClick = { fps = f },
                            label = f.label,
                        )
                    }
                }
            }

            OptionGroup(title = stringResource(R.string.export_bitrate)) {
                ExportVideoOptions.Bitrate.entries.forEach { b ->
                    ExportChip(
                        selected = bitrate == b,
                        onClick = { bitrate = b },
                        label = b.label,
                    )
                }
            }

            // v0.12.3 (RONDA 6, PONTO 3): the two chips share the row; the
            // note goes BELOW it (it used to be a third child of the row and
            // squashed both chips).
            OptionGroup(title = stringResource(R.string.export_bitrate_mode), note = {
                OptionNote(stringResource(R.string.export_vbr_note))
            }) {
                ExportVideoOptions.BitrateMode.entries.forEach { m ->
                    ExportChip(
                        selected = mode == m,
                        onClick = { mode = m },
                        label = m.label,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            OptionGroup(title = stringResource(R.string.export_codec), note = {
                OptionNote(stringResource(R.string.export_codec_note))
            }) {
                support.codecs().forEach { c ->
                    ExportChip(
                        selected = codec == c,
                        onClick = { codec = c },
                        label = c.label,
                    )
                }
            }

            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text(stringResource(R.string.export_output_name)) },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            val busy = busState is ExportManager.State.Queued ||
                busState is ExportManager.State.Running ||
                busState is ExportManager.State.Finalizing
            val exportable = project != null &&
                ProjectMath.projectDurationMs(project) > 0
            val canStart = exportable && !busy
            if (project != null && project.clips.isEmpty() && exportable) {
                Text(
                    stringResource(R.string.export_black_bg_note),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else if (project != null && !exportable) {
                Text(
                    stringResource(R.string.export_need_clips),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            when (val s = busState) {
                is ExportManager.State.Queued -> {
                    Text(
                        stringResource(R.string.export_queued),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    PosterSecondaryButton(onClick = {
                        context.startService(ExportService.cancelIntent(context))
                    }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
                is ExportManager.State.Running -> {
                    Text(
                        stringResource(R.string.export_running, s.progressPercent),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    // v0.12.3 (RONDA 6, PONTO 1 — «baixar com aviso claro»):
                    // the encoders could not do the requested frame.
                    s.note?.let { note ->
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { s.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.export_service_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PosterSecondaryButton(onClick = {
                        context.startService(ExportService.cancelIntent(context))
                    }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
                is ExportManager.State.Finalizing -> {
                    Text(
                        stringResource(R.string.export_finalizing),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is ExportManager.State.Done -> {
                    Text(
                        stringResource(R.string.export_done_title),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        stringResource(R.string.export_done_body),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    // v0.12.3 (PONTO 1): the export was lowered — say so.
                    s.note?.let { note ->
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    PosterSecondaryButton(onClick = { ExportBus.reset() }) {
                        Text(stringResource(R.string.close))
                    }
                }
                is ExportManager.State.Failed -> {
                    Text(
                        stringResource(R.string.export_failed_title),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        exportFailureText(s.failure),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    // v0.12.2 (RONDA 5, PONTO 10 — «mostrar o erro»): the
                    // concrete detail (verify/copy/transformer) and the op id
                    // of the kept record — the FINALIZE failures used to show
                    // only a generic category.
                    val kept by com.onevideog.editor.diag.DiagnosticsLogger
                        .lastExportFailureState()
                    (s.detail?.takeIf { it.isNotBlank() } ?: kept?.detail)?.let { detail ->
                        Text(
                            stringResource(R.string.export_failed_detail, detail),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val opId = kept?.opId
                    if (opId != null) {
                        Text(
                            stringResource(R.string.export_failed_op, opId),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(R.string.export_failed_diagnostics),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PosterSecondaryButton(onClick = { ExportBus.reset() }) {
                        Text(stringResource(R.string.retry))
                    }
                }
                is ExportManager.State.Cancelled -> {
                    Text(
                        stringResource(R.string.export_canceled),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    PosterSecondaryButton(onClick = { ExportBus.reset() }) {
                        Text(stringResource(R.string.ok))
                    }
                }
                else -> {
                    PosterButton(
                        onClick = {
                            val safe = ExportConfig.sanitizeFileName(fileName)
                            createDocument.launch("$safe.mp4")
                        },
                        enabled = canStart,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) {
                        Text(
                            stringResource(R.string.export_video).uppercase(),
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A titled group of option chips (the mockup's «RESOLUÇÃO», etc.).
 *
 * v0.12.3 (RONDA 6, PONTO 3 — «botões VBR/CBR esmagados: pôr a nota por
 * baixo»): the group's note has its own slot BELOW the chips' row. Before,
 * a note was one more child of the same Row as the chips — with two
 * `weight(1f)` chips the note Text took the row's whole width and wrapped in
 * a tall narrow column, squashing the VBR and CBR chips to their padding.
 * The same held for the 2K / fps / codec notes (a tall column beside the
 * chips); all of them now go through [note].
 */
@Composable
private fun OptionGroup(
    title: String,
    /** Rendered BELOW the chips' row — null for groups without a note. */
    note: (@Composable () -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
        note?.invoke()
    }
}

/** The small explanatory note of an option group (always below the chips). */
@Composable
private fun OptionNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * One option chip — selected = the INK fill with PAPER text (the mockup's
 * cream active state inverted for the dark theme); unselected = the
 * transparent outline.
 */
@Composable
private fun ExportChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(12.dp),
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
        )
    }
}

/**
 * The device's real encoder capabilities — MediaCodecList (Android-only;
 * pure decisions in [ExportVideoOptions.deviceSupport]). NOTE: the range
 * walk is defensive — vendor blobs have thrown here; every codec entry is
 * wrapped and the DEFAULT (everything supported, the v0.11 behaviour)
 * applies when the query fails.
 */
private fun deviceSupport(): ExportVideoOptions.EncoderSupport {
    return runCatching {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var h264 = false
        var h265 = false
        var maxHeight = 0
        var maxFps = 0
        for (info in list.codecInfos) {
            if (!info.isEncoder) continue
            for (type in info.supportedTypes) {
                when {
                    type.equals("video/avc", true) || type.equals("video/h264", true) -> h264 = true
                    type.equals("video/hevc", true) || type.equals("video/h265", true) -> h265 = true
                }
            }
            runCatching {
                for (type in info.supportedTypes) {
                    if (!type.startsWith("video/")) continue
                    val caps = info.getCapabilitiesForType(type)
                    caps.videoCapabilities?.let { vc ->
                        runCatching { maxHeight = maxOf(maxHeight, vc.supportedHeights.upper) }
                        runCatching {
                            // getSupportedFrameRatesFor(1920x1080) → Range.
                            val r = vc.getSupportedFrameRatesFor(1920, 1080)
                            maxFps = maxOf(maxFps, r.upper.toInt())
                        }
                    }
                }
            }
        }
        ExportVideoOptions.deviceSupport(
            h264Encodable = h264,
            h265Encodable = h265,
            maxSupportedHeight = if (maxHeight > 0) maxHeight else null,
            maxSupportedFps = if (maxFps > 0) maxFps else null,
        )
    }.getOrDefault(ExportVideoOptions.EncoderSupport())
}
