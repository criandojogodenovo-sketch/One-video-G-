package com.onevideog.editor.ui.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.3 (RONDA 6, PONTO 3 — «botões VBR/CBR esmagados: pôr a nota por
 * baixo»).
 *
 * The cause, in one sentence: the option group put EVERYTHING in one Row —
 * the two `weight(1f)` chips AND the note Text. Compose measures a Row's
 * non-weighted children first, so the note took the row's full width and
 * wrapped into a tall narrow column; the weighted VBR and CBR chips were left
 * with the remainder — their padding only. The note has its own slot BELOW
 * the chips' row now (the 2K, fps and codec notes too, which had the same
 * shape). RED on the pre-fix tree.
 */
class ExportOptionsLayoutContractTest {

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    private val screen by lazy { source("src/main/java/com/onevideog/editor/ui/export/ExportScreen.kt") }

    @Test
    fun `OptionGroup renders its note BELOW the chips row`() {
        val group = screen.substringAfter("private fun OptionGroup(").substringBefore("private fun OptionNote(")
        // The column lays out: title, the chips Row, then the note.
        val row = group.indexOf("Row(")
        val rowClose = group.indexOf("content()", row)
        val note = group.indexOf("note?.invoke()")
        assertTrue("the group has a chips Row", row >= 0)
        assertTrue("the group has a note slot", note >= 0)
        assertTrue("the note comes AFTER the chips row", note > rowClose)
        // The note is never a child of the Row.
        val rowBody = group.substring(row, note)
        assertFalse(rowBody.contains("note?.invoke()"))
    }

    @Test
    fun `the VBR_CBR row holds ONLY the two chips - the note is in the slot`() {
        val group = screen.substringAfter("OptionGroup(title = stringResource(R.string.export_bitrate_mode)")
            .substringBefore("OptionGroup(title = stringResource(R.string.export_codec)")
        assertTrue(group.contains("note = {"))
        assertTrue(group.contains("OptionNote(stringResource(R.string.export_vbr_note))"))
        // Inside the chips lambda: chips only, no Text.
        val chips = group.substringAfter("}) {").substringBefore("\n            }\n")
        assertTrue(chips.contains("ExportVideoOptions.BitrateMode.entries.forEach"))
        assertEquals(1, Regex("""modifier = Modifier\.weight\(1f\)""").findAll(chips).count())
        assertFalse("the note must not be a child of the chips Row", chips.contains("Text("))
    }

    @Test
    fun `every option-group note goes through the below-row slot`() {
        for (note in listOf("export_vbr_note", "export_fps_note", "export_codec_note", "export_2k_note")) {
            assertTrue(
                "$note must be rendered through OptionNote",
                Regex("""OptionNote\(stringResource\(R\.string\.$note\)\)""").containsMatchIn(screen),
            )
        }
        // No option-group note is a bare Text inside a chips lambda any more:
        // every OptionGroup call either has the note slot or nothing but chips.
        val calls = Regex("""OptionGroup\(""").findAll(screen).count()
        assertTrue(calls >= 6)
        val withSlot = Regex("""note = """).findAll(screen).count()
        assertEquals(4, withSlot)
    }
}
