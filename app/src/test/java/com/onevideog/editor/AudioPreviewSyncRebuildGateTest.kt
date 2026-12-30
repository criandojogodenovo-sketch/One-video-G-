package com.onevideog.editor.editor

import com.onevideog.editor.data.AudioClipItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.10.0 (BUG B — owner reproduction: play with an audio track -> apply
 * Desfoque/curves/camera -> video BUFFERING with the target frozen ->
 * 12 audio re-seeks in 4 s, targetMs=2403 fixed; one documented re-seek at
 * drift=122 ms < DRIFT_CORRECT_MS=150 ms via the rebuild path).
 *
 * Contract under test: while the preview video pipeline is NOT READY
 * (`videoReady = false`), the audio sync decision HOLDS —
 *  - the audible player PAUSES;
 *  - NO re-seek (the drift corrector must not chase a frozen target);
 *  - NO window rebuild (deferred until READY);
 *  - no AUDIO_SYNC spam (driftMs null);
 * and the first decision AFTER READY (`videoReady = true`) resumes the clip
 * synchronized in ONE pass (seek + play).
 *
 * RED→GREEN: written against the un-gated decide(); the hold assertions fail
 * before the gate exists (the re-seek storm) and pass after.
 */
class AudioPreviewSyncRebuildGateTest {

    private fun clip(
        startMs: Long = 0,
        trimStart: Long = 0,
        trimEnd: Long = 30_000,
        loop: Boolean = false,
    ) = AudioClipItem(
        id = "a",
        uri = "content://audio",
        displayName = "d",
        sourceDurationMs = 60_000,
        startMs = startMs,
        trimStartMs = trimStart,
        trimEndMs = trimEnd,
        loop = loop,
    )

    private fun snapshot(
        positionMs: Long,
        clip: AudioClipItem = clip(),
        isPlaying: Boolean = false,
    ) = AudioPreviewSync.PlayerSnapshot(
        windowSignature = AudioPreviewSync.windowSignatureOf(clip),
        positionMs = positionMs,
        isPlaying = isPlaying,
    )

    @Test
    fun `video not READY holds the audio - no re-seek while drift grows`() {
        // The device case: video frozen at 2403, the audio still playing and
        // drifting 400 ms past the frozen target.
        val decision = AudioPreviewSync.decide(
            clip(), 2_403L, videoDurationMs = 60_000,
            playing = true,
            snapshot = snapshot(2_803L, isPlaying = true),
            videoReady = false,
        )
        assertNull(decision.seekToMs)     // the re-seek storm is suppressed
        assertFalse(decision.rebuildWindow)
        assertEquals(false, decision.play) // PAUSED until READY
        assertNull(decision.driftMs)      // no AUDIO_SYNC spam from the hold
    }

    @Test
    fun `video not READY defers the window rebuild of an edited clip`() {
        val edited = clip(trimStart = 5_000)
        val decision = AudioPreviewSync.decide(
            edited, 10_000L, 60_000, playing = true,
            snapshot = snapshot(10_000L, clip = clip(), isPlaying = true),
            videoReady = false,
        )
        assertFalse(decision.rebuildWindow) // deferred until READY
        assertNull(decision.seekToMs)
        assertEquals(false, decision.play)
    }

    @Test
    fun `documented sub-threshold re-seek (122ms via rebuild) is held too`() {
        // Device evidence: a re-seek fired at drift=122 ms (< 150 ms) through
        // the rebuild path while the video was frozen. The hold suppresses
        // even that path.
        val edited = clip(trimStart = 5_000)
        val decision = AudioPreviewSync.decide(
            edited, 10_122L, 60_000, playing = true,
            snapshot = snapshot(10_000L, clip = clip(), isPlaying = true),
            videoReady = false,
        )
        assertNull(decision.seekToMs)
        assertFalse(decision.rebuildWindow)
    }

    @Test
    fun `first decision after READY resumes synchronized in one pass`() {
        // After the rebuild lands the (held) audio is 800 ms behind the
        // frozen playhead 2403: ONE decision must seek and resume.
        val decision = AudioPreviewSync.decide(
            clip(), 2_403L, 60_000,
            playing = true,
            snapshot = snapshot(1_603L, isPlaying = false),
            videoReady = true,
        )
        assertEquals(2_403L, decision.seekToMs)
        assertEquals(true, decision.play)
    }

    @Test
    fun `videoReady default keeps the pre-v0_10 contract`() {
        // Existing callers without the gate behave exactly as before.
        val corrected = AudioPreviewSync.decide(
            clip(), 20_000L, 60_000, true,
            snapshot(20_151L, isPlaying = true),
        )
        assertEquals(20_000L, corrected.seekToMs)

        val held = AudioPreviewSync.decide(
            clip(), 20_000L, 60_000, true,
            snapshot(20_151L, isPlaying = true),
            videoReady = false,
        )
        assertNull(held.seekToMs)
        assertEquals(false, held.play)
    }

    @Test
    fun `outside the clip window the hold still pauses without seeking`() {
        // Before the clip start while NOT ready: pause if audible, no seek.
        val decision = AudioPreviewSync.decide(
            clip(startMs = 5_000), 1_000L, 60_000, true,
            snapshot(0L, isPlaying = true),
            videoReady = false,
        )
        assertNull(decision.seekToMs)
        assertEquals(false, decision.play)
    }

    @Test
    fun `fresh player while not ready creates no seek and no play order`() {
        val decision = AudioPreviewSync.decide(
            clip(), 4_000L, 60_000, playing = true, snapshot = null,
            videoReady = false,
        )
        assertNull(decision.seekToMs)
        assertNull(decision.play)
        assertFalse(decision.rebuildWindow)
        assertTrue(decision.driftMs == null)
    }
}
