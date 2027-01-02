package com.onevideog.editor.ui.editor

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.1 (RONDA 4, PONTO 2 — «pegas de corte só reagem no clip já
 * seleccionado; arrastar nunca encurta um clip sem querer») — the
 * trim-handle SELECTION GATE, asserted as a static source contract (the
 * same technique as ShaderUniformContractTest): trim pegs/handles may be
 * composed ONLY when the item is SELECTED.
 *
 * RED on the pre-fix tree: the audio bar and overlay bar edge handles ran
 * their detectDragGestures UNCONDITIONALLY (they were composed whether or
 * not the bar was selected), so a drag that merely grazed the edge of an
 * unselected bar started trimming it. GREEN after: every handle sits inside
 * `if (selected) { … }` — an unselected edge drag falls through to the
 * timeline PAN (fixed-cursor scrub, PONTO 1) and can never shorten anything.
 *
 * The video track's ClipBlock pegs already had the gate (v0.9.3, «Only
 * when the clip is selected — the CapCut interaction contract») — the
 * assertion pins it so it cannot regress either.
 */
class TrimHandleSelectionGateTest {

    companion object {
        /** The closing marker of the handles' selected-gate. */
        const val GATE_END_MARK = "} // v0.12.1 (PONTO 2): end of the selected-gate"
    }

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel"))
            .first { it.exists() }
        return f.readText()
    }

    private val tracks by lazy {
        source("src/main/java/com/onevideog/editor/ui/editor/TimelineTracks.kt")
    }
    private val strip by lazy {
        source("src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt")
    }

    /**
     * [anchor] must sit INSIDE the selected-gate: after the LAST
     * `if (selected) {` and before the gate's closing marker.
     */
    private fun insideSelectedGate(block: String, anchor: String, what: String) {
        // The LAST `if (selected) {` is the handles' gate — earlier ones
        // (the selection border) appear in the modifier chain above.
        val gate = block.lastIndexOf("if (selected) {")
        val gateEnd = block.indexOf(GATE_END_MARK, gate)
        assertTrue("$what: no selected-gate found", gate >= 0)
        assertTrue("$what: gate is never closed", gateEnd > gate)
        val a = block.indexOf(anchor, gate)
        assertTrue(
            "$what sits OUTSIDE the selected-gate — a drag on an " +
                "unselected item could trim it",
            a in (gate + 1) until gateEnd,
        )
    }

    @Test
    fun `audio bar trim handles react only when the bar is selected`() {
        val row = tracks.substringAfter("internal fun AudioTrackRow")
            .substringBefore("internal fun OverlayTrackLanes")
        insideSelectedGate(
            row,
            ".pointerInput(audioClip.id, audioClip.trimStartMs, audioClip.startMs)",
            "the audio LEFT trim handle",
        )
        insideSelectedGate(
            row,
            ".pointerInput(audioClip.id, audioClip.trimEndMs)",
            "the audio RIGHT trim handle",
        )
    }

    @Test
    fun `overlay bar trim handles react only when the bar is selected`() {
        val bar = tracks.substringAfter("private fun OverlayBar")
        insideSelectedGate(
            bar,
            "viewModel.trimOverlayStart(",
            "the overlay LEFT trim handle",
        )
        insideSelectedGate(
            bar,
            "viewModel.trimOverlayEnd(",
            "the overlay RIGHT trim handle",
        )
    }

    @Test
    fun `video clip trim pegs react only when the clip is selected`() {
        val block = strip.substringAfter("private fun ClipBlock")
        // ClipBlock's peg gate has no closing marker (predates this round) —
        // assert the pegs sit after the LAST `if (selected) {` of the block.
        val gate = block.lastIndexOf("if (selected) {")
        val peg = block.indexOf("TrimDragSession.Peg.START")
        assertTrue(
            "the video trim pegs are composed outside the selected gate",
            gate >= 0 && peg > gate,
        )
    }

    @Test
    fun `the selection tap and the body move stay OUTSIDE the gate`() {
        // The body's tap (selection) and drag (move) must keep working for
        // UNSELECTED bars — they precede the handles' gate in the source.
        val bar = tracks.substringAfter("private fun OverlayBar")
        val gate = bar.lastIndexOf("if (selected) {")
        val bodyTap = bar.indexOf("detectTapGestures(onTap = {")
        val bodyDrag = bar.indexOf("detectDragGestures(")
        assertTrue(bodyTap in 0 until gate)
        assertTrue(bodyDrag in 0 until gate)
    }
}
