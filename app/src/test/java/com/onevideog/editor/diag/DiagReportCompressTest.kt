package com.onevideog.editor.diag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.1 (RONDA 4, PONTO 7 — «tirar FLAME_PERF e OVERLAY_DRAW repetidos do
 * relatório») — the report-tail compression: consecutive repeated lines of
 * the same subsystem/stage[/op] collapse to head + marker + last, so
 * hundreds of FLAME_PERF (1/s while the flame animates) or OVERLAY_DRAW
 * lines stop burying the USEFUL events.
 */
class DiagReportCompressTest {

    private fun flameLine(i: Int) = "2026-01-0${i / 10} 12:00:0$i.000 | DEBUG | flame | FLAME_PERF | perf=frames=60 avgMs=1.2 maxMs=3"

    private fun usefulLine(i: Int) = "2026-01-01 12:00:0$i.000 | INFO | project | OPEN | op=abc$i | project opened"

    @Test
    fun `a run of repeated FLAME_PERF collapses to head-marker-last`() {
        val lines = (0..9).map { flameLine(it) }
        val out = DiagReportBuilder.compressRepeats(lines)
        // 2 head + 1 marker + 1 last = 4 lines for a 10-line run.
        assertEquals(4, out.size)
        assertEquals(lines[0], out[0])
        assertEquals(lines[1], out[1])
        assertTrue(out[2].contains("flame/FLAME_PERF"))
        assertTrue(out[2].contains("×7 repeated lines omitted"))
        assertEquals(lines[9], out[3])
    }

    @Test
    fun `short runs stay verbatim`() {
        val lines = listOf(flameLine(0), flameLine(1))
        assertEquals(lines, DiagReportBuilder.compressRepeats(lines))
    }

    @Test
    fun `useful lines between runs are kept in order`() {
        val lines = listOf(
            usefulLine(0), usefulLine(1),
            flameLine(0), flameLine(1), flameLine(2), flameLine(3),
            usefulLine(2),
        )
        val out = DiagReportBuilder.compressRepeats(lines)
        assertEquals(
            listOf(usefulLine(0), usefulLine(1), flameLine(0), flameLine(1), marker(), flameLine(3), usefulLine(2)),
            out,
        )
    }

    private fun marker() = DiagReportBuilder.compressRepeats(
        List(4) { flameLine(it) },
    )[2]

    @Test
    fun `different ops never merge into one run`() {
        val drawA = "2026-01-01 12:00:00.000 | DEBUG | overlay | OVERLAY_DRAW | op=pvw-aaa | drawn"
        val drawB = "2026-01-01 12:00:01.000 | DEBUG | overlay | OVERLAY_DRAW | op=pvw-bbb | drawn"
        val lines = List(4) { drawA } + List(4) { drawB }
        val out = DiagReportBuilder.compressRepeats(lines)
        // Two independent runs — each keeps its own head + marker + last.
        assertEquals(8, out.size)
        assertTrue(out[2].contains("overlay/OVERLAY_DRAW/op=pvw-aaa"))
        assertTrue(out[6].contains("overlay/OVERLAY_DRAW/op=pvw-bbb"))
    }

    @Test
    fun `unparseable lines pass through untouched`() {
        val weird = listOf("not a diagnostic line", "another")
        assertEquals(weird, DiagReportBuilder.compressRepeats(weird))
    }

    @Test
    fun `hundreds of repeats no longer push the useful events out of the tail`() {
        // 400 FLAME_PERF lines AFTER the useful events — the OLD code's
        // takeLast(300) cut every useful line out of the report.
        val useful = (0..19).map { usefulLine(it) }
        val spam = (0..399).map { flameLine(it % 10) }
        val report = DiagReportBuilder.build(
            appVersion = "v", device = "d", androidVersion = "14", sdkInt = 34,
            enabled = true, eventCount = 420, approximateKb = 1, rotated = false,
            lastWriteFailed = false,
            opSummaries = emptyList(),
            lastExportState = null, interruptedExport = null,
            logLines = useful + spam,
            maxLines = 300,
        )
        // The FIRST useful event (OPEN op=abc0) is STILL in the report.
        assertTrue(report.contains("op=abc0"))
        // …and the 400 repeats collapsed to their head+marker+last.
        assertTrue(report.contains("×"))
        assertTrue(report.contains("flame/FLAME_PERF"))
    }

    @Test
    fun `the marker carries the run's time span`() {
        val lines = (0..4).map { flameLine(it) }
        val out = DiagReportBuilder.compressRepeats(lines)
        val marker = out[2]
        val first = lines[2].split(" | ").first()
        val last = lines[4].split(" | ").first()
        assertTrue(marker.contains(first) && marker.contains(last))
    }
}
