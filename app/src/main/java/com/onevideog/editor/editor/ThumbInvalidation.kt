package com.onevideog.editor.editor

import com.onevideog.editor.data.OvgProject

/**
 * v0.10.0 (BUG A): which clips' THUMBNAIL FILES are stale after a project
 * state restore (undo/redo), pure.
 *
 * Thumbnail files live as `${clip.id}_i.jpg`, sampled over the clip's
 * CURRENT trimmed window (and its CURRENT source uri) — the same id's
 * files are OVERWRITTEN IN PLACE whenever a generation runs. A state
 * restore (undo/redo) can therefore bring back a clip whose id has files
 * sampled for the OTHER state:
 *  - undo/redo of a SPLIT — the first half keeps the original id and
 *    re-samples its files over the narrower window, so restoring the full
 *    window (or re-entering the split) shows the wrong frames;
 *  - undo/redo of a TRIM — same mechanism;
 *  - undo/redo of a RELINK — the id's files now hold frames from the new
 *    source while the restored clip points at the old one.
 *
 * Those clips must be REGENERATED. Ids that only arrive in (or only leave)
 * the restored state are never stale: an arriving clip's files were
 * generated for itself (e.g. the split's second half), and a leaving
 * clip's files simply leave with it.
 *
 * Pure — JVM-tested by ThumbInvalidationTest.
 */
object ThumbInvalidation {

    /**
     * Clip ids whose (uri, trimStart, trimEnd) differs between the state
     * being left ([before]) and the restored state ([after]) — i.e. whose
     * on-disk thumbnails were generated for a different window/source.
     */
    fun clipsNeedingRegeneration(before: OvgProject?, after: OvgProject?): Set<String> {
        if (before == null || after == null) return emptySet()
        val beforeClips = before.clips.associateBy { it.id }
        val stale = mutableSetOf<String>()
        for (clip in after.clips) {
            val old = beforeClips[clip.id] ?: continue
            if (old.uri != clip.uri ||
                old.trimStartMs != clip.trimStartMs ||
                old.trimEndMs != clip.trimEndMs
            ) {
                stale += clip.id
            }
        }
        return stale
    }
}
