package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.2 (RONDA 5, PONTO 3 — «Preview grande (pelo menos 40% da altura em
 * retrato): ferramentas numa linha com scroll, timeline compacta, painel da
 * camada fora do preview»).
 *
 * The pure arithmetic: with the chrome CAPPED at 60% of the window minus the
 * top bar, the weighted stage is ≥ 40% of the window on every portrait
 * phone, whatever the chrome holds (compact or not, panel or not). The
 * static contract (the repository's technique) pins the three layout
 * decisions: the layer panel OUTSIDE the preview, ONE scrollable tool line,
 * and the compact timeline.
 */
class EditorLayoutTest {

    // -------------------------------------------------- the 40% rule

    @Test
    fun `the chrome cap leaves the stage at least 40 percent of the window`() {
        for (window in listOf(640f, 660f, 720f, 780f, 840f, 900f, 960f)) {
            val cap = EditorLayout.chromeMaxHeightDp(window)
            // The stage with the chrome AT its cap is exactly 40%.
            assertEquals(0.4f * window, EditorLayout.stageHeightDp(window, cap), 0.01f)
            assertTrue(EditorLayout.stageKeepsMinimum(window, cap))
            // And with any smaller chrome it is MORE than 40%.
            for (chrome in listOf(0f, 100f, 200f, cap - 1f)) {
                assertTrue(
                    "window=$window chrome=$chrome",
                    EditorLayout.stageHeightDp(window, chrome) >= 0.4f * window - 0.01f,
                )
            }
            // A chrome LARGER than the cap is capped — never eats the stage.
            assertEquals(0.4f * window, EditorLayout.stageHeightDp(window, cap + 300f), 0.01f)
            assertTrue(EditorLayout.stageKeepsMinimum(window, cap + 300f))
        }
    }

    @Test
    fun `the old 140 dp floor is replaced by the 40 percent rule`() {
        // The v0.5.5 cap (window − 212) kept only 160 dp for the stage on a
        // 640 dp window (25%); the new cap keeps 256 dp (40%).
        val window = 640f
        val oldStage = window - EditorLayout.TOP_BAR_DP - (window - 212f)
        val newStage = EditorLayout.stageHeightDp(window, Float.MAX_VALUE)
        assertEquals(160f, oldStage, 0.01f)
        assertEquals(256f, newStage, 0.01f)
        assertTrue(newStage > oldStage)
    }

    // -------------------------------------------------- compact timeline

    @Test
    fun `a video-only project gets a 90 dp timeline - 130 dp back to the preview`() {
        assertEquals(90f, EditorLayout.timelineHeightDp(listOf(64f)), 0.01f)
        // The old fixed body was 220 dp.
        assertEquals(130f, 220f - EditorLayout.timelineHeightDp(listOf(64f)), 0.01f)
    }

    @Test
    fun `the timeline grows with the project's rows and caps at 170 dp`() {
        // VID 64 + SOM 38 + TEX 30 → 26 + 132 = 158.
        assertEquals(158f, EditorLayout.timelineHeightDp(listOf(64f, 38f, 30f)), 0.01f)
        // VID + 3 audio lanes (114) + 4 text lanes (120) + 4 image lanes (120):
        // 26 + 418 = 444 → capped at 170 (scrolls inside).
        assertEquals(
            EditorLayout.TIMELINE_COMPACT_MAX_DP,
            EditorLayout.timelineHeightDp(listOf(64f, 114f, 120f, 120f)),
            0.01f,
        )
        // Never below the ruler + the video row.
        assertEquals(90f, EditorLayout.timelineHeightDp(emptyList()), 0.01f)
    }

    @Test
    fun `the compact chrome fits under the cap on a 780 dp phone - with the panel`() {
        for (window in listOf(780f, 840f, 900f, 960f)) {
            val videoOnly = EditorLayout.chromeHeightDp(listOf(64f), layerSelected = false)
            val withPanel = EditorLayout.chromeHeightDp(listOf(64f, 38f, 30f), layerSelected = true)
            val cap = EditorLayout.chromeMaxHeightDp(window)
            // The whole compact chrome fits without scrolling…
            assertTrue("window=$window videoOnly=$videoOnly cap=$cap", videoOnly <= cap)
            assertTrue("window=$window withPanel=$withPanel cap=$cap", withPanel <= cap)
            // …and the resulting stage is comfortably above 40%.
            val stage = EditorLayout.stageHeightDp(window, withPanel)
            assertTrue("window=$window stage=$stage", stage >= 0.4f * window)
        }
    }

    @Test
    fun `a short 720 dp phone - the chrome may scroll a little but the stage keeps 40 percent`() {
        val window = 720f
        val withPanel = EditorLayout.chromeHeightDp(listOf(64f, 38f, 30f), layerSelected = true)
        val cap = EditorLayout.chromeMaxHeightDp(window)
        // Without the panel everything fits; with it the chrome scrolls a
        // few dp — and the stage still gets its 40%.
        assertTrue(EditorLayout.chromeHeightDp(listOf(64f), layerSelected = false) <= cap)
        assertTrue(EditorLayout.stageKeepsMinimum(window, withPanel))
        assertEquals(0.4f * window, EditorLayout.stageHeightDp(window, withPanel), 0.01f)
    }

    // -------------------------------------------------- static contract

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `the layer panel is OUTSIDE the preview - in the chrome below the stage`() {
        val screen = source("src/main/java/com/onevideog/editor/ui/editor/EditorScreen.kt")
        val stage = screen.substringAfter("val stageContent: @Composable () -> Unit = {")
            .substringBefore("val chromeBelow: @Composable () -> Unit = {")
        assertFalse("the stage box must NOT host the layer panel", stage.contains("TransformQuickPanel("))
        val chrome = screen.substringAfter("val chromeBelow: @Composable () -> Unit = {")
            .substringBefore("if (compactWindow) {")
        assertTrue(chrome.contains("TransformQuickPanel("))
        // It comes BEFORE the transport bar: between the preview and it.
        assertTrue(chrome.indexOf("TransformQuickPanel(") < chrome.indexOf("TransportBar(viewModel = viewModel)"))
    }

    @Test
    fun `the chrome is capped by the 40 percent rule`() {
        val screen = source("src/main/java/com/onevideog/editor/ui/editor/EditorScreen.kt")
        assertTrue(screen.contains("EditorLayout\n                        .chromeMaxHeightDp(windowMaxHeight.value).dp"))
        assertFalse("the old fixed cap is gone", screen.contains("heightIn(max = windowMaxHeight - 212.dp)"))
    }

    @Test
    fun `the tools are ONE scrollable line`() {
        val screen = source("src/main/java/com/onevideog/editor/ui/editor/EditorScreen.kt")
        val bar = screen.substringAfter("private fun CategoryBarRow(").substringBefore("private fun CategoryTile(")
        assertTrue(bar.contains(".horizontalScroll(rememberScrollState())"))
        assertTrue(bar.contains("TOOL_CATEGORIES.forEach { category ->"))
        assertTrue("no 3×2 grid anymore", !bar.contains("chunked(3)"))
        assertTrue(bar.contains("Modifier.width(TOOL_TILE_DP.dp)"))
    }

    @Test
    fun `the timeline body takes the compact height from EditorLayout`() {
        val strip = source("src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt")
        assertTrue(strip.contains(".timelineHeightDp(trackHeads.map { it.second }"))
        assertFalse("the fixed 220 dp body is gone", strip.contains(".height(220.dp)"))
    }
}
