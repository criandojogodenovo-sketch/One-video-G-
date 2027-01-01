package com.onevideog.editor.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.1 (RONDA 4, PONTO 4 — «Início e Projetos usam PosterPaperVignette
 * no tema escuro; o fundo tem de seguir o tema») — the theme-following
 * background, asserted as a static source contract (same technique as
 * ShaderUniformContractTest):
 *
 *  - [OvgTheme] provides [LocalPosterVignette] — the DARK vignette when
 *    darkTheme, the PAPER one when light;
 *  - every screen ROOT paints its background from LocalPosterVignette
 *    (NONE hard-codes PosterPaperVignette/PosterEditorVignette anymore —
 *    the ProjectsScreen shell was hard-wired to the LIGHT paper while the
 *    app theme is DARK: near-white sheet, near-zero-contrast text,
 *    dark system bars over a light sheet).
 *
 * RED on the pre-fix tree (ProjectsScreen used PosterPaperVignette;
 * Editor/Export hard-coded PosterEditorVignette). GREEN after.
 *
 * The CONTRAST of each theme's text over its own vignette extremes is
 * separately pinned by WcagContrastTest (both themes).
 */
class ThemeVignetteContractTest {

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `OvgTheme provides the DARK vignette when dark and the PAPER one when light`() {
        val theme = source("src/main/java/com/onevideog/editor/ui/theme/Theme.kt")
        assertTrue(
            "OvgTheme must provide LocalPosterVignette — if(darkTheme) the " +
                "editor vignette, else the paper one",
            theme.contains("LocalPosterVignette provides if (darkTheme) PosterEditorVignette") &&
                theme.contains("else PosterPaperVignette"),
        )
    }

    @Test
    fun `the Início and Projetos shell paints its background from the theme`() {
        val shell = source("src/main/java/com/onevideog/editor/ui/home/ProjectsScreen.kt")
        assertTrue(
            "the ProjectsScreen root must read LocalPosterVignette.current",
            shell.contains(".background(LocalPosterVignette.current)"),
        )
        assertFalse(
            "the shell must NOT hard-code the LIGHT paper vignette (it sits " +
                "under the DARK theme)",
            shell.contains("PosterPaperVignette") || shell.contains("PosterEditorVignette"),
        )
    }

    @Test
    fun `the editor screen paints its background from the theme`() {
        val screen = source("src/main/java/com/onevideog/editor/ui/editor/EditorScreen.kt")
        assertTrue(screen.contains(".background(LocalPosterVignette.current)"))
        assertFalse(screen.contains("PosterEditorVignette"))
    }

    @Test
    fun `the export screen paints its background from the theme`() {
        val screen = source("src/main/java/com/onevideog/editor/ui/export/ExportScreen.kt")
        assertTrue(screen.contains(".background(LocalPosterVignette.current)"))
        assertFalse(screen.contains("PosterEditorVignette"))
    }

    @Test
    fun `no screen outside the theme module hard-codes a vignette`() {
        // Sweep every screen source: the vignettes are only referenced by
        // Theme.kt (definition + provider). Any other file hard-coding one
        // is a screen that stopped following the theme.
        val root = listOf(
            File("src/main/java"), File("app/src/main/java"), File("../app/src/main/java"),
        ).first { it.exists() }
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .filter { it.parentFile?.path?.contains("/ui/theme") == false }
            .filter {
                val t = it.readText()
                t.contains("PosterPaperVignette") || t.contains("PosterEditorVignette")
            }
            .map { it.name }
            .toList()
        assertTrue("screens hard-coding a vignette: $offenders", offenders.isEmpty())
    }
}
