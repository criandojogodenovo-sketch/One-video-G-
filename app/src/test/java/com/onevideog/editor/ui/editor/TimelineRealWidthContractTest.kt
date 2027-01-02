package com.onevideog.editor.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.2 (RONDA 5, PONTO 1 — «VÍDEO ENCURTADO: em TimelineStrip o conteúdo
 * fica limitado à largura do viewport») — the REAL-WIDTH contract of the
 * timeline, asserted as a static source contract (the repository's
 * technique: TrimHandleSelectionGateTest, ThemeVignetteContractTest).
 *
 * RED on the pre-fix tree: the content Column was measured inside the
 * viewport's constraints (no `wrapContentWidth(unbounded = true)`), the
 * ruler/track widths were `.width(...)` under those constraints (honouring
 * the viewport's maximum), and the audio/overlay lanes were
 * `fillMaxWidth()` — i.e. exactly the viewport's width. GREEN after:
 *
 *  1. the content Column measures UNBOUNDED (`wrapContentWidth(unbounded =
 *     true)` OUTSIDE the vertical scroll);
 *  2. the viewport Box clips (only the part under the viewport is drawn
 *     and touched);
 *  3. the ruler, the video track and every lane measure the SAME pure
 *     width — [com.onevideog.editor.editor.TimelineViewMath.contentWidthPx]
 *     — and nothing still asks for the viewport's width;
 *  4. the content is panned under the fixed-centre playhead by the
 *     unchanged offset ([TimelineViewMath.contentPanPx]).
 */
class TimelineRealWidthContractTest {

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    private val strip by lazy {
        source("src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt")
    }
    private val tracks by lazy {
        source("src/main/java/com/onevideog/editor/ui/editor/TimelineTracks.kt")
    }

    @Test
    fun `the content Column measures UNBOUNDED - outside the vertical scroll`() {
        val column = strip.substringAfter(") {\n                Column(").substringBefore("ScrubRuler(")
        val unbounded = column.indexOf(".wrapContentWidth(unbounded = true")
        val scroll = column.indexOf(".verticalScroll(vScroll)")
        assertTrue("the content Column must measure with wrapContentWidth(unbounded = true)", unbounded >= 0)
        assertTrue(
            "wrapContentWidth(unbounded) must wrap the WHOLE content — it has to precede the scroll",
            scroll > unbounded,
        )
        // The pan stays: the content is offset under the fixed-centre playhead.
        assertTrue(column.contains("IntOffset(contentPanPx().roundToInt(), 0)"))
    }

    @Test
    fun `the viewport clips the wider-than-phone content`() {
        val viewport = strip.substringAfter(".weight(1f)").substringBefore(".pointerInput(scale.zoom")
        assertTrue("the viewport Box must clipToBounds()", viewport.contains(".clipToBounds()"))
    }

    @Test
    fun `the ruler measures the pure real width - not the viewport`() {
        val ruler = strip.substringAfter("private fun ScrubRuler(")
        assertTrue(
            "the ruler width must come from TimelineViewMath.contentWidthPx",
            ruler.contains("TimelineViewMath.contentWidthPx(spanMs, scale).toDp()"),
        )
        // The raw time→px of the trailing space is gone from the ruler: one
        // definition of the content width (the pure helper).
        assertTrue(!ruler.contains("scale.timeToPx(spanMs + 4_000L)"))
    }

    @Test
    fun `the video track and every lane measure the same real width`() {
        val body = strip.substringAfter("val contentWidthDp = with(density) {")
            .substringBefore("The FIXED-CENTRE playhead")
        assertTrue(
            "the strip computes the real width through the pure helper",
            strip.contains("TimelineViewMath.contentWidthPx(spanMs, scale).toDp()"),
        )
        // Video track box: the fixed row height, then the real width.
        val track = body.substringAfter("if (TRACK_VIDEO !in hidden) Box(").substringBefore("project.clips.forEachIndexed")
        assertTrue(track.contains(".height(TRACK_VIDEO_ROW_DP.dp)"))
        assertTrue(track.contains(".width(contentWidthDp)"))
        // One audio lane box + the overlay lanes receive the same width.
        assertEquals(1, Regex("""Box\(modifier = Modifier\.width\(contentWidthDp\)\)""").findAll(body).count())
        // The audio row call + the TWO overlay lane groups (text, image).
        assertEquals(3, Regex("""contentWidthDp = contentWidthDp,""").findAll(body).count())
        // No lane/row in the body still asks for the viewport's width.
        assertTrue(
            "no fillMaxWidth() lane in the timeline body — it would be the viewport's width again",
            !Regex("""Box\(modifier = Modifier\.fillMaxWidth\(\)\)""").containsMatchIn(body),
        )
    }

    @Test
    fun `the audio row and the overlay lanes take the real width`() {
        val row = tracks.substringAfter("internal fun AudioTrackRow(").substringBefore("internal fun OverlayTrackLanes(")
        assertTrue(row.contains("contentWidthDp: androidx.compose.ui.unit.Dp"))
        assertTrue(row.contains("Modifier.width(contentWidthDp)"))
        val lanes = tracks.substringAfter("internal fun OverlayTrackLanes(")
        assertTrue(lanes.contains("contentWidthDp: androidx.compose.ui.unit.Dp"))
        assertTrue(lanes.contains("Modifier.width(contentWidthDp)"))
    }
}
