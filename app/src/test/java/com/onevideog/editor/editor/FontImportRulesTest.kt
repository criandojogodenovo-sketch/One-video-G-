package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.2 (RONDA 5, PONTO 8 — «Importar .ttf, .otf e .zip (só extrair fontes,
 * limite de tamanho, caminhos validados), copiando para a app. Ficheiro
 * inválido dá erro sem crash») — the pure import rules.
 */
class FontImportRulesTest {

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private val ttf = bytes(0, 1, 0, 0, 0, 10, 1, 0)
    private val otto = "OTTO".toByteArray(Charsets.ISO_8859_1)
    private val ttc = "ttcf".toByteArray(Charsets.ISO_8859_1)
    private val true_ = "true".toByteArray(Charsets.ISO_8859_1)

    // ---------------------------------------------------------- magic

    @Test
    fun `sfnt magic - TrueType, OpenType, collection, nothing else`() {
        assertEquals("ttf", FontImportRules.sfntKind(ttf))
        assertEquals("ttf", FontImportRules.sfntKind(true_))
        assertEquals("otf", FontImportRules.sfntKind(otto))
        assertEquals("ttc", FontImportRules.sfntKind(ttc))
        assertNull(FontImportRules.sfntKind("RIFF".toByteArray()))
        assertNull(FontImportRules.sfntKind("<htm".toByteArray()))
        assertNull(FontImportRules.sfntKind(bytes(1, 2)))
    }

    @Test
    fun `a font file is validated by extension, size and magic`() {
        assertEquals(FontImportRules.Verdict.Ok, FontImportRules.validateFont("a.ttf", 1000, ttf))
        assertEquals(FontImportRules.Verdict.Ok, FontImportRules.validateFont("A.OTF", 1000, otto))
        assertEquals(
            FontImportRules.Verdict.Rejected(FontImportRules.Reject.NOT_A_FONT),
            FontImportRules.validateFont("a.txt", 1000, ttf),
        )
        assertEquals(
            FontImportRules.Verdict.Rejected(FontImportRules.Reject.TOO_BIG),
            FontImportRules.validateFont("a.ttf", FontImportRules.MAX_FONT_BYTES + 1, ttf),
        )
        assertEquals(
            FontImportRules.Verdict.Rejected(FontImportRules.Reject.CORRUPT),
            FontImportRules.validateFont("a.ttf", 1000, bytes(0x4D, 0x5A, 0x90, 0x00)),
        )
        assertEquals(
            FontImportRules.Verdict.Rejected(FontImportRules.Reject.TOO_BIG),
            FontImportRules.validateZipSize(FontImportRules.MAX_ZIP_BYTES + 1),
        )
        assertEquals(FontImportRules.Verdict.Ok, FontImportRules.validateZipSize(1))
        assertEquals(4L * 1024 * 1024, FontImportRules.MAX_FONT_BYTES)
        assertEquals(20L * 1024 * 1024, FontImportRules.MAX_ZIP_BYTES)
    }

    @Test
    fun `only ttf and otf are extracted from a zip`() {
        assertTrue(FontImportRules.isFontFile("a.ttf"))
        assertTrue(FontImportRules.isFontFile("a.OTF"))
        assertFalse(FontImportRules.isFontFile("a.ttf.exe"))
        assertFalse(FontImportRules.isFontFile("a.txt"))
        assertFalse(FontImportRules.isFontFile("license.pdf"))
        assertTrue(FontImportRules.isZipFile("fonts.zip"))
    }

    // ---------------------------------------------------- path validation

    @Test
    fun `zip-slip paths are rejected - dot-dot, absolute, backslash, drive`() {
        assertFalse(FontImportRules.isSafeEntryPath("../evil.ttf"))
        assertFalse(FontImportRules.isSafeEntryPath("fonts/../../evil.ttf"))
        assertFalse(FontImportRules.isSafeEntryPath("/etc/evil.ttf"))
        assertFalse(FontImportRules.isSafeEntryPath("C:\\Windows\\evil.ttf"))
        assertFalse(FontImportRules.isSafeEntryPath("C:/Windows/evil.ttf"))
        assertFalse(FontImportRules.isSafeEntryPath("dir\\evil.ttf"))
        assertFalse(FontImportRules.isSafeEntryPath("dir//evil.ttf"))
        assertFalse(FontImportRules.isSafeEntryPath(""))
        assertFalse(FontImportRules.isSafeEntryPath("   "))
        assertTrue(FontImportRules.isSafeEntryPath("evil.ttf"))
        assertTrue(FontImportRules.isSafeEntryPath("fonts/my font.ttf"))
        assertTrue(FontImportRules.isSafeEntryPath("a/b/c/Font-Regular.otf"))
    }

    @Test
    fun `the stored name is a sanitised BASE NAME - never a path`() {
        assertEquals("passwd.ttf", FontImportRules.sanitizeFileName("../../etc/passwd.ttf"))
        assertEquals("evil.ttf", FontImportRules.sanitizeFileName("C:\\Windows\\evil.ttf"))
        assertEquals("Minha Fonte_.ttf", FontImportRules.sanitizeFileName("Minha Fonte!.ttf"))
        assertEquals("hidden.ttf", FontImportRules.sanitizeFileName(".hidden.ttf"))
        assertEquals("font.ttf", FontImportRules.sanitizeFileName("....ttf"))
        assertEquals("font", FontImportRules.sanitizeFileName("../../"))
        assertEquals("a".repeat(64) + ".ttf", FontImportRules.sanitizeFileName("a".repeat(200) + ".ttf"))
        assertEquals("Font-Regular.otf", FontImportRules.sanitizeFileName("Font-Regular.otf"))
        // Every sanitised name is itself a safe single path segment.
        for (raw in listOf("../x.ttf", "/x.ttf", "a/b/../../c.ttf", "d:\\e.ttf", "nul\t.ttf")) {
            val s = FontImportRules.sanitizeFileName(raw)
            assertFalse("$raw → $s", s.contains("/") || s.contains("\\"))
            assertEquals(s, s.substringAfterLast('/'))
        }
    }

    @Test
    fun `importable documents by name or mime`() {
        assertTrue(FontImportRules.looksImportable("a.ttf", null))
        assertTrue(FontImportRules.looksImportable("fonts.zip", null))
        assertTrue(FontImportRules.looksImportable(null, "font/ttf"))
        assertTrue(FontImportRules.looksImportable(null, "application/zip"))
        assertTrue(FontImportRules.looksImportable(null, "application/octet-stream"))
        assertFalse(FontImportRules.looksImportable("a.txt", "text/plain"))
        assertFalse(FontImportRules.looksImportable(null, null))
    }

    @Test
    fun `the entry cap is 50`() {
        assertEquals(50, FontImportRules.MAX_ZIP_ENTRIES)
    }
}
