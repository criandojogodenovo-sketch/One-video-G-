package com.onevideog.editor.diag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * v0.12.2 (RONDA 5, PONTO 10 — «a falha exp-69ada46c (FINALIZE) perdeu-se no
 * log. Guardar o último export falhado fora da rotação, mostrar o erro e
 * investigar»).
 *
 * The kept record: real files in a temp directory — render → save → load
 * round-trips; a new failure REPLACES the previous one (the LAST one is
 * kept); the lines are capped; the state line's fields (stage, category,
 * detail — with spaces) are parsed; the file is never created by a read;
 * the rotation of the diagnostic store leaves it untouched.
 */
class LastExportFailureTest {

    private fun tempStore(): Pair<File, LastExportFailure> {
        val dir = Files.createTempDirectory("ovg-failure").toFile()
        return dir to LastExportFailure(File(dir, "last-export-failure.txt"))
    }

    private fun record(opId: String = "exp-69ada46c", lines: List<String> = listOf("L1 $opId", "L2 other")) =
        LastExportFailure.fromStateLine(
            opId = opId,
            stateLine = "state=FAILED stage=FINALIZE cat=COPY_ERROR detail=copy exception: FileNotFoundException /storage/emulated/0/DCIM/x.mp4",
            atEpochMs = 1_700_000_000_000L,
            logLines = lines,
        )

    @Test
    fun `the state line is parsed - stage, category and a detail with spaces`() {
        val r = record()
        assertEquals("exp-69ada46c", r.opId)
        assertEquals("FINALIZE", r.stage)
        assertEquals("COPY_ERROR", r.category)
        assertEquals(
            "copy exception: FileNotFoundException /storage/emulated/0/DCIM/x.mp4",
            r.detail,
        )
        assertTrue(r.hasDetail)
        assertEquals("exp-69ada46c · FINALIZE · COPY_ERROR · copy exception: FileNotFoundException /storage/emulated/0/DCIM/x.mp4", r.summary())
    }

    @Test
    fun `a detail of dash means no detail`() {
        val r = LastExportFailure.fromStateLine("exp-1", "state=FAILED stage=FINALIZE cat=EXPORT_ERROR detail=-", 1L, emptyList())
        assertNull(r.detail)
        assertFalse(r.hasDetail)
        assertEquals("exp-1 · FINALIZE · EXPORT_ERROR", r.summary())
    }

    @Test
    fun `render - save - load round-trips with the export's own lines`() {
        val (dir, store) = tempStore()
        val saved = store.save(record(lines = (1..300).map { "line $it exp-69ada46c" }))
        assertTrue(saved)
        val file = File(dir, "last-export-failure.txt")
        assertTrue(file.isFile)
        val loaded = store.load()
        assertNotNull(loaded)
        assertEquals("exp-69ada46c", loaded!!.opId)
        assertEquals(1_700_000_000_000L, loaded.atEpochMs)
        assertEquals("FINALIZE", loaded.stage)
        assertEquals("COPY_ERROR", loaded.category)
        assertTrue(loaded.detail!!.startsWith("copy exception: FileNotFoundException"))
        // Capped at MAX_LINES, no blank lines.
        assertEquals(LastExportFailure.MAX_LINES, loaded.logLines.size)
        assertEquals("line ${LastExportFailure.MAX_LINES} exp-69ada46c", loaded.logLines.last())
        // No temp file is left behind.
        assertTrue(File(dir, "last-export-failure.txt.tmp").exists().not())
    }

    @Test
    fun `the LAST failure replaces the previous one`() {
        val (_, store) = tempStore()
        store.save(record(opId = "exp-old"))
        store.save(record(opId = "exp-new"))
        assertEquals("exp-new", store.load()?.opId)
    }

    @Test
    fun `no record - load is null and never creates the file`() {
        val (dir, store) = tempStore()
        assertNull(store.load())
        assertFalse(File(dir, "last-export-failure.txt").exists())
    }

    @Test
    fun `clear removes the record`() {
        val (_, store) = tempStore()
        store.save(record())
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun `a corrupt or truncated file loads as null - never throws`() {
        val (dir, store) = tempStore()
        File(dir, "last-export-failure.txt").writeText("garbage without header")
        assertNull(store.load())
        File(dir, "last-export-failure.txt").writeText("")
        assertNull(store.load())
    }

    @Test
    fun `the kept file survives the diagnostic store's rotation and clear`() {
        // The rotating store lives in the SAME directory; its rotation and
        // its clearAll only touch ITS files — the kept failure is not one
        // of them (the user's explicit clear goes through the logger, which
        // clears both — see the contract test).
        val dir = Files.createTempDirectory("ovg-rot").toFile()
        val store = DiagLogStore(dir, { 1_726_000_000_000L }, maxFileBytes = 2_048, keepPrevious = 3)
        store.setEnabled(true)
        val kept = LastExportFailure(File(dir, "last-export-failure.txt"))
        kept.save(record())
        // Write enough to rotate several times.
        var i = 0
        while (!store.hasRotated() && i < 5_000) {
            store.append(
                DiagnosticEvent(
                    epochMs = 1_726_000_000_000L + i,
                    severity = Severity.INFO,
                    subsystem = "export",
                    stage = "FINALIZE",
                    opId = "exp-69ada46c",
                    message = "padding ${"x".repeat(120)} ${i++}",
                ),
            )
            if (i > 2_000) break
        }
        assertTrue("the store must have rotated", store.hasRotated())
        assertEquals("exp-69ada46c", kept.load()?.opId)
        store.clearAll()
        assertEquals("the store's own clear leaves the kept record", "exp-69ada46c", kept.load()?.opId)
    }

    // -------------------------------------------------- logger contract

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `every FAILED export state is persisted at once - the logger contract`() {
        val logger = source("src/main/java/com/onevideog/editor/diag/DiagnosticsLogger.kt")
        val note = logger.substringAfter("fun noteExportState(").substringBefore("/** The persisted last export failure")
        assertTrue(note.contains("line.startsWith(LastExportFailure.FAILED_PREFIX)"))
        assertTrue(note.contains("recordExportFailure(opId, line)"))
        val record = logger.substringAfter("private fun recordExportFailure(").substringBefore("fun clearAll()")
        assertTrue(record.contains("?.filter { it.contains(opId) }"))
        assertTrue(record.contains("DiagSanitizer.redact(line, 600)"))
        assertTrue(record.contains("exportFailures?.save(record)"))
        // The explicit user clear wipes it too; the report carries it.
        val clear = logger.substringAfter("fun clearAll()").substringBefore("private fun finalStateFor")
        assertTrue(clear.contains("exportFailures?.clear()"))
        assertTrue(logger.contains("lastExportFailure = runCatching { exportFailures?.load() }.getOrNull()"))
        // Every failure path of the export manager notes a FAILED state.
        val manager = source("src/main/java/com/onevideog/editor/editor/ExportManager.kt")
        val failedStates = Regex("noteExportState\\([\\s\\S]{0,160}?state=FAILED").findAll(manager).count()
        val failedEmits = Regex("emit\\(State\\.Failed\\(").findAll(manager).count()
        assertTrue("every State.Failed must be noted ($failedEmits emits, $failedStates notes)", failedStates >= failedEmits && failedEmits > 0)
    }

    @Test
    fun `the report has its own section for the kept failure`() {
        val report = DiagReportBuilder.build(
            appVersion = "0.12.2 (37)", device = "d", androidVersion = "14", sdkInt = 34,
            enabled = true, eventCount = 1, approximateKb = 1, rotated = true, lastWriteFailed = false,
            opSummaries = emptyList(), lastExportState = null, interruptedExport = null,
            logLines = emptyList(),
            lastExportFailure = record(),
        )
        val section = report.substringAfter("--- Last export failure (kept outside the log rotation) ---")
        assertTrue(section.contains("op=exp-69ada46c"))
        assertTrue(section.contains("state=FAILED stage=FINALIZE cat=COPY_ERROR"))
        assertTrue(section.contains("L1 exp-69ada46c"))
        // And without a record it says so.
        val none = DiagReportBuilder.build(
            appVersion = "0", device = "d", androidVersion = "14", sdkInt = 34,
            enabled = true, eventCount = 0, approximateKb = 0, rotated = false, lastWriteFailed = false,
            opSummaries = emptyList(), lastExportState = null, interruptedExport = null,
            logLines = emptyList(),
        )
        assertTrue(none.substringAfter("--- Last export failure (kept outside the log rotation) ---").contains("none recorded"))
    }

    @Test
    fun `the export screen and the diagnostics section show the kept failure`() {
        val screen = source("src/main/java/com/onevideog/editor/ui/export/ExportScreen.kt")
        assertTrue(screen.contains("R.string.export_failed_detail, detail"))
        assertTrue(screen.contains("R.string.export_failed_op, opId"))
        assertTrue(screen.contains("lastExportFailureState()"))
        val section = source("src/main/java/com/onevideog/editor/ui/settings/DiagnosticsSection.kt")
        assertTrue(section.contains("R.string.diag_last_export_failure, failure.summary()"))
        assertTrue(section.contains("R.string.diag_copy_last_failure"))
    }
}
