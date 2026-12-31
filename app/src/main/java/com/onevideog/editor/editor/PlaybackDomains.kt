package com.onevideog.editor.editor

import com.onevideog.editor.data.Clip

/**
 * v0.11.1 (BUG 8 — «vídeo parece encurtado ao editar»): the TWO time domains
 * of the preview player vs the timeline, written once.
 *
 *  - TIMELINE/OUTPUT domain (ms of the composed project — what the timeline
 *    draws, the export plays and ProjectMath sums): a clip contributes
 *    [Clip.effectiveDurationMs] (window / speed, ramp-aware via
 *    [SpeedRampPlanner.outputDurationMs]).
 *  - PLAYER domain (ms of the CLIPPED media item): the preview prepares the
 *    item with `MediaItem.ClippingConfiguration(trimStart..trimEnd)` and
 *    applies speed as a PLAYBACK PARAMETER (`Player.setPlaybackSpeed`) — so
 *    `Player.currentPosition` walks the SOURCE window
 *    [trimStartMs, trimEndMs] whatever the speed. Seeks inside the item and
 *    the end-of-clip threshold of the frame publisher must live in THIS
 *    domain.
 *
 * The bug: the publisher and the seek clamps used the OUTPUT duration as if
 * it were the player domain. With speed 2x the threshold fired at HALF the
 * source window (the clip visibly jumped to the next one early — "vídeo
 * encurtado"); with speed 0.5x the threshold was unreachable, the item hit
 * its natural end (STATE_ENDED) and playback STOPPED mid-project. Timeline,
 * preview and export durations now agree by construction:
 *  - timeline == export: both sum [SpeedRampPlanner.outputDurationMs]
 *    (CompositionFactoryTest locks the plan).
 *  - preview: plays every clip for its WHOLE source window (threshold
 *    [clipEndPlayerMs]) at the ramp-aware speed — the output footprint each
 *    clip occupies on the timeline.
 *
 * Pure — JVM-tested by PlaybackDomainsTest.
 */
object PlaybackDomains {

    /**
     * The end of [clip]'s window in the PLAYER domain (SOURCE ms since the
     * clipped item's start) — the threshold at which the frame publisher
     * advances to the next clip, and the clamp for seeks into the item.
     * Ramp-aware by construction: the window is the same for any segment
     * speed (the player walks it at the segment's playbackSpeed).
     */
    fun clipEndPlayerMs(clip: Clip): Long =
        (clip.trimEndMs - clip.trimStartMs).coerceAtLeast(0L)

    /** Clamp of an item-local seek position into the player domain. */
    fun clampItemPositionMs(clip: Clip, positionMs: Long): Long =
        positionMs.coerceIn(0L, clipEndPlayerMs(clip))
}
