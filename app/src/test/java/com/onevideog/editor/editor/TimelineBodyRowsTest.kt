package com.onevideog.editor.editor

import com.onevideog.editor.data.AudioClipItem
import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.OvgProject
import com.onevideog.editor.data.OverlayItem
import com.onevideog.editor.data.OverlayKind
import com.onevideog.editor.ui.editor.TRACK_ADD_AUDIO
import com.onevideog.editor.ui.editor.TRACK_ADD_AUDIO_ROW_DP
import com.onevideog.editor.ui.editor.TRACK_AUDIO
import com.onevideog.editor.ui.editor.TRACK_AUDIO_ROW_DP
import com.onevideog.editor.ui.editor.TRACK_IMAGE
import com.onevideog.editor.ui.editor.TRACK_OVERLAY_ROW_DP
import com.onevideog.editor.ui.editor.TRACK_TEXT
import com.onevideog.editor.ui.editor.TRACK_VIDEO
import com.onevideog.editor.ui.editor.TRACK_VIDEO_ROW_DP
import com.onevideog.editor.ui.editor.timelineBodyRows
import com.onevideog.editor.ui.editor.timelineTrackHeads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.3 (RONDA 6, PONTO 2 — «a linha "+ Adicionar faixa de áudio" falta em
 * timelineTrackHeads e na altura, o que desalinha os rótulos e esconde
 * faixas. Incluí-la. … Testar com 3 textos + 2 imagens + áudio, e garantir
 * que a última faixa fica visível»).
 *
 * The rows the strip's header and height consume are the track heads PLUS
 * the hint row the body draws when the project has no audio
 * ([timelineBodyRows]). Before, the hint row was invisible to both: the
 * strip was one row shorter than its content, the TEX/IMA labels sat one row
 * above their lanes and the last lane needed a scroll to be seen.
 */
class TimelineBodyRowsTest {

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

    private fun contentHeightDp(rows: List<Pair<String, Float>>): Float =
        EditorLayout.TIMELINE_RULER_DP + rows.sumOf { it.second.toDouble() }.toFloat()

    private fun laneTopDp(rows: List<Pair<String, Float>>, name: String): Float =
        EditorLayout.TIMELINE_RULER_DP +
            rows.takeWhile { it.first != name }.sumOf { it.second.toDouble() }.toFloat()

    // ------------------------------------------- 3 texts + 2 images + audio

    @Test
    fun `3 texts + 2 images + audio - the rows are the body's order and cover every lane`() {
        val rows = timelineBodyRows(timelineTrackHeads(project(3, 2, 1), emptySet()), project(3, 2, 1))
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_AUDIO, TRACK_TEXT, TRACK_IMAGE),
            rows.map { it.first },
        )
        assertEquals(
            listOf(
                TRACK_VIDEO_ROW_DP,
                TRACK_AUDIO_ROW_DP,
                TRACK_OVERLAY_ROW_DP * 3,
                TRACK_OVERLAY_ROW_DP * 2,
            ),
            rows.map { it.second },
        )
        // No audio hint when the project HAS audio.
        assertFalse(rows.any { it.first == TRACK_ADD_AUDIO })
    }

    @Test
    fun `3 texts + 2 images + audio - the last lane is fully visible at the end of the scroll`() {
        val rows = timelineBodyRows(timelineTrackHeads(project(3, 2, 1), emptySet()), project(3, 2, 1))
        val content = contentHeightDp(rows)
        val strip = EditorLayout.timelineHeightDp(rows.map { it.second })
        assertEquals(26f + 64f + 38f + 90f + 60f, content, 0.001f)
        // Taller than the compact cap: it scrolls inside.
        assertEquals(EditorLayout.TIMELINE_COMPACT_MAX_DP, strip, 0.001f)
        assertTrue(content > strip)
        // At the end of the scroll the content's bottom edge meets the
        // viewport's — the last lane (IMA) is entirely inside.
        val maxScroll = content - strip
        val imaTop = laneTopDp(rows, TRACK_IMAGE)
        val imaBottom = content
        assertTrue("last lane top $imaTop", imaTop - maxScroll >= 0f)
        assertTrue("last lane bottom $imaBottom", imaBottom - maxScroll <= strip + 0.001f)
        // Nothing below the last lane could cover it: it ends the content.
        assertEquals(imaBottom, content, 0.001f)
    }

    // --------------------------------------------------- without audio

    @Test
    fun `no audio - the add-audio hint row is included between SOM's place and the text lanes`() {
        val p = project(3, 2, 0)
        val rows = timelineBodyRows(timelineTrackHeads(p, emptySet()), p)
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_ADD_AUDIO, TRACK_TEXT, TRACK_IMAGE),
            rows.map { it.first },
        )
        assertEquals(TRACK_ADD_AUDIO_ROW_DP, rows.first { it.first == TRACK_ADD_AUDIO }.second, 0f)
        assertEquals(26f + 64f + 36f + 90f + 60f, contentHeightDp(rows), 0.001f)
    }

    @Test
    fun `no audio - the OLD height was one row short, which is the misalignment this fixes`() {
        val p = project(3, 2, 0)
        val heads = timelineTrackHeads(p, emptySet())
        val rows = timelineBodyRows(heads, p)
        val oldStrip = EditorLayout.timelineHeightDp(heads.map { it.second })
        val newStrip = EditorLayout.timelineHeightDp(rows.map { it.second })
        // The body was a hint-row taller than the strip said: the TEX label
        // sat TRACK_ADD_AUDIO_ROW_DP above the first text lane, and the last
        // lane was pushed below the fold. (Under the compact cap the strip
        // grows by exactly the row; above it the extra row scrolls.)
        val small = project(1, 0, 0)
        val smallRows = timelineBodyRows(timelineTrackHeads(small, emptySet()), small)
        val smallNew = EditorLayout.timelineHeightDp(smallRows.map { it.second })
        assertTrue(smallNew < EditorLayout.TIMELINE_COMPACT_MAX_DP)
        assertEquals(
            smallNew - TRACK_ADD_AUDIO_ROW_DP,
            EditorLayout.timelineHeightDp(timelineTrackHeads(small, emptySet()).map { it.second }),
            0.001f,
        )
        assertEquals(EditorLayout.TIMELINE_COMPACT_MAX_DP, newStrip, 0.001f)
        assertEquals(EditorLayout.TIMELINE_COMPACT_MAX_DP, oldStrip, 0.001f)
        assertEquals(laneTopDp(rows, TRACK_TEXT), laneTopDp(heads, TRACK_TEXT) + TRACK_ADD_AUDIO_ROW_DP, 0.001f)
        // With the row counted, the labels sit exactly on their lanes: the
        // header consumes the SAME rows as the body (heights included).
        assertEquals(laneTopDp(rows, TRACK_IMAGE), 26f + 64f + 36f + 90f, 0.001f)
    }

    @Test
    fun `no audio and no overlay lanes - the hint closes the rows`() {
        val p = project(0, 0, 0)
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_ADD_AUDIO),
            timelineBodyRows(timelineTrackHeads(p, emptySet()), p).map { it.first },
        )
        assertEquals(90f + TRACK_ADD_AUDIO_ROW_DP, EditorLayout.timelineHeightDp(
            timelineBodyRows(timelineTrackHeads(p, emptySet()), p).map { it.second },
        ), 0.001f)
    }

    @Test
    fun `no audio with the video hidden - the hint comes before the text lanes, as the body draws it`() {
        val p = project(3, 2, 0)
        val rows = timelineBodyRows(timelineTrackHeads(p, setOf(TRACK_VIDEO)), p)
        assertEquals(listOf(TRACK_ADD_AUDIO, TRACK_TEXT, TRACK_IMAGE), rows.map { it.first })
    }

    @Test
    fun `no audio with every track hidden - the body still draws the hint, so the rows have it`() {
        val p = project(0, 0, 0)
        assertEquals(
            listOf(TRACK_ADD_AUDIO),
            timelineBodyRows(timelineTrackHeads(p, setOf(TRACK_VIDEO)), p).map { it.first },
        )
    }

    @Test
    fun `a project with audio, or no project at all, keeps the heads untouched`() {
        val withAudio = project(1, 1, 1)
        assertEquals(timelineTrackHeads(withAudio, emptySet()), timelineBodyRows(timelineTrackHeads(withAudio, emptySet()), withAudio))
        val heads = listOf(TRACK_VIDEO to TRACK_VIDEO_ROW_DP)
        assertEquals(heads, timelineBodyRows(heads, null))
    }

    @Test
    fun `the hint row height is a fixed touch-friendly row`() {
        assertEquals(36f, TRACK_ADD_AUDIO_ROW_DP, 0f)
        assertTrue(TRACK_ADD_AUDIO_ROW_DP >= TRACK_OVERLAY_ROW_DP)
    }
}
