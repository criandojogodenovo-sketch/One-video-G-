package com.onevideog.editor.editor

import kotlin.math.roundToInt

/**
 * v0.12.2 (RONDA 5, PONTO 9 — «Travagens e chama: medir arranque do ecrã
 * Projetos, compilação do shader, fallback e frames lentos (com e sem
 * animação), e no editor (scrub, gizmo, painéis, import)»). The PURE part of
 * the measurement — JVM-tested (PerfProbeTest); the Android side
 * ([com.onevideog.editor.diag.FramePacingMonitor]) only feeds it frame
 * durations and logs the summary.
 *
 * Vocabulary (60 Hz display):
 *  - a frame is SLOW from [SLOW_FRAME_MS] (20 ms — one 16.7 ms vsync missed
 *    by a clear margin);
 *  - a frame is FROZEN from [FROZEN_FRAME_MS] (32 ms — two vsyncs missed;
 *    the user sees the UI stall);
 *  - a scrub/gesture/open is summarised by its duration, its frame count
 *    and its slow/frozen frames — the numbers a device report carries.
 */
object PerfProbe {

    const val SLOW_FRAME_MS = 20f
    const val FROZEN_FRAME_MS = 32f

    /** Aggregated frame times of a window (a few seconds, a scrub, a gesture). */
    class FrameStats {
        var frames: Int = 0
            private set
        var slow: Int = 0
            private set
        var frozen: Int = 0
            private set
        var maxMs: Float = 0f
            private set
        private var totalMs = 0f

        fun observe(frameMs: Float) {
            if (frameMs <= 0f || frameMs.isNaN()) return
            frames++
            totalMs += frameMs
            if (frameMs > maxMs) maxMs = frameMs
            if (frameMs >= FROZEN_FRAME_MS) frozen++
            if (frameMs >= SLOW_FRAME_MS) slow++
        }

        val avgMs: Float get() = if (frames == 0) 0f else totalMs / frames

        fun reset() {
            frames = 0; slow = 0; frozen = 0; maxMs = 0f; totalMs = 0f
        }

        /** The one-line evidence payload: frames, avg, slow, frozen, max. */
        fun summary(): String =
            "frames=$frames avgMs=${java.lang.String.format(java.util.Locale.US, "%.1f", avgMs)} slow=$slow frozen=$frozen maxMs=${maxMs.roundToInt()}"
    }

    /**
     * Classifies a frame duration — the labels the report uses.
     */
    enum class FrameKind { OK, SLOW, FROZEN }

    fun classify(frameMs: Float): FrameKind = when {
        frameMs >= FROZEN_FRAME_MS -> FrameKind.FROZEN
        frameMs >= SLOW_FRAME_MS -> FrameKind.SLOW
        else -> FrameKind.OK
    }

    /**
     * Whether a periodic summary is due: every [intervalMs] of wall time.
     */
    fun due(lastLogMs: Long, nowMs: Long, intervalMs: Long): Boolean =
        lastLogMs == 0L || nowMs - lastLogMs >= intervalMs

    /**
     * A phase timer: [start] returns the mark; [elapsed] the ms since. The
     * same arithmetic for startup, shader compile, scrub, gestures, sheets.
     */
    fun elapsedMs(startMs: Long, nowMs: Long): Long = (nowMs - startMs).coerceAtLeast(0L)

    /**
     * Startup classification of a cold start to the Projects screen (ms):
     * the bands the audit reports against (Google's "slow startup" for
     * cold starts is 5 s on the field; a fluid one under 1.5 s).
     */
    enum class StartupBand { FAST, ACCEPTABLE, SLOW, VERY_SLOW }

    fun startupBand(firstFrameMs: Long): StartupBand = when {
        firstFrameMs < 1_500 -> StartupBand.FAST
        firstFrameMs < 2_500 -> StartupBand.ACCEPTABLE
        firstFrameMs < 5_000 -> StartupBand.SLOW
        else -> StartupBand.VERY_SLOW
    }

    /**
     * The flame's per-frame GPU budget: the shader evaluates fbm (5 octaves
     * → 5 noise → 20 hash) three times plus a 14-ember loop PER PIXEL of the
     * hero card; at a card of [cardW]×[cardH] px that is the number of
     * evaluations — the number to compare with the measured frame time.
     */
    fun flamePixelEvaluations(cardW: Int, cardH: Int): Long = cardW.toLong() * cardH

    /** Hash calls per pixel of the shader (3 fbm × 5 octaves × 4 hashes). */
    const val FLAME_HASHES_PER_PIXEL = 3 * 5 * 4
}
