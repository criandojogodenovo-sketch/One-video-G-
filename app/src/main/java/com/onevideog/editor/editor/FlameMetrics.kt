package com.onevideog.editor.editor

/**
 * v0.12.0 — pure frame-time metrics of the flame shader session
 * («medir o desempenho»). The clock observes each frame's nanos; this
 * class keeps a bounded window of frame times and answers the summary the
 * FLAME_PERF diagnostics line carries. Pure — JVM-tested
 * (FlameMetricsTest).
 */
class FlameMetrics(
    /** Bounded window of observed frames (the summary's basis). */
    private val window: Int = DEFAULT_WINDOW,
) {
    private val samples = ArrayDeque<Long>(window)
    private var totalFrames = 0L

    /** Records one frame's duration in NANOS. */
    fun observeFrameNanos(frameNanos: Long) {
        if (frameNanos <= 0L) return
        if (samples.size == window) samples.removeFirst()
        samples.addLast(frameNanos)
        totalFrames++
    }

    /** Average frame time in the window, in MS (0 when empty). */
    fun avgFrameMs(): Double {
        if (samples.isEmpty()) return 0.0
        return samples.sum() / samples.size.toDouble() / 1_000_000.0
    }

    /** Worst frame time in the window, in MS (0 when empty). */
    fun maxFrameMs(): Long =
        ((samples.maxOrNull() ?: 0L) + 500_000L) / 1_000_000L

    /** Total frames observed since the session began. */
    fun frames(): Long = totalFrames

    /** The one-line FLAME_PERF evidence payload. */
    fun summaryLine(): String =
        "frames=$totalFrames avgMs=%.2f maxMs=%d".format(avgFrameMs(), maxFrameMs())

    companion object {
        const val DEFAULT_WINDOW = 240
    }
}
