package com.onevideog.editor.editor

import com.onevideog.editor.data.Clip
import java.io.File
import kotlin.math.ceil

/**
 * v0.10.0 (AUDIT a): the timeline thumbnail FILE contract, pure.
 *
 * Thumbnails live as `${clip.id}_$i.jpg` (i in 0 until
 * [MediaImporter.MAX_THUMBS_PER_CLIP]) sampled across the clip's CURRENT
 * trimmed window, count = ceil(durationSec / 2) clamped to 1..8 — the same
 * formula [MediaImporter.generateThumbnails] writes with.
 *
 * Two consequences this object enforces:
 *  - a clip whose window SHRANK (trim, or the first half of a split) must
    not keep a stale tail of old-window frames ([sweep] removes them);
 *  - a clip with a NEW id (the second half of a split) simply has no files
    yet — the ViewModel regenerates them after the split, exactly like
    relinkClip does.
 *
 * Pure — JVM-tested by ThumbFilesSweepTest.
 */
object ThumbFiles {

    /** Files that exist for [clipId], in index order. */
    fun filesFor(clipId: String, thumbsDir: File): List<File> =
        (0 until MediaImporter.MAX_THUMBS_PER_CLIP)
            .map { File(thumbsDir, "${clipId}_$it.jpg") }
            .filter { it.isFile }

    /**
     * The thumbnail count [MediaImporter.generateThumbnails] produces for
     * [clip]'s current window — the sweep's freshness threshold.
     */
    fun expectedCount(clip: Clip): Int {
        val durationSec = (clip.trimEndMs - clip.trimStartMs) / 1000.0
        return ceil(durationSec / 2.0).toInt().coerceIn(1, MediaImporter.MAX_THUMBS_PER_CLIP)
    }

    /**
     * Removes the clip's STALE thumbnail files — every `${id}_$i.jpg` whose
     * index is beyond the current window's expected count. Returns the number
     * of files removed. The remaining files are exactly the frames that are
     * still inside the clip's window.
     */
    fun sweep(clip: Clip, thumbsDir: File): Int {
        val count = expectedCount(clip)
        var removed = 0
        for (i in count until MediaImporter.MAX_THUMBS_PER_CLIP) {
            val file = File(thumbsDir, "${clip.id}_$i.jpg")
            if (file.isFile && file.delete()) removed++
        }
        return removed
    }

    /**
     * v0.10.0 (BUG A): the timeline clip block's remember key for the
     * thumbnail FILE list — identity + window + the thumbnail GENERATION
     * revision. The revision is bumped every time an async generation
     * lands (split halves, relink, restore regeneration), so the cached
     * file list invalidates and the block re-reads the directory the
     * moment the files are ready.
     *
     * Pure — pinned by ThumbInvalidationTest (revision sensitivity + the
     * identity/window parts).
     */
    fun rememberKey(clip: Clip, thumbRevision: Int): Array<Any> =
        arrayOf(clip.id, clip.trimStartMs, clip.trimEndMs, thumbRevision)
}
