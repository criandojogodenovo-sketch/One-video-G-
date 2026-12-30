package com.onevideog.editor.editor

import com.onevideog.editor.data.Clip
import java.io.File
import kotlin.math.ceil

/**
 * v0.10.1 (PARTE 3) — the timeline thumbnail FILE contract, pure.
 *
 * Thumbnails live as `${clip.id}_$i.jpg` where i is the OUTPUT-TIMELINE
 * cell index (one cell per [ThumbStripMath.THUMB_INTERVAL_MS] of the clip's
 * OUTPUT duration — after trim, speed and ramps — the SAME time the ruler
 * shows at the cell's left edge). Count = [ThumbStripMath.cellCount] of the
 * output duration, capped at [MediaImporter.MAX_THUMBS_PER_CLIP] — the same
 * formula [MediaImporter.generateThumbnails] writes with.
 *
 * Consequences this object enforces (unchanged from v0.10.0):
 *  - a clip whose window SHRANK (trim, or the first half of a split) must
 *    not keep a stale tail of old-window frames ([sweep] removes them);
 *  - a clip with a NEW id (the second half of a split) simply has no files
 *    yet — the ViewModel regenerates them after the split, exactly like
 *    relinkClip does.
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
     * [clip]'s current window — the sweep's freshness threshold. v0.10.1
     * (PARTE 3): OUTPUT-duration cells (trim/speed/ramp aware — the ruler's
     * time), 1 per 2 s, cap raised from the old 8 to the reasonable 300
     * (a 10-minute clip's full strip).
     */
    fun expectedCount(clip: Clip): Int =
        ThumbStripMath.cellCount(SpeedRampPlanner.outputDurationMs(clip))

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
