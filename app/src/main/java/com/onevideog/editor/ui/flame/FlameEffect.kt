package com.onevideog.editor.ui.flame

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.onevideog.editor.data.SettingsRepository
import com.onevideog.editor.diag.DiagnosticsLogger
import com.onevideog.editor.editor.FlameMetrics

/**
 * v0.12.0 — the hero-card FLAME, from the attached GLSL verbatim (see
 * [FlameShader] for the porting contract).
 *
 * Rendering path, chosen per device:
 *  - API 33+ ([FlameShader.supported]): an AGSL [RuntimeShader] driven by a
 *    withFrameNanos clock — the EXACT shader, animated;
 *  - anything else (or a shader-compile failure): the STATIC fallback
 *    ([FlameFallback]) — the same shader evaluated ONCE (t=FROZEN_T) into
 *    a bitmap, never a drawn placeholder.
 *
 * Lifecycle (the prescription «parar fora do ecrã, em segundo plano e com
 * animações desligadas»):
 *  - BACKGROUND: ON_STOP freezes the clock (observer below); ON_START
 *    re-reads the toggle and resumes;
 *  - ANIMATIONS OFF (the Settings «animações» toggle —
 *    [SettingsRepository.setFlameAnimations]): the shader renders ONE frame
 *    (t=0) and the clock never starts — the flame stays a static image of
 *    the SAME shader;
 *  - OFF-SCREEN: the composition leaves the screen → the effect
 *    disposes → the clock coroutine cancels (LaunchedEffect keys).
 *
 * Performance («medir o desempenho»): each session logs FLAME_PERF with
 * avg/max frame times over a bounded window ([FlameMetrics], pure,
 * JVM-tested) — into the same diagnostics pipeline as every subsystem.
 */
@Composable
fun FlameEffect(
    settings: SettingsRepository,
    modifier: Modifier = Modifier,
) {
    val animations by settings.flameAnimations.collectAsState()
    val supported = FlameShader.supported(Build.VERSION.SDK_INT)
    // v0.12.1 (RONDA 4, PONTO 7): the decision is the pure, JVM-tested
    // FlameRunPolicy (support AND the toggle — anything else is the SAME
    // shader's static frame).
    if (FlameRunPolicy.useRuntimeShader(supported, animations)) {
        FlameRuntime(settings = settings, modifier = modifier)
    } else {
        FlameFallback(modifier = modifier)
    }
}


/**
 * The LIVE AGSL flame (API 33+). One RuntimeShader instance per
 * composition; the u_res/u_time uniforms are set per frame; the brush
 * draws through the Canvas.
 */
@Composable
private fun FlameRuntime(
    settings: SettingsRepository,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // The ONE shader instance per composition; a compile failure on a
    // vendor driver falls to the static image (never a blank hero).
    // v0.12.2 (RONDA 5, PONTO 9 — «medir compilação do shader»): the
    // constructor parses/compiles the AGSL to SkSL on the CPU — timed here;
    // the GPU program build happens on the first draw, which lands in the
    // FIRST FRAME time logged below (frame 0 → the first withFrameNanos).
    var shaderCtorMs by remember { mutableStateOf(-1L) }
    val shader = remember {
        val t0 = android.os.SystemClock.elapsedRealtime()
        val s = runCatching { RuntimeShader(FlameShader.AGSL_SOURCE) }.getOrNull()
        shaderCtorMs = android.os.SystemClock.elapsedRealtime() - t0
        s
    }
    if (shader == null) {
        DiagnosticsLogger.w(
            "flame", "FLAME_SHADER", null,
            "RuntimeShader construction failed — static fallback",
            meta = listOf("ctorMs" to shaderCtorMs.toString(), "api" to Build.VERSION.SDK_INT.toString()),
        )
        FlameFallback(modifier = modifier)
        return
    }
    val composedAtMs = remember { android.os.SystemClock.elapsedRealtime() }

    // Animated only while: STARTED (on screen, not backgrounded) AND the
    // animations toggle ON. ON_STOP freezes; ON_START re-reads the toggle.
    var clockRunning by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner, settings) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // v0.12.1 (PONTO 7): the clock decisions run through the
                // pure FlameRunPolicy — ON_STOP freezes (no GPU work in
                // the background), ON_START re-reads the toggle.
                Lifecycle.Event.ON_STOP ->
                    clockRunning = FlameRunPolicy.animated(
                        settings.flameAnimations.value, stopped = true,
                    )
                Lifecycle.Event.ON_START ->
                    clockRunning = FlameRunPolicy.animated(
                        settings.flameAnimations.value, stopped = false,
                    )
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var time by remember { mutableFloatStateOf(0f) }
    val metrics = remember { FlameMetrics() }

    LaunchedEffect(clockRunning) {
        if (!clockRunning) return@LaunchedEffect
        var lastNanos = 0L
        val startedAt = android.os.SystemClock.elapsedRealtime()
        var lastPerfMs = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (lastNanos != 0L) {
                metrics.observeFrameNanos(now - lastNanos)
            }
            lastNanos = now
            time = (android.os.SystemClock.elapsedRealtime() - startedAt) / 1000f
            // FLAME_PERF once per second of wall time — bounded evidence.
            val nowMs = android.os.SystemClock.elapsedRealtime()
            if (nowMs - lastPerfMs >= 1_000L) {
                lastPerfMs = nowMs
                DiagnosticsLogger.d(
                    "flame", "FLAME_PERF", null,
                    "flame shader frame times",
                    meta = listOf("perf" to metrics.summaryLine()),
                )
            }
        }
    }

    // v0.12.2 (PONTO 9): the FIRST DRAW is the end mark of the shader's
    // "compile" — composition → layout → draw with the new program.
    var firstDrawLogged by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (!firstDrawLogged) {
                firstDrawLogged = true
                DiagnosticsLogger.i(
                    "flame", "FLAME_SHADER", null,
                    "runtime shader first draw",
                    meta = listOf(
                        "ctorMs" to shaderCtorMs.toString(),
                        "firstDrawMs" to (android.os.SystemClock.elapsedRealtime() - composedAtMs).toString(),
                        "api" to Build.VERSION.SDK_INT.toString(),
                        "cardPx" to "${size.width.toInt()}x${size.height.toInt()}",
                        "hashesPerFrame" to (com.onevideog.editor.editor.PerfProbe.FLAME_HASHES_PER_PIXEL *
                            com.onevideog.editor.editor.PerfProbe.flamePixelEvaluations(
                                size.width.toInt(), size.height.toInt(),
                            )).toString(),
                    ),
                )
            }
            shader.setFloatUniform("u_res", size.width, size.height)
            shader.setFloatUniform("u_time", time)
            drawRect(androidx.compose.ui.graphics.ShaderBrush(shader))
        }
    }
}

/** The warm backdrop used while the static render lands (no white flash). */
private val warmBackdrop = Brush.radialGradient(
    0.0f to Color(0xFF2A130A),
    1.0f to Color(0xFF0A0909),
)

/**
 * The STATIC fallback — the SAME shader evaluated ONCE at
 * [FlameFallbackRenderer.FROZEN_T] into a bitmap ([FlameFallbackRenderer],
 * CPU port of the same math, JVM-tested), drawn Fit. Pre-33 devices,
 * shader-compile failures and «animações desligadas» land here.
 */
@Composable
internal fun FlameFallback(modifier: Modifier = Modifier) {
    var bitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(Unit) {
        bitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            FlameFallbackRenderer.render()
        }
    }
    Box(modifier = modifier.background(warmBackdrop)) {
        bitmap?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
