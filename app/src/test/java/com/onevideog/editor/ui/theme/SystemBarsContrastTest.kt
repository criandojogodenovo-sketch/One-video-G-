package com.onevideog.editor.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.11.1 (BUG 1 — «barra de estado branca sobre branco»): a regra pura que
 * decide a APARIÊNCIA dos ícones das barras de sistema a partir da cor da
 * barra. Ícones escuros em barra clara, claros em barra escura — a cor da
 * barra sozinha nunca é suficiente (o tema XML não define
 * windowLightStatusBar, por isso o default são ícones BRANCOS, invisíveis
 * sobre o papel).
 */
class SystemBarsContrastTest {

    @Test
    fun `barra clara - os icones sao escuros`() {
        assertTrue(systemBarIconsAreDark(PosterPaper)) // #FAF8F5
        assertTrue(systemBarIconsAreDark(Color(0xFFFFFFFF)))
        assertTrue(systemBarIconsAreDark(PosterPaperEdge)) // #E9E2DE
    }

    @Test
    fun `barra escura - os icones sao claros`() {
        assertFalse(systemBarIconsAreDark(PosterEditorDeep)) // #050505
        assertFalse(systemBarIconsAreDark(PosterEditorTop)) // #1D1B1A
        assertFalse(systemBarIconsAreDark(Color(0xFF141312))) // superfície
    }

    @Test
    fun `o limite e a luminancia relativa 0_5`() {
        // #CCCCCC: luminância relativa ≈ 0.60 (clareza suficiente para ícones
        // escuros); #444444 ≈ 0.06 (escuridão suficiente para ícones claros).
        assertTrue(systemBarIconsAreDark(Color(0xFFCCCCCC)))
        assertFalse(systemBarIconsAreDark(Color(0xFF444444)))
    }
}
