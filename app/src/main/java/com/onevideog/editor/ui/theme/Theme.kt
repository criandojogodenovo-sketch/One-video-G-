package com.onevideog.editor.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Flame Editor — identidade "cartaz" (poster), aprovada pelo proprietário
 * (2026-12). Substitui o tema escuro grafite/laranja-glazed do DESIGN_SPEC_v1
 * original e qualquer trabalho F3·1 anterior.
 *
 * Duas atmosferas, UM sistema:
 *  - SHELL claro (Início, Projetos, Ajustes): papel branco quente com uma
 *    única vinheta suave (radial #FFFFFF centro 45% → #E9E2DE), texto preto
 *    #111010, secundário #4A453D, linhas #C9C3BF.
 *  - EDITOR escuro (editor, exportação): radial #1D1B1A → #050505, texto
 *    #FAF8F5, secundário #C9C3BF.
 *
 * O acento é o laranja avermelhado #F23A12 — SÓ em acção primária, estado
 * activo e playhead. Sobre laranja o texto é SEMPRE preto (#111010).
 * Laranja pequeno sobre fundo claro é proibido (contraste WCAG < 4.5:1 —
 * ver WcagContrastTest).
 */

// ------------------------------------------------------------------ tokens

/** Laranja avermelhado — o único acento. */
val PosterOrange = Color(0xFFF23A12)

/** Preto do cartaz — texto sobre claro, contornos e sombra sólida. */
val PosterInk = Color(0xFF111010)

/** Branco quente — fundo claro e texto sobre escuro. */
val PosterPaper = Color(0xFFFAF8F5)

/** Texto secundário sobre claro. */
val PosterTextSecondary = Color(0xFF4A453D)

/** Linhas/hairlines (separadores de lista, contornos suaves). */
val PosterLine = Color(0xFFC9C3BF)

/** Fim escuro da vinheta clara (bordas do shell). */
val PosterPaperEdge = Color(0xFFE9E2DE)

/** Topo escuro do gradiente radial do editor. */
val PosterEditorTop = Color(0xFF1D1B1A)

/** Fundo profundo do editor. */
val PosterEditorDeep = Color(0xFF050505)

// ------------------------------------------------------------- backgrounds

/**
 * Vinheta suave do shell claro: radial #FFFFFF (centro, até 45%) → #E9E2DE.
 * Uso: `Modifier.background(PosterPaperVignette)`.
 */
val PosterPaperVignette: Brush = Brush.radialGradient(
    0.0f to Color(0xFFFFFFFF),
    0.45f to Color(0xFFFFFFFF),
    1.0f to PosterPaperEdge,
)

/** Vinheta do editor escuro: radial #1D1B1A → #050505. */
val PosterEditorVignette: Brush = Brush.radialGradient(
    0.0f to PosterEditorTop,
    1.0f to PosterEditorDeep,
)

// ------------------------------------------------------------------ schemes

/**
 * Shell claro — TODOS os 36 slots Material 3 definidos (nada cai no baseline
 * roxo do M3). `internal` para o ThemeSchemeTest fixar a identidade.
 */
internal val PosterLightScheme = lightColorScheme(
    // Acento — laranja avermelhado; texto sobre laranja é PRETO.
    primary = PosterOrange,
    onPrimary = PosterInk,
    primaryContainer = PosterOrange,
    onPrimaryContainer = PosterInk,
    inversePrimary = PosterOrange,
    // Neutro quente.
    secondary = PosterTextSecondary,
    onSecondary = PosterPaper,
    secondaryContainer = PosterPaperEdge,
    onSecondaryContainer = PosterInk,
    // Segundo acento — repete o laranja (não há segundo acento no cartaz).
    tertiary = PosterOrange,
    onTertiary = PosterInk,
    tertiaryContainer = Color(0xFFFFD9CD),
    onTertiaryContainer = PosterInk,
    // Papel + texto.
    background = PosterPaper,
    onBackground = PosterInk,
    surface = PosterPaper,
    onSurface = PosterInk,
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = PosterTextSecondary,
    surfaceTint = PosterPaper,          // sem tint de elevação
    surfaceDim = PosterPaperEdge,
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F1ED),
    surfaceContainer = PosterPaper,
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFEFEAE5),
    inverseSurface = PosterInk,
    inverseOnSurface = PosterPaper,
    // Erro — vermelho escuro para contraste ≥ 4.5:1 com texto branco.
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    // Contornos: preto forte (componentes), linhas suaves (hairlines).
    outline = PosterInk,
    outlineVariant = PosterLine,
    scrim = Color(0xCC111010),
)

/**
 * Editor escuro — radial #1D1B1A → #050505 com texto #FAF8F5 e secundário
 * #C9C3BF (aprovado nos prints do cartaz). 36/36 slots definidos.
 */
internal val PosterDarkScheme = darkColorScheme(
    // Acento — laranja avermelhado; texto sobre laranja é PRETO.
    primary = PosterOrange,
    onPrimary = PosterInk,
    primaryContainer = PosterOrange,
    onPrimaryContainer = PosterInk,
    inversePrimary = PosterOrange,
    // Neutro quente escuro.
    secondary = PosterLine,
    onSecondary = PosterInk,
    secondaryContainer = Color(0xFF2A2725),
    onSecondaryContainer = PosterLine,
    // Segundo acento — laranja.
    tertiary = PosterOrange,
    onTertiary = PosterInk,
    tertiaryContainer = Color(0xFF47231A),
    onTertiaryContainer = Color(0xFFF6B5A8),
    // Fundo profundo + texto branco quente.
    background = PosterEditorDeep,
    onBackground = PosterPaper,
    surface = Color(0xFF141312),
    onSurface = PosterPaper,
    surfaceVariant = PosterEditorTop,
    onSurfaceVariant = PosterLine,
    surfaceTint = PosterEditorTop,      // sem tint de elevação
    surfaceDim = Color(0xFF0A0909),
    surfaceBright = Color(0xFF2A2725),
    surfaceContainerLowest = PosterEditorDeep,
    surfaceContainerLow = Color(0xFF0E0D0C),
    surfaceContainer = Color(0xFF141312),
    surfaceContainerHigh = PosterEditorTop,
    surfaceContainerHighest = Color(0xFF272422),
    inverseSurface = PosterPaper,
    inverseOnSurface = PosterInk,
    // Erro — claro sobre escuro.
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF410002),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    // Contornos: linhas claras; contorno forte = branco quente.
    outline = PosterPaper,
    outlineVariant = PosterLine,
    scrim = Color(0xCC000000),
)

/**
 * Tema da app. `darkTheme = true` → editor escuro; `false` → shell claro.
 * Cada destino de navegação escolhe a sua atmosfera (home/settings claro,
 * editor/export escuro) — ver MainActivity.
 */
@Composable
fun OvgTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) PosterDarkScheme else PosterLightScheme,
        typography = OvgTypography,
        shapes = OvgShapes,
        content = content,
    )
}

/**
 * Barras de sistema por ecrã: o shell claro deixa as barras na cor do papel,
 * o editor/export escuras pintam-nas de #050505. Restaura a cor anterior ao
 * sair (navegação de volta ao shell).
 *
 * v0.11.1 (BUG 1 — «barra de estado branca sobre branco»): a COR das barras
 * nunca foi suficiente — os ÍCONES/timestamp têm de ser ESCUROS numa barra
 * clara e claros numa escura, senão o tema AppCompat DayNight (sem
 * windowLightStatusBar) deixa ícones BRANCOS sobre o papel #FAF8F5 e a barra
 * parece vazia. A aparência segue a luminância da cor pedida (regra pura
 * [systemBarIconsAreDark], JVM-testada) e é restaurada no dispose — a cor
 * E os ícones voltam ao estado anterior ao ecrã.
 */
@Composable
fun SystemBarsColor(color: Color) {
    val view = LocalView.current
    DisposableEffect(view, color) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val insetsController = WindowCompat.getInsetsController(window, view)
            val oldStatus = window.statusBarColor
            val oldNav = window.navigationBarColor
            val oldStatusIconsDark = insetsController.isAppearanceLightStatusBars
            val oldNavIconsDark = insetsController.isAppearanceLightNavigationBars
            val iconsDark = systemBarIconsAreDark(color)
            @Suppress("DEPRECATION")
            window.statusBarColor = color.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = color.toArgb()
            insetsController.isAppearanceLightStatusBars = iconsDark
            insetsController.isAppearanceLightNavigationBars = iconsDark
            onDispose {
                @Suppress("DEPRECATION")
                window.statusBarColor = oldStatus
                @Suppress("DEPRECATION")
                window.navigationBarColor = oldNav
                insetsController.isAppearanceLightStatusBars = oldStatusIconsDark
                insetsController.isAppearanceLightNavigationBars = oldNavIconsDark
            }
        } else {
            onDispose { }
        }
    }
}

/**
 * v0.11.1 (BUG 1): verdade quando os ícones das barras de sistema devem ser
 * ESCUROS — i.e. quando a própria barra é clara (luminância ≥ 0.5). Barra
 * escura → ícones claros. Pure — JVM-testada por SystemBarsContrastTest.
 */
fun systemBarIconsAreDark(barColor: Color): Boolean = barColor.luminance() >= 0.5f
