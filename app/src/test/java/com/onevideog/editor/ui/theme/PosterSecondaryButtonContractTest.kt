package com.onevideog.editor.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * v0.12.3 (RONDA 6, PONTO 4 — «"Tentar novamente" (e outros
 * PosterSecondaryButton em escuro) com texto invisível: corrigir a cor no
 * componente»).
 *
 * The cause, in one sentence: the secondary button left the content colour
 * to its callers, and every caller wrote a bare `Text(stringResource(...))`
 * — which reads Material's LocalContentColor, whose default is BLACK when no
 * Surface is above; the app paints its own dark vignette instead of a
 * Surface, so every secondary button on the dark shell had black text on a
 * near-black background. The component now PROVIDES the content colour
 * (the scheme's onBackground — warm paper on the dark shell, ink on the
 * light one). RED on the pre-fix tree.
 */
class PosterSecondaryButtonContractTest {

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    private val visuals by lazy { source("src/main/java/com/onevideog/editor/ui/theme/Visuals.kt") }

    // --------------------------------------------------------- the component

    @Test
    fun `the secondary button provides the content colour itself`() {
        val button = visuals.substringAfter("fun PosterSecondaryButton(").substringBefore("fun Modifier.posterPanel(")
        // The parameter, defaulting to the scheme's content colour for backgrounds…
        assertTrue(button.contains("contentColor: Color = MaterialTheme.colorScheme.onBackground,"))
        // …is provided to the content as the LocalContentColor, around the Row.
        val provide = button.indexOf("CompositionLocalProvider(LocalContentColor provides contentColor) {")
        val row = button.indexOf("Row(", provide)
        assertTrue("the provider must exist", provide >= 0)
        assertTrue("the Row must sit inside the provider", row > provide)
        assertTrue(button.contains("content = content,"))
    }

    @Test
    fun `the provided colour is legible on the dark shell - and on the light one`() {
        // The same luminance formula as WcagContrastTest / FlameGlassTest.
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        fun luminance(color: Color): Double =
            0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
        fun ratio(a: Color, b: Color): Double {
            val la = luminance(a)
            val lb = luminance(b)
            return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
        }
        // Dark shell: the secondary button's face is transparent over the
        // vignette's two stops and the surfaces.
        val darkBackdrops = listOf(
            "PosterEditorTop" to PosterEditorTop,
            "PosterEditorDeep" to PosterEditorDeep,
            "dark surface" to PosterDarkScheme.surface,
        )
        for ((name, backdrop) in darkBackdrops) {
            val r = ratio(PosterDarkScheme.onBackground, backdrop)
            assertTrue("dark: content vs $name = $r — must be ≥ 4.5:1", r >= 4.5)
        }
        // Light shell: ink on paper.
        assertTrue(ratio(PosterLightScheme.onBackground, PosterPaper) >= 4.5)
        assertTrue(ratio(PosterLightScheme.onBackground, PosterLightScheme.background) >= 4.5)
    }

    @Test
    fun `the OLD default - Material's black LocalContentColor - was invisible on the dark shell`() {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        fun luminance(color: Color): Double =
            0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
        fun ratio(a: Color, b: Color): Double {
            val la = luminance(a)
            val lb = luminance(b)
            return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
        }
        // LocalContentColor's default in Material 3 is Color.Black: a bare
        // Text under the dark vignette had this contrast — below the 3:1
        // graphic minimum, let alone the 4.5:1 text minimum.
        val old = ratio(Color.Black, PosterEditorDeep)
        assertTrue("old contrast $old", old < 1.5)
        // The new default is the scheme's own background-content colour.
        assertEquals(PosterDarkScheme.onBackground, PosterPaper)
    }

    // ------------------------------------------------------------- the callers

    @Test
    fun `the callers' bare texts are exactly what the component now colours`() {
        val export = source("src/main/java/com/onevideog/editor/ui/export/ExportScreen.kt")
        // "Tentar novamente" — the reported button.
        assertTrue(export.contains("Text(stringResource(R.string.retry))"))
        val diagnostics = source("src/main/java/com/onevideog/editor/ui/settings/DiagnosticsSection.kt")
        assertTrue(diagnostics.contains("Text(stringResource(R.string.diag_copy_report))"))
        // None of the callers passed a content colour before (they could not):
        // the component is the one place that decides it.
        for (rel in listOf(
            "src/main/java/com/onevideog/editor/ui/export/ExportScreen.kt",
            "src/main/java/com/onevideog/editor/ui/settings/DiagnosticsSection.kt",
            "src/main/java/com/onevideog/editor/ui/home/ProjectsScreen.kt",
        )) {
            val text = source(rel)
            val calls = Regex("""PosterSecondaryButton\(""").findAll(text).count()
            assertTrue("$rel has secondary buttons", calls > 0)
            assertEquals("$rel: no caller overrides the component's content colour", 0, Regex("""contentColor =""").findAll(text).count())
        }
    }
}
