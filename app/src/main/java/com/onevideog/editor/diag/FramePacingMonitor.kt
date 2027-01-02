package com.onevideog.editor.diag

import android.app.Activity
import android.view.Choreographer
import com.onevideog.editor.editor.PerfProbe
import java.util.concurrent.atomic.AtomicReference

/**
 * v0.12.2 (RONDA 5, PONTO 9 — «frames lentos, com e sem animação»): the
 * app-wide frame-pacing monitor. One [Choreographer] frame callback per
 * frame measures the interval between consecutive frames; every
 * [INTERVAL_MS] (3 s) a window with at least one slow frame is logged as
 * FRAME_SLOW with the screen name, whether the flame animation is ON, and
 * the pure [PerfProbe.FrameStats] summary (frames, avg, slow, frozen, max).
 *
 * Cost: two reads of the frame clock per frame and a handful of integer
 * ops — no allocation per frame (the stats object is reused). Installed
 * once (MainActivity), removed with the activity.
 */
object FramePacingMonitor {

    const val INTERVAL_MS = 3_000L

    private val stats = PerfProbe.FrameStats()
    private val screen = AtomicReference("none")
    private val animationsOn = AtomicReference(false)
    @Volatile private var lastFrameNanos = 0L
    @Volatile private var lastLogMs = 0L
    @Volatile private var running = false

    /** The name of the screen on stage (home / editor / export / settings). */
    fun setScreen(name: String) { screen.set(name) }

    /** Whether the flame animation is currently enabled (the toggle). */
    fun setAnimations(on: Boolean) { animationsOn.set(on) }

    fun install(activity: Activity) {
        if (running) return
        running = true
        val choreographer = Choreographer.getInstance()
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!running) return
                if (lastFrameNanos != 0L) {
                    stats.observe((frameTimeNanos - lastFrameNanos) / 1_000_000f)
                }
                lastFrameNanos = frameTimeNanos
                val now = frameTimeNanos / 1_000_000L
                if (PerfProbe.due(lastLogMs, now, INTERVAL_MS)) {
                    if (lastLogMs != 0L && stats.slow > 0) {
                        DiagnosticsLogger.i(
                            "perf", "FRAME_SLOW", DiagContext.currentOpId(),
                            "slow frames in the window",
                            meta = listOf(
                                "screen" to screen.get(),
                                "anim" to animationsOn.get().toString(),
                                "perf" to stats.summary(),
                            ),
                        )
                    }
                    lastLogMs = now
                    stats.reset()
                }
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(callback)
    }

    fun stop() { running = false }
}
