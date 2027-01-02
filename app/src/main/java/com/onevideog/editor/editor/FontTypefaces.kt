package com.onevideog.editor.editor

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.onevideog.editor.R
import com.onevideog.editor.data.TextFontFamily
import com.onevideog.editor.diag.DiagnosticsLogger
import java.io.File
import java.util.LinkedHashMap

/**
 * v0.12.2 (RONDA 5, PONTO 8 — «LETRAS»): the ONE typeface resolver of the app
 * — preview AND export go through [OverlayBitmapRenderer.typefaceFor], which
 * delegates here for every non-system id, so the two pipelines cannot drift
 * (the v0.5.9 "one measurer" contract, extended to the bundled and imported
 * fonts).
 *
 * «Carregar as fontes só quando preciso»: nothing is loaded at startup. A
 * bundled family is read from its resource the first time a text asks for
 * it, and the Typeface is then kept in a small LRU ([TypefaceLruCache]); an
 * imported font is parsed from its file the same way.
 *
 * «Fonte em falta usa a predefinida e avisa»: an id that cannot be resolved
 * (an imported file that was deleted, an unknown id) renders with the
 * DEFAULT typeface, [Resolution.missing] is true, and a FONT_MISSING diag
 * event is logged once per id — the text sheet shows the warning.
 *
 * Weights: Regular and Bold where the family has them; Montserrat and
 * Poppins also Light and Black (the overlay's `bold` flag picks Bold — the
 * Light/Black files are reachable through [weightFor] for the picker's
 * previews and future weight controls).
 */
object FontTypefaces {

    /** What a resolution produced. */
    data class Resolution(val typeface: Typeface, val missing: Boolean, val bundled: Boolean)

    /** The bundled resource names → R.font ids (compile-time safe). */
    val resourceIds: Map<String, Int> = mapOf(
        "font_inter_regular" to R.font.font_inter_regular,
        "font_inter_bold" to R.font.font_inter_bold,
        "font_roboto_regular" to R.font.font_roboto_regular,
        "font_roboto_bold" to R.font.font_roboto_bold,
        "font_lato_regular" to R.font.font_lato_regular,
        "font_lato_bold" to R.font.font_lato_bold,
        "font_montserrat_light" to R.font.font_montserrat_light,
        "font_montserrat_regular" to R.font.font_montserrat_regular,
        "font_montserrat_bold" to R.font.font_montserrat_bold,
        "font_montserrat_black" to R.font.font_montserrat_black,
        "font_poppins_light" to R.font.font_poppins_light,
        "font_poppins_regular" to R.font.font_poppins_regular,
        "font_poppins_bold" to R.font.font_poppins_bold,
        "font_poppins_black" to R.font.font_poppins_black,
        "font_playfair_display_regular" to R.font.font_playfair_display_regular,
        "font_playfair_display_bold" to R.font.font_playfair_display_bold,
        "font_cinzel_regular" to R.font.font_cinzel_regular,
        "font_cinzel_bold" to R.font.font_cinzel_bold,
        "font_cinzel_decorative_regular" to R.font.font_cinzel_decorative_regular,
        "font_cinzel_decorative_bold" to R.font.font_cinzel_decorative_bold,
        "font_oswald_regular" to R.font.font_oswald_regular,
        "font_oswald_bold" to R.font.font_oswald_bold,
        "font_anton_regular" to R.font.font_anton_regular,
        "font_bebas_neue_regular" to R.font.font_bebas_neue_regular,
        "font_archivo_black_regular" to R.font.font_archivo_black_regular,
        "font_staatliches_regular" to R.font.font_staatliches_regular,
        "font_righteous_regular" to R.font.font_righteous_regular,
        "font_bangers_regular" to R.font.font_bangers_regular,
        "font_dancing_script_regular" to R.font.font_dancing_script_regular,
        "font_dancing_script_bold" to R.font.font_dancing_script_bold,
        "font_caveat_regular" to R.font.font_caveat_regular,
        "font_caveat_bold" to R.font.font_caveat_bold,
        "font_permanent_marker_regular" to R.font.font_permanent_marker_regular,
        "font_rock_salt_regular" to R.font.font_rock_salt_regular,
        "font_special_elite_regular" to R.font.font_special_elite_regular,
        "font_press_start_2p_regular" to R.font.font_press_start_2p_regular,
        "font_jetbrains_mono_regular" to R.font.font_jetbrains_mono_regular,
        "font_jetbrains_mono_bold" to R.font.font_jetbrains_mono_bold,
    )

    /** Installed once by the Application (OvgApp) — never at class-load. */
    @Volatile
    private var appContext: Context? = null

    /** Where the imported fonts live (filesDir/fonts). */
    @Volatile
    private var importedDir: File? = null

    private val cache = TypefaceLruCache<String, Resolution>(64)

    /** Ids already reported as missing (one diag event per id). */
    private val reportedMissing = HashSet<String>()

    /** Called from OvgApp.onCreate with the application context. */
    fun install(context: Context, fontsDir: File) {
        appContext = context.applicationContext
        importedDir = fontsDir
        cache.clear()
        reportedMissing.clear()
    }

    /** True once [install] ran (tests may run without it). */
    val installed: Boolean get() = appContext != null

    /** The directory of the imported fonts (null before install). */
    fun importedFontsDir(): File? = importedDir

    /**
     * The system typeface of the 4 historical families — the exact
     * pre-v0.12.2 rule, kept verbatim.
     */
    fun systemTypeface(familyId: String, bold: Boolean, italic: Boolean): Typeface {
        val base = when (TextFontFamily.fromId(familyId)) {
            TextFontFamily.SANS -> Typeface.DEFAULT
            TextFontFamily.SERIF -> Typeface.SERIF
            TextFontFamily.MONO -> Typeface.MONOSPACE
            TextFontFamily.CONDENSED -> runCatching {
                Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            }.getOrDefault(Typeface.DEFAULT)
        }
        val style = (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)
        return if (style == 0) base else Typeface.create(base, style)
    }

    /**
     * The weight an overlay's flags select: Regular by default, Bold when
     * `bold` (Light/Black are the extra weights of Montserrat/Poppins).
     */
    fun weightFor(bold: Boolean): FontCatalog.Weight =
        if (bold) FontCatalog.Weight.BOLD else FontCatalog.Weight.REGULAR

    /**
     * Resolve any family id. System ids use the historical rule; a bundled
     * family loads its resource file for the weight (lazily, cached); an
     * imported id parses its file; anything unresolvable falls back to the
     * DEFAULT typeface with [Resolution.missing] = true (and one diag event).
     */
    fun resolve(familyId: String, bold: Boolean, italic: Boolean): Resolution {
        if (TextFontFamily.fromIdOrNull(familyId) != null) {
            return Resolution(systemTypeface(familyId, bold, italic), missing = false, bundled = false)
        }
        val key = "$familyId|${weightFor(bold)}|$italic"
        cache.get(key)?.let { return it }
        val resolved = resolveUncached(familyId, bold, italic)
        cache.put(key, resolved)
        return resolved
    }

    private fun resolveUncached(familyId: String, bold: Boolean, italic: Boolean): Resolution {
        val base: Typeface? = when {
            FontCatalog.isBundled(familyId) -> {
                val family = FontCatalog.bundledById(familyId)
                val resName = family?.resourceFor(weightFor(bold))
                val resId = resName?.let { resourceIds[it] }
                val ctx = appContext
                if (resId == null || ctx == null) null
                else runCatching { ResourcesCompat.getFont(ctx, resId) }.getOrNull()
            }
            FontCatalog.isImported(familyId) -> {
                val name = FontCatalog.importedFileName(familyId)
                val dir = importedDir
                val file = if (name != null && dir != null) File(dir, name) else null
                if (file == null || !file.isFile || file.length() == 0L) null
                else runCatching { Typeface.createFromFile(file) }.getOrNull()
            }
            else -> null
        }
        if (base == null) return missing(familyId)
        val styled = if (italic) {
            runCatching { Typeface.create(base, Typeface.ITALIC) }.getOrDefault(base)
        } else {
            base
        }
        return Resolution(styled, missing = false, bundled = FontCatalog.isBundled(familyId))
    }

    private fun missing(familyId: String): Resolution {
        if (reportedMissing.add(familyId)) {
            DiagnosticsLogger.w(
                "text", "FONT_MISSING", null,
                "font not available — using the default typeface",
                meta = listOf("fontId" to familyId),
            )
        }
        return Resolution(Typeface.DEFAULT, missing = true, bundled = false)
    }

    /** True when [familyId] cannot be resolved right now (font missing). */
    fun isMissing(familyId: String): Boolean = resolve(familyId, bold = false, italic = false).missing

    /** The imported ids whose files exist in the imported dir (the picker's list). */
    fun importedIds(): List<String> {
        val dir = importedDir ?: return emptyList()
        val files = dir.listFiles { f -> f.isFile && FontImportRules.isFontFile(f.name) }
        return files?.sortedBy { it.name.lowercase() }?.map { FontCatalog.importedId(it.name) } ?: emptyList()
    }
}

/**
 * A tiny LRU cache (access order, bounded) — pure, JVM-tested
 * (TypefaceLruCacheTest). Used for the resolved Typefaces so a text layer
 * never re-reads its font file per layout.
 */
class TypefaceLruCache<K, V>(private val maxSize: Int) {
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxSize
    }

    fun get(key: K): V? = map[key]

    fun put(key: K, value: V) {
        map[key] = value
    }

    fun clear() = map.clear()

    val size: Int get() = map.size
}
