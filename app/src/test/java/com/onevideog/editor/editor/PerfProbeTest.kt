package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.2 (RONDA 5, PONTO 9 — «Travagens e chama: medir …»). The pure
 * measurement rules: slow/frozen classification at the 60 Hz thresholds,
 * the window summary, the periodic-report cadence, the startup bands and
 * the shader's per-frame work estimate. Plus the static contracts of the
 * hooks (startup, shader compile, fallback, scrub, gizmo, sheets, import,
 * frame monitor) and of the fallback CACHE fix.
 */
class PerfProbeTest {

    @Test
    fun `a frame is slow from 20 ms and frozen from 32 ms`() {
        assertEquals(20f, PerfProbe.SLOW_FRAME_MS, 0f)
        assertEquals(32f, PerfProbe.FROZEN_FRAME_MS, 0f)
        assertEquals(PerfProbe.FrameKind.OK, PerfProbe.classify(16.7f))
        assertEquals(PerfProbe.FrameKind.OK, PerfProbe.classify(19.9f))
        assertEquals(PerfProbe.FrameKind.SLOW, PerfProbe.classify(20f))
        assertEquals(PerfProbe.FrameKind.SLOW, PerfProbe.classify(31.9f))
        assertEquals(PerfProbe.FrameKind.FROZEN, PerfProbe.classify(32f))
        assertEquals(PerfProbe.FrameKind.FROZEN, PerfProbe.classify(250f))
    }

    @Test
    fun `the window counts frames, slow and frozen - avg and max`() {
        val s = PerfProbe.FrameStats()
        for (f in listOf(16f, 16f, 17f, 22f, 40f, 16f)) s.observe(f)
        assertEquals(6, s.frames)
        assertEquals(2, s.slow)       // 22 and 40
        assertEquals(1, s.frozen)     // 40
        assertEquals(40f, s.maxMs, 0f)
        assertEquals(127f / 6f, s.avgMs, 0.001f)
        assertTrue(s.summary().contains("frames=6"))
        assertTrue(s.summary().contains("slow=2"))
        assertTrue(s.summary().contains("frozen=1"))
        assertTrue(s.summary().contains("maxMs=40"))
        s.reset()
        assertEquals(0, s.frames)
        assertEquals(0f, s.maxMs, 0f)
    }

    @Test
    fun `non-frame values are ignored`() {
        val s = PerfProbe.FrameStats()
        s.observe(0f)
        s.observe(-5f)
        s.observe(Float.NaN)
        assertEquals(0, s.frames)
        assertEquals(0f, s.avgMs, 0f)
    }

    @Test
    fun `the report cadence - the first window and then every interval`() {
        assertTrue(PerfProbe.due(0L, 123L, 3_000L))
        assertFalse(PerfProbe.due(1_000L, 3_999L, 3_000L))
        assertTrue(PerfProbe.due(1_000L, 4_000L, 3_000L))
        assertEquals(0L, PerfProbe.elapsedMs(500L, 400L))   // never negative
        assertEquals(150L, PerfProbe.elapsedMs(500L, 650L))
    }

    @Test
    fun `startup bands of the Projects first layout`() {
        assertEquals(PerfProbe.StartupBand.FAST, PerfProbe.startupBand(900))
        assertEquals(PerfProbe.StartupBand.FAST, PerfProbe.startupBand(1_499))
        assertEquals(PerfProbe.StartupBand.ACCEPTABLE, PerfProbe.startupBand(1_500))
        assertEquals(PerfProbe.StartupBand.SLOW, PerfProbe.startupBand(2_500))
        assertEquals(PerfProbe.StartupBand.VERY_SLOW, PerfProbe.startupBand(5_000))
    }

    @Test
    fun `the shader's per-frame work - the card's pixels, 60 hash calls each`() {
        assertEquals(60, PerfProbe.FLAME_HASHES_PER_PIXEL)
        // A 360×520 px hero card at density 2.75 ≈ 990×1430 px → 1.4 M pixels
        // → 85 M hash evaluations per frame.
        val px = PerfProbe.flamePixelEvaluations(990, 1430)
        assertEquals(1_415_700L, px)
        assertEquals(84_942_000L, px * PerfProbe.FLAME_HASHES_PER_PIXEL)
    }

    // -------------------------------------------------- hook contracts

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `startup - the process and activity marks and the Projects first layout`() {
        val app = source("src/main/java/com/onevideog/editor/OvgApp.kt")
        assertTrue(app.contains("AppStartup.markProcess(android.os.SystemClock.elapsedRealtime())"))
        val activity = source("src/main/java/com/onevideog/editor/MainActivity.kt")
        assertTrue(activity.contains("AppStartup.markActivity(android.os.SystemClock.elapsedRealtime())"))
        assertTrue(activity.contains("FramePacingMonitor.install(this)"))
        val shell = source("src/main/java/com/onevideog/editor/ui/home/ProjectsScreen.kt")
        assertTrue(shell.contains("AppStartup.homeFirstFrame(android.os.SystemClock.elapsedRealtime())"))
        val startup = source("src/main/java/com/onevideog/editor/diag/AppStartup.kt")
        assertTrue(startup.contains("\"STARTUP_PROJECTS\""))
        assertTrue(startup.contains("homeFirstFrameLogged = true"))
    }

    @Test
    fun `shader compile - the constructor and the first draw are timed`() {
        val effect = source("src/main/java/com/onevideog/editor/ui/flame/FlameEffect.kt")
        assertTrue(effect.contains("\"ctorMs\" to shaderCtorMs.toString()"))
        assertTrue(effect.contains("\"firstDrawMs\" to (android.os.SystemClock.elapsedRealtime() - composedAtMs).toString()"))
        assertTrue(effect.contains("\"FLAME_SHADER\""))
        assertTrue(effect.contains("\"FLAME_PERF\""))
    }

    @Test
    fun `fallback - rendered once per process, no per-pixel arrays, timed`() {
        val renderer = source("src/main/java/com/onevideog/editor/ui/flame/FlameFallbackRenderer.kt")
        val render = renderer.substringAfter("fun render(): Bitmap? {").substringBefore("fun isCached()")
        assertTrue("the cached bitmap is returned first", render.contains("cached?.let { return it }"))
        assertTrue("the render is timed", render.contains("\"FLAME_FALLBACK\""))
        assertTrue(renderer.contains("evaluateInto(i.toFloat(), (h - 1 - j).toFloat(), w.toFloat(), h.toFloat(), FROZEN_T, rgba)"))
        assertFalse("no FloatArray per pixel in the render loop", render.contains("evaluate(i.toFloat()"))
        // The scalar heat gradient is the one the port tests pin.
        assertFalse("no per-pixel mix arrays", renderer.substringBefore("private fun mix3").contains("mixV3("))
        // evaluate and evaluateInto agree.
        val a = FloatArray(4)
        for ((x, y) in listOf(10f to 20f, 240f to 300f, 479f to 959f)) {
            val ref = com.onevideog.editor.ui.flame.FlameFallbackRenderer.evaluate(x, y, 480f, 960f)
            com.onevideog.editor.ui.flame.FlameFallbackRenderer.evaluateInto(x, y, 480f, 960f, com.onevideog.editor.ui.flame.FlameFallbackRenderer.FROZEN_T, a)
            assertEquals(ref.toList(), a.toList())
        }
    }

    @Test
    fun `editor - scrub, gizmo, sheets and import are timed`() {
        val strip = source("src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt")
        assertTrue(strip.contains("\"SCRUB_PERF\""))
        assertTrue(strip.contains("scrubEvents++"))
        val canvas = source("src/main/java/com/onevideog/editor/ui/editor/OverlayCanvas.kt")
        assertTrue(canvas.contains("\"GIZMO_PERF\""))
        assertTrue(canvas.contains("gestureMoves++"))
        val sheets = source("src/main/java/com/onevideog/editor/ui/editor/ToolSheets.kt")
        assertTrue(sheets.contains("\"SHEET_OPEN\""))
        assertTrue(sheets.contains("sinceRequestMs"))
        val screen = source("src/main/java/com/onevideog/editor/ui/editor/EditorScreen.kt")
        assertTrue(screen.contains("fun openTool(tool: Tool) {"))
        assertTrue(screen.contains("requestedAtMs = toolRequestedAt"))
        val vm = source("src/main/java/com/onevideog/editor/editor/EditorViewModel.kt")
        assertEquals(2, Regex("\"importMs\" to").findAll(vm).count())
    }

    @Test
    fun `frame monitor - one callback per frame, logged with the screen and the animation flag`() {
        val monitor = source("src/main/java/com/onevideog/editor/diag/FramePacingMonitor.kt")
        assertTrue(monitor.contains("Choreographer.getInstance()"))
        assertTrue(monitor.contains("\"FRAME_SLOW\""))
        assertTrue(monitor.contains("\"screen\" to screen.get()"))
        assertTrue(monitor.contains("\"anim\" to animationsOn.get().toString()"))
        assertTrue(monitor.contains("PerfProbe.due(lastLogMs, now, INTERVAL_MS)"))
        for (screen in listOf("home", "editor", "export", "settings")) {
            assertTrue(screen, source("src/main/java/com/onevideog/editor/MainActivity.kt").contains("FramePacingMonitor.setScreen(\"$screen\")"))
        }
    }
}
