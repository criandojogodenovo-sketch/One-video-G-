package com.onevideog.editor.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.2 (RONDA 5, PONTO 5 — «Definições em escuro, como o início») — a
 * static source contract: the Settings route is wrapped by the SAME dark
 * atmosphere as Início/Projetos ([PosterDark] → [OvgTheme] dark → the dark
 * vignette), the screen paints its background from [LocalPosterVignette],
 * and the light scheme stays defined (no function disappears).
 *
 * RED on the pre-fix tree (the route used PosterLight). GREEN after.
 */
class SettingsDarkContractTest {

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `the settings route uses the dark atmosphere like the home`() {
        val activity = source("src/main/java/com/onevideog/editor/MainActivity.kt")
        val route = activity.substringAfter("composable(\"settings\") {")
            .substringBefore("}\n    }\n}")
        assertTrue("the Settings route must be wrapped in PosterDark", route.contains("PosterDark {"))
        assertFalse("the Settings route must NOT use PosterLight anymore", route.contains("PosterLight {"))
        // The home route uses the same wrapper — "como o início".
        val home = activity.substringAfter("composable(\"home\") {").substringBefore("composable(\n")
        assertTrue(home.contains("PosterDark {"))
    }

    @Test
    fun `the settings screen paints its background from the theme vignette`() {
        val screen = source("src/main/java/com/onevideog/editor/ui/settings/SettingsScreen.kt")
        assertTrue(screen.contains(".background(com.onevideog.editor.ui.theme.LocalPosterVignette.current)"))
    }

    @Test
    fun `the light scheme stays defined - no function disappears`() {
        val theme = source("src/main/java/com/onevideog/editor/ui/theme/Theme.kt")
        assertTrue(theme.contains("internal val PosterLightScheme = lightColorScheme("))
        val activity = source("src/main/java/com/onevideog/editor/MainActivity.kt")
        assertTrue(activity.contains("private fun PosterLight("))
        assertEquals(Color(0xFFFAF8F5), PosterLightScheme.background)
    }

    @Test
    fun `the settings text colours are the dark scheme's`() {
        // The dark scheme's text over the dark vignette's extremes is the
        // pair WcagContrastTest already pins (≥ 4.5:1) — the Settings now
        // inherit exactly those colours.
        assertEquals(Color(0xFFFAF8F5), PosterDarkScheme.onBackground)
        assertEquals(Color(0xFFC9C3BF), PosterDarkScheme.onSurfaceVariant)
    }
}
