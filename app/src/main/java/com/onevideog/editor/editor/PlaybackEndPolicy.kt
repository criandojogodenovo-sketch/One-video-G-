package com.onevideog.editor.editor

/**
 * v0.12.1 (RONDA 4, PONTO 5 — «ver o preview preto no fim do vídeo») —
 * where the playhead PARKS when playback reaches the end.
 *
 * Parking at the EXACT duration parks the player at its TERMINAL
 * position: the last "position" of an item has no decodable frame to show
 * on several decoder/surface combinations (the seek clamps into the end
 * of the clip's source window and the surface has no frame to render) —
 * the preview turns BLACK (the stage behind the surface is black, and
 * the overlays' draw gate hides them when the player is not rendering).
 *
 * The policy: park a HAIR before the end — a real, decodable frame —
 * and the stage keeps showing the final image. 12 ms is sub-frame at
 * 24–60 fps (inside one frame even at 60) and is INSIDE the end-of-clip
 * threshold the publisher already uses (40 ms), so the end detection
 * itself is unchanged.
 *
 * The replay path is untouched: a PLAY request on an ENDED player
 * restarts from 0 (the v0.3.0 fix) — [parkPositionMs] only changes where
 * the playhead SITS while paused at the end.
 */
object PlaybackEndPolicy {

    /** Sub-frame park distance from the end (ms). */
    const val PARK_EPSILON_MS = 12L

    /**
     * The parked playhead position for a project of [durationMs]: a real
     * frame just before the end (0 for empty/short projects — never
     * negative, never beyond the duration).
     */
    fun parkPositionMs(durationMs: Long): Long =
        (durationMs - PARK_EPSILON_MS).coerceAtLeast(0L)
}
