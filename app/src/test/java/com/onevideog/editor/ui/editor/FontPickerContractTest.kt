package com.onevideog.editor.ui.editor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.2 (RONDA 5, PONTO 8) — static contracts of the font feature:
 *
 *  - ONE resolver: preview and export both go through
 *    OverlayBitmapRenderer.typefaceFor → FontTypefaces.resolve (parity by
 *    construction); no second typeface path;
 *  - LAZY: OvgApp only INSTALLS the resolver (no font is read at startup);
 *    the resolver reads a font the first time it is asked and caches it;
 *  - MISSING font → default + a diag event + a visible warning in the text
 *    sheet; an invalid import → a message, never a crash (every read is
 *    wrapped);
 *  - the picker sheet has search, categories, recents, favourites and a
 *    grid previewed in each font; the text sheet no longer hard-codes the
 *    4 chips (the 4 system families stay available in the picker).
 */
class FontPickerContractTest {

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `ONE resolver for preview and export`() {
        val renderer = source("src/main/java/com/onevideog/editor/editor/OverlayBitmapRenderer.kt")
        val fn = renderer.substringAfter("fun typefaceFor(").substringBefore("\n    }")
        assertTrue(fn.contains("FontTypefaces.resolve(familyId, bold, italic).typeface"))
        assertFalse("no second typeface path", fn.contains("Typeface.SERIF"))
        // Both text pipelines of the renderer use the resolver.
        assertTrue(renderer.contains("typeface = typefaceFor(overlay.fontFamily, overlay.bold, overlay.italic)"))
        assertTrue(renderer.contains("typeface = typefaceFor(familyId, bold, italic)"))
        // The Compose preview layer too.
        val canvas = source("src/main/java/com/onevideog/editor/ui/editor/OverlayCanvas.kt")
        assertTrue(canvas.contains("OverlayBitmapRenderer.typefaceFor("))
    }

    @Test
    fun `lazy - the app only installs the resolver, nothing is read at startup`() {
        val app = source("src/main/java/com/onevideog/editor/OvgApp.kt")
        assertTrue(app.contains("FontTypefaces.install(this, java.io.File(filesDir, \"fonts\"))"))
        assertFalse("startup must not load a font", app.contains("getFont(") || app.contains("createFromFile("))
        val resolver = source("src/main/java/com/onevideog/editor/editor/FontTypefaces.kt")
        // The resource is read inside the resolution, guarded, and cached.
        val resolve = resolver.substringAfter("private fun resolveUncached(")
        assertTrue(resolve.contains("runCatching { ResourcesCompat.getFont(ctx, resId) }.getOrNull()"))
        assertTrue(resolve.contains("runCatching { Typeface.createFromFile(file) }.getOrNull()"))
        assertTrue(resolver.substringAfter("fun resolve(").contains("cache.get(key)?.let { return it }"))
        assertTrue(resolver.substringAfter("fun resolve(").contains("cache.put(key, resolved)"))
    }

    @Test
    fun `missing font - default typeface, one diag event, a warning in the sheet`() {
        val resolver = source("src/main/java/com/onevideog/editor/editor/FontTypefaces.kt")
        val missing = resolver.substringAfter("private fun missing(")
        assertTrue(missing.contains("Resolution(Typeface.DEFAULT, missing = true, bundled = false)"))
        assertTrue(missing.contains("\"FONT_MISSING\""))
        val sheets = source("src/main/java/com/onevideog/editor/ui/editor/OverlaySheets.kt")
        assertTrue(sheets.contains("missing = com.onevideog.editor.editor.FontTypefaces.isMissing(overlay.fontFamily)"))
        val picker = source("src/main/java/com/onevideog/editor/ui/editor/FontPicker.kt")
        assertTrue(picker.contains("R.string.font_missing_warning"))
    }

    @Test
    fun `an invalid import is a message - every read is guarded`() {
        val imp = source("src/main/java/com/onevideog/editor/editor/FontImport.kt")
        val body = imp.substringAfter("fun importFromUri(")
        assertTrue(body.contains("runCatching {"))
        assertTrue(body.contains("}.onFailure {"))
        assertTrue(body.contains("FontImportResult(imported, rejected)"))
        assertFalse("an import must never throw to the caller", Regex("""\bthrow\s""").containsMatchIn(imp))
        // Only fonts are extracted; the path is validated first.
        assertTrue(imp.contains("if (!FontImportRules.isSafeEntryPath(path))"))
        assertTrue(imp.contains("if (!FontImportRules.isFontFile(base)) continue"))
    }

    @Test
    fun `the picker has search, categories, recents, favourites and a grid previewed in each font`() {
        val picker = source("src/main/java/com/onevideog/editor/ui/editor/FontPicker.kt")
        assertTrue(picker.contains("OutlinedTextField("))
        assertTrue(picker.contains("R.string.font_search_hint"))
        assertTrue(picker.contains("FontCatalog.Category.entries.forEach"))
        assertTrue(picker.contains("FontCatalog.Recents.touch("))
        assertTrue(picker.contains("FontCatalog.Favorites.toggle("))
        assertTrue(picker.contains("LazyVerticalGrid("))
        assertTrue(picker.contains("FontFamily(typeface ?: Typeface.DEFAULT)"))
        assertTrue(picker.contains("FontImporter(context).importFromUri("))
        // The visual: a glass sheet.
        assertTrue(picker.contains("FlameSheet(onDismissRequest = onDismiss)"))
    }

    @Test
    fun `the text sheet opens the picker instead of the 4-chip row - the 4 stay in the catalog`() {
        val sheets = source("src/main/java/com/onevideog/editor/ui/editor/OverlaySheets.kt")
        assertFalse("the hard-coded 4-chip row is gone", sheets.contains("TextFontFamily.entries.forEach { f ->"))
        assertTrue(sheets.contains("FontRow("))
        assertTrue(sheets.contains("FontPickerSheet("))
    }
}
