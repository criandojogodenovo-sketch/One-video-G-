package com.onevideog.editor.editor

import com.onevideog.editor.data.OvgProject
import com.onevideog.editor.data.OverlayItem
import com.onevideog.editor.data.OverlayKind
import com.onevideog.editor.data.TextFontFamily
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.2 (RONDA 5, PONTO 8 — «LETRAS, incluídas no APK»). The catalog:
 *
 *  - the owner's list, whole: 5 Sans, 3 Serif, 7 Destaque, 4 Manuscritas,
 *    3 Outras — 22 bundled families;
 *  - weights: Regular and Bold where they exist; Montserrat and Poppins also
 *    Light and Black; the single-weight families have no Bold file;
 *  - the 4 historical SYSTEM families are kept ([TextFontFamily]) and old
 *    ids still resolve;
 *  - every catalog entry maps to a REAL resource file in res/font and to a
 *    REAL licence file in assets/licenses (and nothing in res/font is
 *    orphaned) — the files are the official ones (TrueType magic; the
 *    licence text names its own licence);
 *  - the picker's pure rules: category + accent-insensitive search,
 *    recents (LRU, capped), favourites;
 *  - project compatibility: an overlay with a bundled/imported id round-trips
 *    through the project JSON unchanged (old projects open; new ids persist).
 */
class FontCatalogTest {

    private fun root(): File = listOf(File("."), File("app"), File("..")).first {
        File(it, "src/main/res/font").isDirectory || File(it, "app/src/main/res/font").isDirectory
    }.let { if (File(it, "app/src/main/res/font").isDirectory) File(it, "app") else it }

    private fun resFont(name: String) = File(root(), "src/main/res/font/$name.ttf")
    private fun asset(path: String) = File(root(), "src/main/assets/$path")

    // --------------------------------------------------------- the list

    @Test
    fun `the 22 bundled families - the owner's list, categories and order`() {
        assertEquals(22, FontCatalog.bundled.size)
        val names = FontCatalog.bundled.map { it.displayName }
        assertEquals(
            listOf(
                "Inter", "Roboto", "Lato", "Montserrat", "Poppins",
                "Playfair Display", "Cinzel", "Cinzel Decorative",
                "Oswald", "Anton", "Bebas Neue", "Archivo Black", "Staatliches", "Righteous", "Bangers",
                "Dancing Script", "Caveat", "Permanent Marker", "Rock Salt",
                "Special Elite", "Press Start 2P", "JetBrains Mono",
            ),
            names,
        )
        assertEquals(
            List(5) { FontCatalog.Category.SANS } + List(3) { FontCatalog.Category.SERIF } +
                List(7) { FontCatalog.Category.DISPLAY } + List(4) { FontCatalog.Category.HANDWRITING } +
                List(3) { FontCatalog.Category.OTHER },
            FontCatalog.bundled.map { it.category },
        )
        assertEquals(22, FontCatalog.bundled.map { it.id }.toSet().size)
        FontCatalog.bundled.forEach { assertEquals("font:" + it.id.removePrefix("font:"), it.id) }
    }

    @Test
    fun `weights - Regular and Bold where they exist, Light and Black on Montserrat and Poppins`() {
        for (f in FontCatalog.bundled) {
            assertTrue("$f must ship Regular", FontCatalog.Weight.REGULAR in f.weights)
            val expectedBold = f.displayName !in setOf(
                "Anton", "Bebas Neue", "Archivo Black", "Staatliches", "Righteous", "Bangers",
                "Permanent Marker", "Rock Salt", "Special Elite", "Press Start 2P",
            )
            assertEquals("${f.displayName} bold", expectedBold, FontCatalog.Weight.BOLD in f.weights)
            val extra = f.displayName in setOf("Montserrat", "Poppins")
            assertEquals("${f.displayName} light", extra, FontCatalog.Weight.LIGHT in f.weights)
            assertEquals("${f.displayName} black", extra, FontCatalog.Weight.BLACK in f.weights)
            // Light/Black fall back to Regular/Bold where they do not exist.
            assertEquals(f.lightRes ?: f.regularRes, f.resourceFor(FontCatalog.Weight.LIGHT))
            assertEquals(f.blackRes ?: f.boldRes ?: f.regularRes, f.resourceFor(FontCatalog.Weight.BLACK))
        }
        assertEquals(38, FontCatalog.bundled.sumOf { it.weights.size })
    }

    @Test
    fun `the 4 historical system families are kept and old ids still resolve`() {
        assertEquals(listOf("sans", "serif", "monospace", "sans-serif-condensed"), FontCatalog.systemIds)
        assertEquals(TextFontFamily.SANS, TextFontFamily.fromId("sans"))
        assertEquals(TextFontFamily.SANS, TextFontFamily.fromId("font:inter"))      // unchanged rule
        assertEquals(TextFontFamily.SANS, TextFontFamily.fromId(null))
        assertEquals(null, TextFontFamily.fromIdOrNull("font:inter"))
        assertEquals(TextFontFamily.MONO, TextFontFamily.fromIdOrNull("monospace"))
        FontCatalog.systemIds.forEach { assertTrue(FontCatalog.isKnown(it)) }
    }

    // ---------------------------------------------------- files on disk

    @Test
    fun `every catalog entry has a REAL font resource and a REAL licence - nothing orphaned`() {
        val referenced = mutableSetOf<String>()
        val licences = mutableSetOf<String>()
        for (f in FontCatalog.bundled) {
            for (w in FontCatalog.Weight.entries) {
                val resName = f.resourceFor(w)
                assertTrue("$resName must be mapped to R.font", FontTypefaces.resourceIds.containsKey(resName))
                val file = resFont(resName)
                assertTrue("${file.path} must exist", file.isFile && file.length() > 1000)
                referenced += resName
            }
            val lic = asset(f.licenseAsset)
            assertTrue("${lic.path} must exist", lic.isFile)
            licences += f.licenseAsset
        }
        // No orphan font file: every .ttf in res/font is either the 3 UI
        // fonts of the theme or a catalog entry.
        val onDisk = File(root(), "src/main/res/font").listFiles()!!.map { it.name.removeSuffix(".ttf") }.toSet()
        val uiFonts = setOf("inter_tight_800", "noto_sans_mono_regular", "noto_sans_mono_bold", "noto_serif_italic")
        assertEquals("orphan fonts in res/font", emptySet<String>(), onDisk - referenced - uiFonts)
        assertEquals("catalog fonts missing from disk", emptySet<String>(), referenced - onDisk)
        // The 3 UI licences predate this round; every other licence belongs to a family.
        val licOnDisk = File(root(), "src/main/assets/licenses").listFiles()!!.map { "licenses/" + it.name }.toSet()
        val uiLicences = setOf("licenses/OFL-InterTight.txt", "licenses/OFL-NotoSansMono.txt", "licenses/OFL-NotoSerif.txt")
        assertEquals(emptySet<String>(), licOnDisk - licences - uiLicences)
        assertEquals(emptySet<String>(), licences - licOnDisk)
    }

    @Test
    fun `the font files are TrueType and the licences name their own licence`() {
        for (f in FontCatalog.bundled) {
            val file = resFont(f.regularRes)
            val head = file.inputStream().use { it.readNBytes(4) }
            assertTrue("${f.displayName}: not a TrueType file", FontImportRules.sfntKind(head) == "ttf")
            val text = asset(f.licenseAsset).readText()
            val apache = f.licenseAsset.contains("Apache")
            assertEquals("${f.displayName}: licence kind", apache, text.contains("Apache License"))
            assertEquals("${f.displayName}: OFL", !apache, text.contains("SIL Open Font License"))
            // 19 OFL + 3 Apache-2.0 (Permanent Marker, Rock Salt, Special Elite).
            if (apache) assertTrue(f.displayName in setOf("Permanent Marker", "Rock Salt", "Special Elite"))
        }
        assertEquals(3, FontCatalog.bundled.count { it.licenseAsset.contains("Apache") })
    }

    @Test
    fun `the bundled bytes - the APK increase is known`() {
        val bytes = FontCatalog.bundled
            .flatMap { f -> FontCatalog.Weight.entries.map { f.resourceFor(it) } }
            .toSet()
            .sumOf { resFont(it).length() }
        // 38 files, 2.0–2.3 MB (Latin subsets of the official files).
        assertTrue("bundled bytes $bytes", bytes in 2_000_000L..2_300_000L)
    }

    // ---------------------------------------------------- picker rules

    @Test
    fun `entries - system first, then bundled, then imported`() {
        val e = FontCatalog.entries(listOf("import:mine.ttf"))
        assertEquals(4 + 22 + 1, e.size)
        assertEquals(FontCatalog.Category.SYSTEM, e[0].category)
        assertEquals("font:inter", e[4].id)
        assertEquals("import:mine.ttf", e.last().id)
        assertEquals("mine", e.last().displayName)
        assertEquals("Playfair Display", FontCatalog.displayName("font:playfair-display"))
        assertEquals("Mono", FontCatalog.displayName("monospace"))
    }

    @Test
    fun `search is case- and accent-insensitive on the name`() {
        val e = FontCatalog.entries()
        assertEquals(listOf("font:dancing-script"), FontCatalog.filter(e, null, "dancing").map { it.id })
        assertEquals(listOf("font:cinzel", "font:cinzel-decorative"), FontCatalog.filter(e, null, "cinzel").map { it.id })
        // «manuscritas» is a category label, not a name — searching by name only.
        assertTrue(FontCatalog.filter(e, null, "manuscritas").isEmpty())
        assertEquals(0, FontCatalog.filter(e, FontCatalog.Category.SERIF, "anton").size)
        assertEquals(7, FontCatalog.filter(e, FontCatalog.Category.DISPLAY, "").size)
        assertEquals(22, FontCatalog.filter(e, null, "  ").size - 4)
    }

    @Test
    fun `recents - most recent first, no duplicates, capped at 6`() {
        var r = emptyList<String>()
        for (id in listOf("a", "b", "c", "a", "d", "e", "f", "g")) r = FontCatalog.Recents.touch(r, id)
        assertEquals(listOf("g", "f", "e", "d", "a", "c"), r)
        assertEquals(6, FontCatalog.Recents.MAX)
    }

    @Test
    fun `favourites toggle`() {
        val f1 = FontCatalog.Favorites.toggle(emptySet(), "font:inter")
        assertEquals(setOf("font:inter"), f1)
        assertEquals(setOf("font:inter", "font:lato"), FontCatalog.Favorites.toggle(f1, "font:lato"))
        assertEquals(emptySet<String>(), FontCatalog.Favorites.toggle(f1, "font:inter"))
    }

    // ---------------------------------------------------- id helpers

    @Test
    fun `imported ids round-trip and are recognised`() {
        assertTrue(FontCatalog.isImported("import:mine.ttf"))
        assertEquals("mine.ttf", FontCatalog.importedFileName("import:mine.ttf"))
        assertEquals("import:mine.ttf", FontCatalog.importedId("mine.ttf"))
        assertFalse(FontCatalog.isImported("font:inter"))
        assertFalse(FontCatalog.isKnown("import:"))          // blank file name
        assertTrue(FontCatalog.isKnown("import:mine.ttf"))
        assertTrue(FontCatalog.isKnown("font:oswald"))
        assertFalse(FontCatalog.isKnown("unknown-family"))
    }

    // ---------------------------------------------------- project JSON

    @Test
    fun `an overlay with a bundled or imported font round-trips through the project JSON`() {
        val project = OvgProject(
            id = "p", name = "p",
            clips = emptyList(),
            overlays = listOf(
                OverlayItem(id = "a", kind = OverlayKind.TEXT, text = "Olá", startMs = 0, endMs = 1000, fontFamily = "font:playfair-display"),
                OverlayItem(id = "b", kind = OverlayKind.TEXT, text = "Açores", startMs = 0, endMs = 1000, fontFamily = "import:mine.ttf"),
            ),
            audioClips = emptyList(),
            createdAtEpochMs = 0, updatedAtEpochMs = 0,
        )
        val json = Json.encodeToString(OvgProject.serializer(), project)
        assertTrue(json.contains("\"fontFamily\":\"font:playfair-display\""))
        val back = Json.decodeFromString(OvgProject.serializer(), json)
        assertEquals(project.overlays, back.overlays)
        // The default of a new overlay is still the historical sans.
        assertEquals("sans", OverlayItem(id = "x", kind = OverlayKind.TEXT, text = "", startMs = 0, endMs = 1).fontFamily)
    }
}
