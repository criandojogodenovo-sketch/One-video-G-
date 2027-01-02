package com.onevideog.editor.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * v0.12.2 (RONDA 5, PONTO 6 — «Glass: painéis translúcidos, borda clara
 * fina, gradiente suave, identidade laranja/preto, texto legível. Sem
 * desfoque em tempo real sobre o vídeo»).
 *
 *  - the tokens: a TRANSLUCENT vertical gradient (two stops, both < 1),
 *    a THIN LIGHT border, an ORANGE accent line, 12 dp corners;
 *  - LEGIBILITY by arithmetic: the theme's text colours composited over
 *    the glass fill, over the two worst backdrops (pure white and pure
 *    black), at BOTH gradient stops — ≥ 4.5:1 (WCAG AA, the same
 *    luminance formula as WcagContrastTest);
 *  - NO real-time blur: no `Modifier.blur` / `BlurEffect` / `RenderEffect`
 *    anywhere under ui/ — the glass is draw-only;
 *  - the static contract: every bottom sheet goes through [FlameSheet],
 *    and the section cards, the timeline strip, the layer panel and the
 *    tool tiles are glass panels.
 */
class FlameGlassTest {

    // --------------------------------------------------------- tokens

    @Test
    fun `the fill is a translucent two-stop gradient`() {
        val top = FlameGlass.stopColor(atTop = true)
        val bottom = FlameGlass.stopColor(atTop = false)
        assertTrue("the top stop must be translucent", top.alpha < 1f && top.alpha > 0.5f)
        assertTrue("the bottom stop must be translucent", bottom.alpha < 1f && bottom.alpha > 0.5f)
        // The top is the warm surface, the bottom the deep background — a
        // SOFT gradient (the two colours are close in luminance).
        assertEquals(Color(0xFF1D1B1A).red, top.red, 0.001f)
        assertEquals(Color(0xFF0A0909).red, bottom.red, 0.001f)
        assertTrue(top.alpha >= bottom.alpha)
        // The border is a THIN LIGHT line; the accent is the orange.
        assertEquals(1f, FlameGlass.BORDER_DP.value, 0f)
        assertTrue(FlameGlass.borderColor.alpha in 0.1f..0.3f)
        assertEquals(0xFFFAF8F5.toInt(), FlameGlass.borderColor.copy(alpha = 1f).toArgb())
        assertEquals(2f, FlameGlass.ACCENT_DP.value, 0f)
        assertEquals(Color(0xFFF23A12).red, FlameGlass.accentColor.red, 0.001f)
    }

    // ---------------------------------------------------- legibility

    private fun channel(c: Float): Double {
        val v = c.toDouble()
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun `the glass text is legible over white and black at both gradient stops`() {
        val texts = listOf(
            "primary #FAF8F5" to Color(0xFFFAF8F5),
            "secondary #C9C3BF" to Color(0xFFC9C3BF),
        )
        val backdrops = listOf(
            "white" to Color(0xFFFFFFFF),
            "black" to Color(0xFF000000),
            "vignette top" to Color(0xFF1D1B1A),
            "vignette deep" to Color(0xFF0A0909),
        )
        for (atTop in listOf(true, false)) {
            val stop = FlameGlass.stopColor(atTop)
            for ((bn, backdrop) in backdrops) {
                val composited = FlameGlass.compositeOver(stop, backdrop)
                assertEquals(1f, composited.alpha, 0f)
                for ((tn, text) in texts) {
                    val r = ratio(text, composited)
                    assertTrue(
                        "TEXT $tn over glass(${if (atTop) "top" else "bottom"}) over $bn = $r — must be ≥ 4.5:1",
                        r >= 4.5,
                    )
                }
            }
        }
    }

    @Test
    fun `the orange accent is visible on the glass`() {
        // Over the app's own backdrops (the vignette, black) the accent
        // keeps the WCAG 1.4.11 graphic minimum (3:1) at both stops…
        for (atTop in listOf(true, false)) {
            for (backdrop in listOf(Color(0xFF1D1B1A), Color(0xFF0A0909), Color.Black)) {
                val composited = FlameGlass.compositeOver(FlameGlass.stopColor(atTop), backdrop)
                assertTrue(ratio(Color(0xFFF23A12), composited) >= 3.0)
            }
            // …and even over a pure-white frame directly under the line (no
            // scrim — the worst case) it stays a clearly visible 2.5:1+
            // (regression guard; the sheets' scrim darkens it further).
            val overWhite = FlameGlass.compositeOver(FlameGlass.stopColor(atTop), Color.White)
            assertTrue(ratio(Color(0xFFF23A12), overWhite) >= 2.5)
        }
    }

    @Test
    fun `compositeOver is the canvas source-over`() {
        val half = Color(0f, 0f, 0f, 0.5f)
        val over = FlameGlass.compositeOver(half, Color.White)
        // Compose's sRGB Color(float…) packs to 8 bits per component —
        // 0.5 lands on 127/255.
        assertEquals(0.5f, over.red, 0.01f)
        assertEquals(0.5f, over.green, 0.01f)
        assertEquals(0.5f, over.blue, 0.01f)
        // An opaque fill hides the backdrop entirely.
        val opaque = FlameGlass.compositeOver(Color(0xFF123456), Color.White)
        assertEquals(Color(0xFF123456).toArgb(), opaque.toArgb())
    }

    // -------------------------------------------------- no real-time blur

    @Test
    fun `nothing under ui blurs in real time`() {
        val root = listOf(
            File("src/main/java/com/onevideog/editor/ui"),
            File("app/src/main/java/com/onevideog/editor/ui"),
            File("../app/src/main/java/com/onevideog/editor/ui"),
        ).first { it.exists() }
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .filter {
                val t = it.readText()
                val code = t.lines().filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") }
                    .joinToString("\n")
                code.contains("Modifier.blur") || code.contains(".blur(") ||
                    code.contains("BlurEffect(") || code.contains("RenderEffect")
            }
            .map { it.name }
            .toList()
        assertTrue("real-time blur under ui/: $offenders", offenders.isEmpty())
    }

    // -------------------------------------------------- static contract

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `every bottom sheet goes through FlameGlass - no raw ModalBottomSheet outside the theme`() {
        val root = listOf(
            File("src/main/java/com/onevideog/editor/ui"),
            File("app/src/main/java/com/onevideog/editor/ui"),
            File("../app/src/main/java/com/onevideog/editor/ui"),
        ).first { it.exists() }
        val raw = root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") && it.parentFile?.name != "theme" }
            .filter { Regex("""(?<!fun )ModalBottomSheet\(""").containsMatchIn(it.readText()) }
            .map { it.name }
            .toList()
        assertTrue("raw ModalBottomSheet outside the theme: $raw", raw.isEmpty())
        // The three sheets of the editor use the shared glass sheet.
        for (rel in listOf(
            "src/main/java/com/onevideog/editor/ui/editor/ToolSheets.kt",
            "src/main/java/com/onevideog/editor/ui/editor/ClipSheets.kt",
            "src/main/java/com/onevideog/editor/ui/editor/EditorScreen.kt",
        )) {
            assertTrue("$rel must use FlameSheet", source(rel).contains("FlameSheet("))
        }
        val sheet = source("src/main/java/com/onevideog/editor/ui/theme/Glass.kt")
        assertTrue(sheet.contains("containerColor = Color.Transparent"))
        assertTrue(sheet.contains(".flameGlass(shape = shape)"))
    }

    @Test
    fun `the section cards, the timeline, the layer panel and the tool tiles are glass`() {
        assertTrue(source("src/main/java/com/onevideog/editor/ui/common/Common.kt").contains(".flameGlass()"))
        val strip = source("src/main/java/com/onevideog/editor/ui/editor/TimelineStrip.kt")
        assertTrue(strip.contains(".flameGlass(accentEdge = false)"))
        assertTrue(source("src/main/java/com/onevideog/editor/ui/editor/TransformQuickPanel.kt").contains(".flameGlass()"))
        val screen = source("src/main/java/com/onevideog/editor/ui/editor/EditorScreen.kt")
        val tile = screen.substringAfter("private fun CategoryTile(").substringBefore("private fun CategorySheet(")
        assertTrue(tile.contains(".flameGlass()"))
    }

    @Test
    fun `the glass is drawn with the theme's own identity - orange and black`() {
        assertEquals(PosterOrange, Color(0xFFF23A12))
        assertEquals(FlameGlass.bottomColor, PosterEditorDeep)
        assertEquals(FlameGlass.topColor, PosterEditorTop)
    }
}
