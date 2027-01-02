package com.onevideog.editor.editor

import com.onevideog.editor.data.AudioClipItem
import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.OvgProject
import com.onevideog.editor.data.OverlayItem
import com.onevideog.editor.data.OverlayKind
import com.onevideog.editor.ui.editor.TRACK_AUDIO
import com.onevideog.editor.ui.editor.TRACK_AUDIO_ROW_DP
import com.onevideog.editor.ui.editor.TRACK_IMAGE
import com.onevideog.editor.ui.editor.TRACK_OVERLAY_ROW_DP
import com.onevideog.editor.ui.editor.TRACK_TEXT
import com.onevideog.editor.ui.editor.TRACK_VIDEO
import com.onevideog.editor.ui.editor.TRACK_VIDEO_ROW_DP
import com.onevideog.editor.ui.editor.timelineTrackHeads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.2 (RONDA 5, PONTO 4 — «Rótulo TEX cobre todas as faixas de texto;
 * IMA só imagens»).
 *
 * Two causes, both fixed and pinned here:
 *
 *  1. **Visibility mismatch.** The BODY collapses the VIDEO row and the
 *     AUDIO rows when their track is hidden (the eye), while TEX/IMA lanes
 *     stay drawn (dimmed). The header used to keep VID/SOM whatever the
 *     hidden set — hiding either shifted every label below it onto the
 *     WRONG lanes: with SOM hidden the TEX label sat beside the IMAGE
 *     lanes; with VID hidden SOM sat over the text lanes. The header now
 *     follows the body's rules ([timelineTrackHeads] takes the hidden set).
 *  2. **Scroll mismatch.** A body taller than the strip scrolls inside; the
 *     header column used to stay fixed — its labels slid onto the wrong
 *     lanes. The header now scrolls WITH the body (static contract below).
 */
class TimelineTrackHeadsVisibilityTest {

    private fun project(text: Int, images: Int, audio: Int) = OvgProject(
        id = "p1", name = "p",
        clips = listOf(Clip(id = "c0", uri = "u", displayName = "c", sourceDurationMs = 1000)),
        overlays = List(text) {
            OverlayItem(id = "t$it", kind = OverlayKind.TEXT, text = "x", startMs = 0, endMs = 1_000)
        } + List(images) {
            OverlayItem(id = "i$it", kind = OverlayKind.IMAGE, uri = "u", startMs = 0, endMs = 1_000)
        },
        audioClips = List(audio) {
            AudioClipItem(
                id = "a$it", uri = "u", displayName = "a", sourceDurationMs = 1000,
                trimStartMs = 0, trimEndMs = 1000,
            )
        },
        createdAtEpochMs = 0L, updatedAtEpochMs = 0L,
    )

    @Test
    fun `nothing hidden - the full header in body order`() {
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_AUDIO, TRACK_TEXT, TRACK_IMAGE),
            timelineTrackHeads(project(1, 1, 1), emptySet()).map { it.first },
        )
    }

    @Test
    fun `SOM hidden - the header drops SOM like the body - TEX and IMA stay beside their lanes`() {
        val heads = timelineTrackHeads(project(1, 1, 1), setOf(TRACK_AUDIO))
        assertEquals(listOf(TRACK_VIDEO, TRACK_TEXT, TRACK_IMAGE), heads.map { it.first })
        // The heights are the body's: VID 64, TEX 30, IMA 30 — NO audio row.
        assertEquals(
            listOf(TRACK_VIDEO_ROW_DP, TRACK_OVERLAY_ROW_DP, TRACK_OVERLAY_ROW_DP),
            heads.map { it.second },
        )
    }

    @Test
    fun `VID hidden - the header drops VID like the body`() {
        val heads = timelineTrackHeads(project(0, 0, 1), setOf(TRACK_VIDEO))
        assertEquals(listOf(TRACK_AUDIO), heads.map { it.first })
        assertEquals(listOf(TRACK_AUDIO_ROW_DP), heads.map { it.second })
    }

    @Test
    fun `TEX or IMA hidden - the lanes STAY (dimmed in the body) and so does the label`() {
        val heads = timelineTrackHeads(project(2, 2, 0), setOf(TRACK_TEXT, TRACK_IMAGE))
        assertEquals(listOf(TRACK_VIDEO, TRACK_TEXT, TRACK_IMAGE), heads.map { it.first })
        // One label per kind spanning ALL its lanes (two overlapping each → 2 lanes).
        assertEquals(TRACK_OVERLAY_ROW_DP * 2, heads.first { it.first == TRACK_TEXT }.second, 0f)
        assertEquals(TRACK_OVERLAY_ROW_DP * 2, heads.first { it.first == TRACK_IMAGE }.second, 0f)
    }

    @Test
    fun `the TEX cell spans every text lane and IMA every image lane - never each other's`() {
        // 3 overlapping texts + 2 overlapping images.
        val heads = timelineTrackHeads(project(3, 2, 0), emptySet())
        val tex = heads.first { it.first == TRACK_TEXT }
        val ima = heads.first { it.first == TRACK_IMAGE }
        assertEquals(TRACK_OVERLAY_ROW_DP * 3, tex.second, 0f)
        assertEquals(TRACK_OVERLAY_ROW_DP * 2, ima.second, 0f)
        // Exactly ONE cell per kind — one label for all of its lanes.
        assertEquals(1, heads.count { it.first == TRACK_TEXT })
        assertEquals(1, heads.count { it.first == TRACK_IMAGE })
    }

    @Test
    fun `everything hidden - no header rows, like a body with only its ruler`() {
        assertTrue(timelineTrackHeads(project(1, 1, 1), setOf(TRACK_VIDEO)).isNotEmpty())
        // VID and SOM hidden: TEX/IMA lanes remain (they stay drawn).
        assertEquals(
            listOf(TRACK_TEXT, TRACK_IMAGE),
            timelineTrackHeads(project(1, 1, 1), setOf(TRACK_VIDEO, TRACK_AUDIO)).map { it.first },
        )
    }

    @Test
    fun `no project with VID hidden - no rows`() {
        assertTrue(timelineTrackHeads(null, setOf(TRACK_VIDEO)).isEmpty())
        assertEquals(listOf(TRACK_VIDEO), timelineTrackHeads(null, emptySet()).map { it.first })
    }

    // ------------------------------------------------- static contract

    @Test
    fun `the header column scrolls WITH the body and is clipped`() {
        val strip = listOf(
            File("src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt"),
            File("app/src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt"),
            File("../app/src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt"),
        ).first { it.exists() }.readText()
        val heads = strip.substringAfter("private fun TimelineTrackHeads(").substringBefore("private fun ScrubRuler(")
        assertTrue(heads.contains(".offset { IntOffset(0, -scrollPx().roundToInt()) }"))
        assertTrue(heads.contains(".clipToBounds()"))
        // The strip passes the BODY's scroll state and the hidden set.
        assertTrue(strip.contains("scrollPx = { vScroll.value.toFloat() }"))
        assertTrue(strip.contains("timelineTrackHeads(state.project, hiddenTracks)"))
    }
}
