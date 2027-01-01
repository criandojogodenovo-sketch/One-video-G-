package com.onevideog.editor.editor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.1 (RONDA 4, PONTO 5) — the single-exit guarantee that kills the
 * «Cannot transition entry that is not in the back stack» crash: the async
 * editor exit ([EditorViewModel.exitAndCleanup]) stays poppable for a whole
 * save window, so a second back during that window fired a SECOND
 * popBackStack against the entry the first pop was already removing.
 */
class ExitOnceGateTest {

    @Test
    fun `tryBegin succeeds exactly once`() {
        val gate = ExitOnceGate()
        assertTrue(gate.tryBegin())
        assertFalse(gate.tryBegin())
        assertFalse(gate.tryBegin())
        assertTrue(gate.isExiting)
    }

    @Test
    fun `reset re-arms the gate for a new editing session`() {
        val gate = ExitOnceGate()
        assertTrue(gate.tryBegin())
        assertFalse(gate.tryBegin())
        gate.reset()
        assertFalse(gate.isExiting)
        assertTrue(gate.tryBegin())
    }

    @Test
    fun `a fresh gate admits a new session`() {
        val gate = ExitOnceGate()
        assertFalse(gate.isExiting)
        assertTrue(gate.tryBegin())
    }

    // ---- source contracts: the gate is WIRED, not just defined ----------

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel"))
            .first { it.exists() }
        return f.readText()
    }

    @Test
    fun `exitAndCleanup admits ONE exit — duplicates are logged and ignored`() {
        val vm = source("src/main/java/com/onevideog/editor/editor/EditorViewModel.kt")
        val exit = vm.substringAfter("fun exitAndCleanup").substringBefore("\n    // region video clips")
        assertTrue(
            "exitAndCleanup must gate its entry with exitGate.tryBegin()",
            exit.contains("if (!exitGate.tryBegin())"),
        )
        assertTrue(
            "the duplicate exit must be IGNORED (early return), not queued",
            exit.contains("EXIT_DOUBLE") && exit.contains("return"),
        )
    }

    @Test
    fun `a new editing session re-arms the exit gate`() {
        val vm = source("src/main/java/com/onevideog/editor/editor/EditorViewModel.kt")
        val openFun = vm.substringAfter("fun open(projectId: String) {")
            .substringBefore("fun newProject")
        assertTrue(
            "open() must re-arm the gate (exitGate.reset())",
            openFun.contains("exitGate.reset()"),
        )
        val newFun = vm.substringAfter("fun newProject(name: String, onCreated: (String) -> Unit) {")
            .substringBefore("\n    /**")
        assertTrue(
            "newProject() must re-arm the gate (exitGate.reset())",
            newFun.contains("exitGate.reset()"),
        )
    }

    @Test
    fun `every screen back goes through the crash-proof wrapper`() {
        val main = source("src/main/java/com/onevideog/editor/MainActivity.kt")
        assertTrue(
            "MainActivity must wrap pops in backSafely()",
            main.contains("private fun backSafely(") &&
                main.contains("runCatching { navController.popBackStack() }"),
        )
        assertFalse(
            "no direct popBackStack() call may remain",
            main.replace("runCatching { navController.popBackStack() }", "")
                .contains("navController.popBackStack()"),
        )
    }
}
