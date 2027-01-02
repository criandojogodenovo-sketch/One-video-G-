package com.onevideog.editor.diag

/**
 * Builds the clipboard diagnostic report (pure JVM, unit-tested).
 *
 * Contains only sanitized material: app/device identity, diagnostics state,
 * the most recent crash record (v0.11.1, BUG 6 — at the TOP, right after the
 * header), bounded recent log lines (already redacted at write time),
 * operation summaries with correlation ids, the last known export state
 * (including an interrupted-export marker when present), and a short
 * instruction block for the developer. No keystore data, tokens, media
 * contents or unredacted paths are ever passed in by the callers.
 */
object DiagReportBuilder {

    /** Cap on embedded log lines so the clipboard stays manageable. */
    const val MAX_LOG_LINES = 300

    /**
     * v0.12.1 (RONDA 4, PONTO 7 — «tirar FLAME_PERF e OVERLAY_DRAW
     * repetidos do relatório») — a run of at least this many CONSECUTIVE
     * lines of the same (subsystem/stage[/op]) collapses to head + marker +
     * last.
     */
    const val REPEAT_COMPRESS_THRESHOLD = 3

    /** Head lines kept verbatim at the start of a compressed run. */
    const val REPEAT_KEEP_HEAD = 2

    /**
     * Compresses CONSECUTIVE repeated lines (same subsystem/stage[/op])
     * into: the first [REPEAT_KEEP_HEAD] verbatim, ONE marker line with the
     * omitted count and the run's time span, and the LAST line (the most
     * recent state). Runs below [REPEAT_COMPRESS_THRESHOLD] stay verbatim.
     *
     * FLAME_PERF emits at most 1 line/s while the flame animates and
     * OVERLAY_DRAW is change-only — but a 5-minute session still buried the
     * USEFUL lines under hundreds of repeats: the 300-line tail could be
     * ALL FLAME_PERF. Compressing BEFORE the [MAX_LOG_LINES] cap (see
     * [build]) keeps the useful events IN the report.
     *
     * Pure — JVM-tested (DiagReportCompressTest).
     */
    fun compressRepeats(lines: List<String>): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val key = repeatKey(lines[i])
            var j = i
            while (j < lines.size && repeatKey(lines[j]) == key) j++
            val runLength = j - i
            if (key == null || runLength < REPEAT_COMPRESS_THRESHOLD) {
                for (k in i until j) out.add(lines[k])
            } else {
                for (k in i until i + REPEAT_KEEP_HEAD) out.add(lines[k])
                val omitted = runLength - REPEAT_KEEP_HEAD - 1
                out.add(
                    "… [${key}] ×$omitted repeated lines omitted " +
                        "(${tsOf(lines[i + REPEAT_KEEP_HEAD])} → ${tsOf(lines[j - 1])})",
                )
                out.add(lines[j - 1])
            }
            i = j
        }
        return out
    }

    /** subsystem/stage[/op] of a persisted line, null when unparseable. */
    private fun repeatKey(line: String): String? {
        val parts = line.split(" | ")
        if (parts.size < 4) return null
        val subsystem = parts[2].trim()
        val stage = parts[3].trim()
        if (subsystem.isEmpty() || stage.isEmpty()) return null
        val op = parts.getOrNull(4)?.trim().orEmpty().takeIf { it.startsWith("op=") } ?: ""
        return if (op.isEmpty()) "$subsystem/$stage" else "$subsystem/$stage/$op"
    }

    private fun tsOf(line: String): String =
        line.split(" | ").firstOrNull()?.trim() ?: "?"

    fun build(
        appVersion: String,
        device: String,
        androidVersion: String,
        sdkInt: Int,
        enabled: Boolean,
        eventCount: Long,
        approximateKb: Long,
        rotated: Boolean,
        lastWriteFailed: Boolean,
        opSummaries: List<String>,
        lastExportState: String?,
        interruptedExport: String?,
        logLines: List<String>,
        lastCrash: String? = null,
        /** v0.12.2 (PONTO 10): the kept last export failure (outside the rotation). */
        lastExportFailure: LastExportFailure.Record? = null,
        maxLines: Int = MAX_LOG_LINES,
    ): String {
        val sb = StringBuilder(2048)
        sb.appendLine("=== Flame Editor — Diagnostic Report ===")
        sb.appendLine("app_version=$appVersion")
        sb.appendLine("device=$device")
        sb.appendLine("android=$androidVersion (SDK $sdkInt)")
        sb.appendLine("diagnostics_enabled=$enabled")
        sb.appendLine("events_recorded=$eventCount")
        sb.appendLine("approx_log_size_kb=$approximateKb")
        if (rotated) {
            sb.appendLine("warning=log rotated; oldest events were truncated (size cap ~2 MB)")
        }
        if (lastWriteFailed) {
            sb.appendLine("warning=one or more log writes FAILED (storage?) — report may be incomplete")
        }
        sb.appendLine()
        // v0.11.1 (BUG 6 — crash-03591337): the LATEST crash goes at the TOP,
        // right after the header — a crash id is the first thing to answer,
        // and it used to sit buried in (or truncated out of) the 300-line
        // chronological tail. The line is the FULL persisted record
        // (every cause + complete sanitized stack).
        sb.appendLine("--- Last crash (most recent crash record) ---")
        sb.appendLine(lastCrash ?: "none recorded")
        sb.appendLine()
        sb.appendLine("--- Last known export state ---")
        sb.appendLine(lastExportState ?: "none recorded")
        if (!interruptedExport.isNullOrBlank()) {
            sb.appendLine(interruptedExport)
        }
        sb.appendLine()
        // v0.12.2 (PONTO 10): the last FAILED export kept OUTSIDE the log
        // rotation — state line + the export's own lines, so a failure can
        // be investigated even after the tail rotated past it.
        sb.appendLine("--- Last export failure (kept outside the log rotation) ---")
        if (lastExportFailure == null) {
            sb.appendLine("none recorded")
        } else {
            sb.appendLine("op=${lastExportFailure.opId} at=${lastExportFailure.atEpochMs} ${lastExportFailure.stateLine}")
            if (lastExportFailure.logLines.isEmpty()) {
                sb.appendLine("(no export lines were in the log — diagnostics were off or the store was empty)")
            } else {
                lastExportFailure.logLines.forEach { sb.appendLine(it) }
            }
        }
        sb.appendLine()
        sb.appendLine("--- Recent operations (correlation ids) ---")
        if (opSummaries.isEmpty()) {
            sb.appendLine("none recorded")
        } else {
            opSummaries.forEach { sb.appendLine(it) }
        }
        sb.appendLine()
        sb.appendLine("--- Log tail (max $maxLines lines, sanitized) ---")
        if (logLines.isEmpty()) {
            sb.appendLine("no events recorded — enable Diagnostics in Settings, reproduce the problem, then copy again")
        } else {
            // v0.12.1 (PONTO 7): compress repeated runs FIRST, then apply the
            // cap — hundreds of FLAME_PERF/OVERLAY_DRAW repeats no longer
            // push the useful events out of the tail.
            val compressed = compressRepeats(logLines)
            val truncated = compressed.size > maxLines
            val shown = if (truncated) compressed.takeLast(maxLines) else compressed
            shown.forEach { sb.appendLine(it) }
            if (truncated) sb.appendLine("… older lines omitted (report cap $maxLines)")
        }
        sb.appendLine()
        sb.appendLine("--- For the developer ---")
        sb.appendLine("Reproduce the failure with the SAME steps; every import/export above has an op= id")
        sb.appendLine("linking its full event trail. Send this report together with a short description of")
        sb.appendLine("what was done just before the problem (screens/buttons pressed).")
        return sb.toString()
    }
}
