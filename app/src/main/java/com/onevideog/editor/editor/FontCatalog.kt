package com.onevideog.editor.editor

import com.onevideog.editor.data.TextFontFamily

/**
 * v0.12.2 (RONDA 5, PONTO 8 — «LETRAS»): the font CATALOG — pure data and
 * pure rules, JVM-tested (FontCatalogTest).
 *
 * Three sources of typefaces, ONE id space ([OverlayItem.fontFamily] keeps
 * being a String — old projects open unchanged):
 *
 *  - the 4 SYSTEM families that always existed ([TextFontFamily]:
 *    sans, serif, monospace, sans-serif-condensed) — kept as they were;
 *  - the BUNDLED families shipped in the APK (res/font, official files from
 *    Google Fonts, licence of each in assets/licenses) — id `font:<slug>`;
 *  - the IMPORTED files (.ttf/.otf/.zip — copied into the app's private
 *    storage) — id `import:<file name>`.
 *
 * Weights shipped: Regular and Bold where they exist; Montserrat and
 * Poppins also Light and Black. The typeface RESOLUTION (Android
 * Typeface objects, lazy, cached) lives in [FontTypefaces]; the import
 * rules in [FontImportRules].
 */
object FontCatalog {

    /** Prefix of a bundled family's id. */
    const val BUNDLED_PREFIX = "font:"

    /** Prefix of an imported file's id. */
    const val IMPORTED_PREFIX = "import:"

    /** The picker's categories (plus the system families). */
    enum class Category(val label: String) {
        SYSTEM("Sistema"),
        SANS("Sans"),
        SERIF("Serif"),
        DISPLAY("Destaque"),
        HANDWRITING("Manuscritas"),
        OTHER("Outras"),
    }

    /** The weights a family ships. */
    enum class Weight { LIGHT, REGULAR, BOLD, BLACK }

    /**
     * One bundled family: id, display name, category, the resource NAMES
     * (resolved to R.font ids in [BundledFontRes] — compile-time safe) and
     * the licence file shipped in assets/licenses.
     */
    data class Family(
        val id: String,
        val displayName: String,
        val category: Category,
        val regularRes: String,
        val boldRes: String?,
        val lightRes: String? = null,
        val blackRes: String? = null,
        val licenseAsset: String,
    ) {
        val weights: Set<Weight>
            get() = buildSet {
                add(Weight.REGULAR)
                if (boldRes != null) add(Weight.BOLD)
                if (lightRes != null) add(Weight.LIGHT)
                if (blackRes != null) add(Weight.BLACK)
            }

        /** The resource name for [weight] (Light/Black fall back to Regular/Bold). */
        fun resourceFor(weight: Weight): String = when (weight) {
            Weight.LIGHT -> lightRes ?: regularRes
            Weight.REGULAR -> regularRes
            Weight.BOLD -> boldRes ?: regularRes
            Weight.BLACK -> blackRes ?: boldRes ?: regularRes
        }
    }

    /** The 22 bundled families, in the owner's list and order. */
    val bundled: List<Family> = listOf(
        // Sans
        Family("font:inter", "Inter", Category.SANS, "font_inter_regular", "font_inter_bold", licenseAsset = "licenses/OFL-Inter.txt"),
        Family("font:roboto", "Roboto", Category.SANS, "font_roboto_regular", "font_roboto_bold", licenseAsset = "licenses/OFL-Roboto.txt"),
        Family("font:lato", "Lato", Category.SANS, "font_lato_regular", "font_lato_bold", licenseAsset = "licenses/OFL-Lato.txt"),
        Family("font:montserrat", "Montserrat", Category.SANS, "font_montserrat_regular", "font_montserrat_bold", "font_montserrat_light", "font_montserrat_black", "licenses/OFL-Montserrat.txt"),
        Family("font:poppins", "Poppins", Category.SANS, "font_poppins_regular", "font_poppins_bold", "font_poppins_light", "font_poppins_black", "licenses/OFL-Poppins.txt"),
        // Serif
        Family("font:playfair-display", "Playfair Display", Category.SERIF, "font_playfair_display_regular", "font_playfair_display_bold", licenseAsset = "licenses/OFL-PlayfairDisplay.txt"),
        Family("font:cinzel", "Cinzel", Category.SERIF, "font_cinzel_regular", "font_cinzel_bold", licenseAsset = "licenses/OFL-Cinzel.txt"),
        Family("font:cinzel-decorative", "Cinzel Decorative", Category.SERIF, "font_cinzel_decorative_regular", "font_cinzel_decorative_bold", licenseAsset = "licenses/OFL-CinzelDecorative.txt"),
        // Destaque
        Family("font:oswald", "Oswald", Category.DISPLAY, "font_oswald_regular", "font_oswald_bold", licenseAsset = "licenses/OFL-Oswald.txt"),
        Family("font:anton", "Anton", Category.DISPLAY, "font_anton_regular", null, licenseAsset = "licenses/OFL-Anton.txt"),
        Family("font:bebas-neue", "Bebas Neue", Category.DISPLAY, "font_bebas_neue_regular", null, licenseAsset = "licenses/OFL-BebasNeue.txt"),
        Family("font:archivo-black", "Archivo Black", Category.DISPLAY, "font_archivo_black_regular", null, licenseAsset = "licenses/OFL-ArchivoBlack.txt"),
        Family("font:staatliches", "Staatliches", Category.DISPLAY, "font_staatliches_regular", null, licenseAsset = "licenses/OFL-Staatliches.txt"),
        Family("font:righteous", "Righteous", Category.DISPLAY, "font_righteous_regular", null, licenseAsset = "licenses/OFL-Righteous.txt"),
        Family("font:bangers", "Bangers", Category.DISPLAY, "font_bangers_regular", null, licenseAsset = "licenses/OFL-Bangers.txt"),
        // Manuscritas
        Family("font:dancing-script", "Dancing Script", Category.HANDWRITING, "font_dancing_script_regular", "font_dancing_script_bold", licenseAsset = "licenses/OFL-DancingScript.txt"),
        Family("font:caveat", "Caveat", Category.HANDWRITING, "font_caveat_regular", "font_caveat_bold", licenseAsset = "licenses/OFL-Caveat.txt"),
        Family("font:permanent-marker", "Permanent Marker", Category.HANDWRITING, "font_permanent_marker_regular", null, licenseAsset = "licenses/Apache-2.0-PermanentMarker.txt"),
        Family("font:rock-salt", "Rock Salt", Category.HANDWRITING, "font_rock_salt_regular", null, licenseAsset = "licenses/Apache-2.0-RockSalt.txt"),
        // Outras
        Family("font:special-elite", "Special Elite", Category.OTHER, "font_special_elite_regular", null, licenseAsset = "licenses/Apache-2.0-SpecialElite.txt"),
        Family("font:press-start-2p", "Press Start 2P", Category.OTHER, "font_press_start_2p_regular", null, licenseAsset = "licenses/OFL-PressStart2P.txt"),
        Family("font:jetbrains-mono", "JetBrains Mono", Category.OTHER, "font_jetbrains_mono_regular", "font_jetbrains_mono_bold", licenseAsset = "licenses/OFL-JetBrainsMono.txt"),
    )

    private val byIdIndex: Map<String, Family> = bundled.associateBy { it.id }

    fun isBundled(id: String): Boolean = id in byIdIndex

    fun bundledById(id: String): Family? = byIdIndex[id]

    fun isImported(id: String): Boolean = id.startsWith(IMPORTED_PREFIX)

    /** The file name of an imported id (`import:<name>` → `<name>`). */
    fun importedFileName(id: String): String? =
        if (isImported(id)) id.removePrefix(IMPORTED_PREFIX).takeIf { it.isNotBlank() } else null

    fun importedId(fileName: String): String = IMPORTED_PREFIX + fileName

    /** True for any id the app knows how to resolve (system, bundled, imported). */
    fun isKnown(id: String): Boolean =
        TextFontFamily.fromIdOrNull(id) != null || isBundled(id) || importedFileName(id) != null

    /** A display name for any id: system families, bundled names, the file name. */
    fun displayName(id: String): String = when {
        TextFontFamily.fromIdOrNull(id) != null -> systemName(id)
        isBundled(id) -> byIdIndex.getValue(id).displayName
        isImported(id) -> importedFileName(id)!!.substringBeforeLast('.')
        else -> id
    }

    private fun systemName(id: String): String = when (TextFontFamily.fromId(id)) {
        TextFontFamily.SANS -> "Sans"
        TextFontFamily.SERIF -> "Serif"
        TextFontFamily.MONO -> "Mono"
        TextFontFamily.CONDENSED -> "Condensed"
    }

    /** The ids of the 4 system families, in the picker's order. */
    val systemIds: List<String> = TextFontFamily.entries.map { it.id }

    // ------------------------------------------------------ picker rules

    /** A row of the picker's grid. */
    data class Entry(val id: String, val displayName: String, val category: Category)

    /** Every entry (system + bundled + the [imported] ids) in catalog order. */
    fun entries(imported: List<String> = emptyList()): List<Entry> =
        systemIds.map { Entry(it, displayName(it), Category.SYSTEM) } +
            bundled.map { Entry(it.id, it.displayName, it.category) } +
            imported.map { Entry(it, displayName(it), Category.OTHER) }

    /**
     * The picker's filter: by category (null = all) and by a case-insensitive,
     * accent-insensitive query on the display name. Order is preserved.
     */
    fun filter(entries: List<Entry>, category: Category?, query: String): List<Entry> {
        val q = normalize(query).trim()
        return entries.filter { e ->
            (category == null || e.category == category) &&
                (q.isEmpty() || normalize(e.displayName).contains(q) || normalize(e.id).contains(q))
        }
    }

    /** Lower-case, accent-free (NFD → strip marks) — «manuscritas» finds both languages. */
    fun normalize(s: String): String =
        java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase()

    /**
     * «Recentes»: the most recently used ids first, newest on top, capped at
     * [Recents.MAX]. Pure — the Android side persists the result.
     */
    object Recents {
        const val MAX = 6

        fun touch(recents: List<String>, id: String): List<String> =
            (listOf(id) + recents.filter { it != id }).take(MAX)
    }

    /** «Favoritos»: a set of ids. */
    object Favorites {
        fun toggle(favorites: Set<String>, id: String): Set<String> =
            if (id in favorites) favorites - id else favorites + id
    }
}
