package com.onevideog.editor.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.3 (RONDA 6, PONTO 2 — «o arrasto vertical tem de fazer scroll em
 * qualquer ponto (espaço vazio, barras, régua, cabeçalhos); horizontal
 * continua a percorrer o tempo. Bloquear o eixo no início do gesto»).
 *
 * The static contract of the timeline strip — RED on the pre-fix tree: the
 * strip's root Row had no pointer handling at all (the vertical scroll lived
 * on the content Column only, so it lost every drag a child claimed, and
 * never saw the header column); no axis was ever chosen; the "+ Adicionar
 * faixa de áudio" row had no fixed height and was unknown to the header and
 * to the strip height.
 */
class TimelineScrollContractTest {

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    private val strip by lazy { source("src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt") }

    @Test
    fun `the strip ROOT carries the axis lock - so the header, the ruler and empty space are covered`() {
        val root = strip.substringAfter("val axisLockDecay = rememberSplineBasedDecay<Float>()")
            .substringBefore("TimelineTrackHeads(")
        // The Row is the root of the strip (header + viewport are its children).
        assertTrue(root.contains("Row("))
        assertTrue(root.contains(".height(timelineHeightDp.dp)"))
        assertTrue(root.contains(".pointerInput(vScroll, axisLockDecay) {"))
        assertTrue(root.contains("detectTimelineAxisLock("))
        // The content Column keeps its scroll state — the lock drives the same state.
        assertTrue(strip.contains(".verticalScroll(vScroll)"))
    }

    @Test
    fun `the lock watches the INITIAL pass and consumes only a VERTICAL drag`() {
        val detector = strip.substringAfter("PointerInputScope.detectTimelineAxisLock(")
            .substringBefore("private suspend fun flingTimeline(")
        // Initial = the strip sees every move BEFORE its children.
        assertTrue(detector.contains("awaitPointerEvent(PointerEventPass.Initial)"))
        // The axis is decided by the pure lock…
        assertTrue(detector.contains("val axis = lock.onMove("))
        // …and the consumption is guarded by the VERTICAL axis.
        val consumeIndex = detector.indexOf("change.consume()")
        val guardIndex = detector.lastIndexOf("if (axis == TimelineAxisLock.Axis.VERTICAL) {", consumeIndex)
        assertTrue("the consume must sit inside the VERTICAL guard", guardIndex >= 0)
        assertEquals(1, Regex("""change\.consume\(\)""").findAll(detector).count())
        // The scroll follows the finger through the shared ScrollState.
        assertTrue(detector.contains("scroll.dispatchRawDelta(lock.scrollDeltaFor(change.position.y - last.y))"))
        // A fling needs the VERTICAL axis and the platform's minimum velocity.
        assertTrue(detector.contains("lock.shouldFling(velocity, minFlingVelocity)"))
        // …with the platform's minimum fling velocity, read at the call site.
        assertTrue(strip.contains("scaledMinimumFlingVelocity"))
    }

    @Test
    fun `horizontal keeps panning the time - the viewport pan detector is untouched`() {
        val viewport = strip.substringAfter(".pointerInput(scale.zoom, density.density, durationMs)")
            .substringBefore("val contentWidthDp")
        assertTrue(viewport.contains("viewModel.scrubTo(s.drag(dragAmount.x))"))
        assertTrue(viewport.contains("viewModel.beginScrub("))
        assertTrue(viewport.contains("viewModel.endScrub("))
        // And it never claims the vertical axis itself (the lock does).
        assertFalse(viewport.contains("dragAmount.y"))
    }

    @Test
    fun `the header and the height consume the BODY rows - heads plus the add-audio hint`() {
        // The track heads function (unchanged, pinned by its own tests)…
        assertTrue(strip.contains("timelineTrackHeads(state.project, hiddenTracks)"))
        // …grow into the strip's trackHeads — the body rows…
        assertTrue(strip.contains("val trackHeads = remember(trackHeadRows, state.project?.audioClips) {"))
        assertTrue(strip.contains("timelineBodyRows(trackHeadRows, state.project)"))
        // …which feed BOTH the header and the height (the height contract of
        // EditorLayoutTest reads this very expression).
        assertTrue(strip.contains(".timelineHeightDp(trackHeads.map { it.second }, videoRowVisible = TRACK_VIDEO !in hiddenTracks)"))
        val headsCall = strip.substringAfter("TimelineTrackHeads(").substringBefore("Box(")
        assertTrue(headsCall.contains("heads = trackHeads,"))
        assertTrue(headsCall.contains("onAddAudio = onAddAudio,"))
    }

    @Test
    fun `the add-audio hint row has a FIXED height and a header cell of the same height`() {
        val bodyHint = strip.substringAfter("if (project.audioClips.isEmpty()) {").substringBefore("OverlayTrackLanes(")
        assertTrue(bodyHint.contains(".height(TRACK_ADD_AUDIO_ROW_DP.dp)"))
        assertTrue(bodyHint.contains(".clickable(onClick = onAddAudio)"))
        // The header renders a cell for the hint (no eye) that adds an audio track.
        val header = strip.substringAfter("private fun TimelineTrackHeads(").substringBefore("private fun ScrubRuler(")
        assertTrue(header.contains("if (name == TRACK_ADD_AUDIO) {"))
        assertTrue(header.contains("IconButton(onClick = onAddAudio"))
        // One height constant for both.
        assertEquals("internal const val TRACK_ADD_AUDIO_ROW_DP = 36f", Regex("""internal const val TRACK_ADD_AUDIO_ROW_DP = [0-9.]+f""").find(strip)!!.value)
    }

    @Test
    fun `the body draws the hint row exactly when the rows include it`() {
        // The body's rule: the hint shows when the project has no audio clips.
        assertEquals(1, Regex("""if \(project\.audioClips\.isEmpty\(\)\) \{""").findAll(strip).count())
        val rows = source("src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt")
            .substringAfter("internal fun timelineBodyRows(")
        assertTrue(rows.contains("if (project == null || project.audioClips.isNotEmpty()) return heads"))
    }
}
