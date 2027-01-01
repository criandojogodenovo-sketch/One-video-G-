package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.1 (RONDA 4, PONTO 5 — «ver o preview preto no fim do vídeo») —
 * the END-PARK policy: the playhead parks a real frame BEFORE the end,
 * never at the exact terminal position (which leaves the surface with no
 * decodable frame — a black preview — on several decoder/surface combos).
 */
class PlaybackEndPolicyTest {

    @Test
    fun `parks a hair before the end — never the terminal position`() {
        assertEquals(59_988L, PlaybackEndPolicy.parkPositionMs(60_000L))
        assertTrue(PlaybackEndPolicy.parkPositionMs(60_000L) < 60_000L)
    }

    @Test
    fun `sub-frame at every FPS — at most one frame`() {
        // 12 ms is inside one frame at 24/30/60 fps.
        for (fps in listOf(24, 30, 60)) {
            val oneFrameMs = 1000f / fps
            assertTrue(
                "park epsilon must be sub-frame at $fps fps",
                PlaybackEndPolicy.PARK_EPSILON_MS <= oneFrameMs,
            )
        }
    }

    @Test
    fun `empty or ultra-short project parks at ZERO — never negative`() {
        assertEquals(0L, PlaybackEndPolicy.parkPositionMs(0L))
        assertEquals(0L, PlaybackEndPolicy.parkPositionMs(10L))
        assertEquals(0L, PlaybackEndPolicy.parkPositionMs(-5L))
    }

    @Test
    fun `the park is always inside the project`() {
        for (duration in listOf(1L, 31L, 1_000L, 3_600_000L)) {
            val park = PlaybackEndPolicy.parkPositionMs(duration)
            assertTrue(park in 0L..duration)
        }
    }

    // ---- source contracts: both END paths park, never seek the terminal --

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel"))
            .first { it.exists() }
        return f.readText()
    }

    @Test
    fun `the video publisher end path parks via the policy`() {
        val stage = source("src/main/java/com/onevideog/editor/ui/editor/PreviewStage.kt")
        assertTrue(
            "the publisher's end seek must go through PlaybackEndPolicy",
            stage.contains("PlaybackEndPolicy"),
        )
        val rawTerminalSeeks = Regex(Regex.escape("viewModel.seekTo(durationMs)"))
            .findAll(stage).count()
        assertFalse(
            "raw seekTo(durationMs) must be gone (found $rawTerminalSeeks)",
            rawTerminalSeeks > 0,
        )
    }

    @Test
    fun `the clip-less clock end path parks via the policy`() {
        val stage = source("src/main/java/com/onevideog/editor/ui/editor/PreviewStage.kt")
        val clipless = stage.substringAfter("if (project.clips.isEmpty())")
        assertTrue(
            "the clip-less clock's end seek must go through PlaybackEndPolicy",
            clipless.contains("PlaybackEndPolicy"),
        )
    }
}
