package com.onevideog.editor

import com.onevideog.editor.data.Clip
import com.onevideog.editor.editor.ThumbFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.10.0 (AUDIT a): thumbnail-file contract for split/trimmed clips.
 *
 * Root cause of "miniaturas em falta na segunda metade após dividir":
 * thumbnails are keyed by clip.id on disk; [TimelineLogic.split] creates the
 * second half with a NEW id, so no thumbnail file can exist for it until
 * regeneration runs, and the first half's OLD files (generated for the
 * pre-split window) survive as a stale tail. The fix:
 *
 *  1. [MediaImporter.generateThumbnails] SWEEPS the clip's stale files first
 *     ([ThumbFiles.sweep]) — a narrower window never leaves a stale tail;
 *  2. [EditorViewModel.splitAtPlayhead] regenerates thumbnails for BOTH
 *     halves after the commit (the same IO path relinkClip already uses).
 *
 * This suite pins the sweep + listing logic (pure, JVM). The regeneration
 * wiring is device-verified (see docs/DEVICE_TEST_CHECKLIST_v0.10.0.md).
 */
class ThumbFilesSweepTest {

    private fun tempDir(): File = createTempDir(prefix = "ovgthumbs")

    private fun write(dir: File, name: String): File =
        File(dir, name).apply { writeText("jpg") }

    private fun clip(
        id: String,
        trimStart: Long = 0L,
        trimEnd: Long = 10_000L,
    ) = Clip(
        id = id,
        uri = "content://test/$id",
        displayName = id,
        sourceDurationMs = 20_000,
        width = 1920,
        height = 1080,
        trimStartMs = trimStart,
        trimEndMs = trimEnd,
    )

    @Test
    fun `sweep removes the stale tail after the window shrank`() {
        // Import-time: 10 s window -> 5 thumbnails (c1_0..c1_4). After a
        // split the first half keeps a 5 s window -> count 3; the stale
        // c1_3/c1_4 must be gone so the timeline shows ONLY current frames.
        val dir = tempDir()
        repeat(5) { write(dir, "c1_$it.jpg") }
        val half = clip("c1", trimEnd = 5_000)

        val removed = ThumbFiles.sweep(half, dir)

        assertEquals(2, removed)
        assertEquals(
            listOf("c1_0.jpg", "c1_1.jpg", "c1_2.jpg"),
            ThumbFiles.filesFor("c1", dir).map { it.name },
        )
        dir.deleteRecursively()
    }

    @Test
    fun `sweep keeps every file when the window still needs them`() {
        val dir = tempDir()
        repeat(5) { write(dir, "c1_$it.jpg") }
        val full = clip("c1") // 10 s -> count 5

        assertEquals(0, ThumbFiles.sweep(full, dir))
        assertEquals(5, ThumbFiles.filesFor("c1", dir).size)
        dir.deleteRecursively()
    }

    @Test
    fun `sweep is a no-op on an empty directory`() {
        val dir = tempDir()
        assertEquals(0, ThumbFiles.sweep(clip("c1"), dir))
        dir.deleteRecursively()
    }

    @Test
    fun `listing a new split-half id finds no files until regeneration`() {
        // The second half's NEW id has no files — this is the missing state
        // the ViewModel regeneration closes (device checklist item).
        val dir = tempDir()
        repeat(5) { write(dir, "c1_$it.jpg") }
        assertTrue(ThumbFiles.filesFor("c2", dir).isEmpty())
        dir.deleteRecursively()
    }

    @Test
    fun `expected thumbnail count follows the OUTPUT window at 1 per 2 s`() {
        // v0.10.1 (PARTE 3) contract: count = ceil(OUTPUT duration / 2 s)
        // clamped to 1..300 — the ruler's cells (the pre-PARTE-3 formula was
        // ceil(SOURCE window / 2) with a cap of 8, which froze long clips at
        // 8 thumbnails and ignored speed). Sweep must derive the SAME count.
        assertEquals(5, ThumbFiles.expectedCount(clip("c1")))          // 10 s -> 5
        assertEquals(3, ThumbFiles.expectedCount(clip("c1", trimEnd = 5_000))) // 5 s -> ceil(2.5)
        assertEquals(1, ThumbFiles.expectedCount(clip("c1", trimEnd = 1_500))) // < 2 s
        assertEquals(10, ThumbFiles.expectedCount(clip("c1", trimEnd = 20_000))) // 20 s -> 10 (old cap was 8)
        // Speed enters: 20 s source at 2x -> 10 s output -> 5 cells (the
        // pre-PARTE-3 sampler wrongly returned 10 source-window cells).
        assertEquals(
            5,
            ThumbFiles.expectedCount(
                clip("c1", trimEnd = 20_000).copy(speed = 2f),
            ),
        )
        // The reasonable cap: a 10-minute clip holds its full strip; longer
        // clips stop at 300 files.
        assertEquals(300, ThumbFiles.expectedCount(clip("c1", trimEnd = 600_000)))
        assertEquals(300, ThumbFiles.expectedCount(clip("c1", trimEnd = 900_000)))
    }
}
