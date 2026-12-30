package com.onevideog.editor

import com.onevideog.editor.data.Clip
import com.onevideog.editor.editor.ThumbFiles
import com.onevideog.editor.editor.ThumbInvalidation
import com.onevideog.editor.data.OvgProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.10.0 (BUG A — device/gate report): thumbnails never (re)appear after
 * an async generation completes.
 *
 * Root cause: TimelineStrip keys the per-clip thumbnail FILE list on
 * `remember(clip.id, trimEnd, trimStart)` and ThumbImage keys the decoded
 * bitmap on `remember(path)` — neither includes anything that changes when
 * [MediaImporter.generateThumbnails] finishes writing the files (split
 * halves, relink, restore), so the cached empty/stale lists stay forever.
 * The same for undo/redo: a restore can bring back a clip whose on-disk
 * files were re-sampled for the OTHER state's window/source.
 *
 * The fix has two pure parts, pinned here:
 *  1. [ThumbFiles.rememberKey] — the timeline's remember key must include
 *     the thumbnail GENERATION REVISION (bumped when a generation lands);
 *  2. [ThumbInvalidation.clipsNeedingRegeneration] — after a state restore
 *     (undo/redo), the clips whose files were generated for a different
 *     window/source (split halves, trims, relinks) must be REGENERATED.
 *
 * The ViewModel/UI wiring (revision bump, regeneration scheduling, Compose
 * recomposition) is Android and is device-verified — see
 * docs/DEVICE_TEST_CHECKLIST_v0.10.0.md §BUG-A.
 */
class ThumbInvalidationTest {

    private fun clip(
        id: String,
        uri: String = "content://test/$id",
        trimStart: Long = 0L,
        trimEnd: Long = 10_000L,
    ) = Clip(
        id = id,
        uri = uri,
        displayName = id,
        sourceDurationMs = 20_000,
        width = 1920,
        height = 1080,
        trimStartMs = trimStart,
        trimEndMs = trimEnd,
    )

    private fun project(vararg clips: Clip) = OvgProject(
        id = "p",
        name = "p",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = clips.toList(),
    )

    // ------------------------------------------------ rememberKey (revision)

    @Test
    fun `remember key changes when the thumbnail generation revision changes`() {
        // The reported bug: the second half's files are written AFTER the
        // first composition cached an empty list — only a revision change
        // can invalidate that cache.
        val c = clip("c1")
        val keyBefore = ThumbFiles.rememberKey(c, thumbRevision = 1)
        val keyAfter = ThumbFiles.rememberKey(c, thumbRevision = 2)

        assertNotEquals(keyBefore.toList(), keyAfter.toList())
    }

    @Test
    fun `remember key keeps clip identity and window`() {
        val c1 = clip("c1")
        val c2 = clip("c2")

        // Identity: different clips never share a cache entry.
        assertNotEquals(
            ThumbFiles.rememberKey(c1, 1).toList(),
            ThumbFiles.rememberKey(c2, 1).toList(),
        )
        // Window: a trim/split changes the key even at the same revision.
        val trimmed = c1.copy(trimEndMs = 5_000)
        assertNotEquals(
            ThumbFiles.rememberKey(c1, 1).toList(),
            ThumbFiles.rememberKey(trimmed, 1).toList(),
        )
        // Stability: same clip + same revision = same key (no needless churn).
        assertEquals(
            ThumbFiles.rememberKey(c1, 1).toList(),
            ThumbFiles.rememberKey(c1, 1).toList(),
        )
    }

    // --------------------------- restore staleness (undo/redo of a split)

    @Test
    fun `undo of a split flags the original clip for regeneration`() {
        // Split state: first half KEEPS the id "a" (files re-generated over
        // the narrow window), second half "b" is new.
        val split = project(clip("a", trimEnd = 5_000), clip("b", trimStart = 5_000))
        // Undo restores the original full window — "a"'s files are stale.
        val original = project(clip("a"))

        val stale = ThumbInvalidation.clipsNeedingRegeneration(before = split, after = original)

        assertEquals(setOf("a"), stale)
    }

    @Test
    fun `redo of a split flags the first half for regeneration`() {
        val original = project(clip("a"))
        val split = project(clip("a", trimEnd = 5_000), clip("b", trimStart = 5_000))

        val stale = ThumbInvalidation.clipsNeedingRegeneration(before = original, after = split)

        // "a"'s window shrank back (its files were just re-sampled for the
        // full window by the undo regeneration); "b" only ARRIVES — its
        // files were generated for its own window at split time, so it is
        // not flagged (an arriving clip is never stale).
        assertEquals(setOf("a"), stale)
    }

    @Test
    fun `identical snapshots flag nothing - no regeneration storm`() {
        val p = project(clip("a"), clip("b", trimStart = 5_000))

        assertTrue(ThumbInvalidation.clipsNeedingRegeneration(p, p).isEmpty())
    }

    @Test
    fun `edits outside the video clips never trigger regeneration`() {
        // Undo of an overlay/audio-only edit: clips identical.
        val before = project(clip("a"))
        val after = project(clip("a"))

        assertTrue(ThumbInvalidation.clipsNeedingRegeneration(before, after).isEmpty())
    }

    @Test
    fun `a clip that only arrives or only leaves is not flagged`() {
        // Undo of an import removes the clip; redo brings it back — its
        // files were generated for itself, nothing to regenerate.
        val withClip = project(clip("a"), clip("b"))
        val withoutB = project(clip("a"))

        assertTrue(ThumbInvalidation.clipsNeedingRegeneration(withClip, withoutB).isEmpty())
        assertTrue(ThumbInvalidation.clipsNeedingRegeneration(withoutB, withClip).isEmpty())
    }

    // ------------------------------------------------- trim / relink restores

    @Test
    fun `undo of a trim flags the clip`() {
        val trimmed = project(clip("a", trimStart = 2_000, trimEnd = 8_000))
        val original = project(clip("a"))

        assertEquals(setOf("a"), ThumbInvalidation.clipsNeedingRegeneration(trimmed, original))
    }

    @Test
    fun `undo of a relink flags the clip even with the same window`() {
        // Relink rewrites the id's files with frames from the NEW source;
        // undo restores the OLD uri — same path, wrong content.
        val relinked = project(clip("a", uri = "content://test/new"))
        val original = project(clip("a", uri = "content://test/old"))

        assertEquals(setOf("a"), ThumbInvalidation.clipsNeedingRegeneration(relinked, original))
    }

    @Test
    fun `null snapshots flag nothing`() {
        val p = project(clip("a"))

        assertTrue(ThumbInvalidation.clipsNeedingRegeneration(null, p).isEmpty())
        assertTrue(ThumbInvalidation.clipsNeedingRegeneration(p, null).isEmpty())
        assertTrue(ThumbInvalidation.clipsNeedingRegeneration(null, null).isEmpty())
    }
}
