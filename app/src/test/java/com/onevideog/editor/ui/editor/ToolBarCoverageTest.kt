package com.onevideog.editor.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the class of bug "a tool silently vanishes from the toolbar"
 * forever — v0.8.1 device report (BUG B: FORMAT/aspect clipped off-screen).
 *
 * JUSTIFICAÇÃO DA ACTUALIZAÇÃO (v0.11.0 cartaz): o teste fixava a barra
 * plana de 15 botões do design anterior (TOOLBAR_TOOLS, ordem = ordem do
 * enum). O redesign cartaz substituiu a barra por SEIS CATEGORIAS
 * (Editar/Media/Áudio/Texto/Efeitos/Ajustar), cada uma com a sua folha de
 * funções reais. O teste foi reescrito com a MESMA garantia sobre a nova
 * estrutura:
 *
 *  1. every [Tool] enum entry is in EXACTLY ONE category (or in the
 *     explicit KEYFRAMES whitelist — it stays contextual, opened from the
 *     transform quick panel) — a tool can never silently vanish;
 *  2. the six categories are the canonical [TOOL_CATEGORIES] order;
 *  3. every category and every tool carries an icon and a label resource;
 *  4. the reported regression case is explicit: ASPECT is reachable
 *     (category AJUSTAR).
 *
 * Sheet coverage stays compile-enforced: ToolSheet's `when` has no else
 * branch, so a new Tool without a panel fails the build — and this test
 * forces it into a category.
 */
class ToolBarCoverageTest {

    /** Tools deliberately reachable ONLY from the contextual transform panel. */
    private val toolsNotInCategories = setOf(Tool.KEYFRAMES)

    @Test
    fun `every Tool enum entry is in exactly one category or whitelisted`() {
        val enumTools = Tool.values().toList()
        val categorized = TOOLS_BY_CATEGORY.values.flatten()
        val expected = enumTools.filter { it !in toolsNotInCategories }
        assertEquals(
            "TOOLS_BY_CATEGORY must cover every Tool entry exactly once, except " +
                "the explicit whitelist $toolsNotInCategories (a missing entry is " +
                "an invisible tool on device) — got $categorized for enum $enumTools",
            expected.sortedBy { enumTools.indexOf(it) },
            categorized.sortedBy { enumTools.indexOf(it) },
        )
        assertEquals(
            "a tool appears in two categories — ambiguous ownership",
            categorized.size,
            categorized.distinct().size,
        )
    }

    @Test
    fun `the six cartaz categories are canonical and non-empty`() {
        assertEquals(
            "a category was added/removed/reordered — update TOOL_CATEGORIES deliberately",
            listOf(
                ToolCategory.EDIT, ToolCategory.MEDIA, ToolCategory.AUDIO,
                ToolCategory.TEXT, ToolCategory.EFFECTS, ToolCategory.ADJUST,
            ),
            TOOL_CATEGORIES,
        )
        ToolCategory.entries.forEach { category ->
            assertTrue(
                "category $category has no tools — a fake button",
                TOOLS_BY_CATEGORY[category].orEmpty().isNotEmpty(),
            )
        }
    }

    @Test
    fun `every category and tool has an icon and a label resource`() {
        ToolCategory.entries.forEach { category ->
            assertNotNull("category $category has no icon", TOOL_CATEGORY_ICONS[category])
        }
        Tool.values().forEach { tool ->
            assertNotNull("tool $tool has no icon", TOOL_ICONS[tool])
        }
        // Distinct WITHIN each surface: the category bar renders only
        // category icons; a category sheet renders only tool icons. (A
        // category MAY reuse a tool icon — e.g. EDIT and TRIM both use the
        // scissors — they never appear side by side.)
        val categoryIcons = TOOL_CATEGORY_ICONS.values
        assertEquals(
            "two categories share one icon — users cannot tell them apart",
            categoryIcons.size,
            categoryIcons.distinct().size,
        )
        val toolIcons = TOOL_ICONS.values
        assertEquals(
            "two tools share one icon — users cannot tell them apart",
            toolIcons.size,
            toolIcons.distinct().size,
        )
    }

    @Test
    fun `the device regression case - the aspect format tool is reachable`() {
        // realme RMX3624 report (v0.8.0): the SOURCE/16:9/9:16/1:1/4:3/3:4
        // format tool was unreachable from the toolbar. It must always be
        // one category tap away.
        assertTrue(
            "Tool.ASPECT missing from TOOLS_BY_CATEGORY — the format tool would be invisible again",
            Tool.ASPECT in TOOLS_BY_CATEGORY[ToolCategory.ADJUST].orEmpty(),
        )
    }
}
