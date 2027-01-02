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
 * Flame Editor — identidade "chama" (v0.12.0), aprovada pelo proprietário
 * (mockup anexo, ronda de INTERFACE). Substitui o tema cartaz v0.11.0.
 *
 * Duas atmosferas, UM sistema:
 *  - ESCURO por defeito (Início, Projetos, Editor, Exportação): fundo
 *    radial #1D1B1A → #0A0909, superfícies #1A1817, linhas #3A3533,
 *    texto #FAF8F5, secundário #C9C3BF, destaque #F23A12.
 *  - CLARO só nas DEFINIÇÕES: a página de definições mantém o papel claro
 *    (leitura de texto longo, luz do dia) — papel #FAF8F5 com texto #111010
 *    e as mesmas linhas quentes.
 *
 * O acento é o laranja avermelhado #F23A12 — acção primária, estado
 * activo, playhead. Sobre laranja o texto é SEMPRE preto (#111010).
 * Cantos 12dp em tudo; o cartão herói do Início usa 20dp (ver Type.kt —
 * OvgShapes).
 */
// ------------------------------------------------------------------ tokens

/** Laranja avermelhado — o único acento. */
val PosterOrange = Color(0xFFF23A12)

/** Preto — texto sobre laranja e sobre o claro. */
val PosterInk = Color(0xFF111010)

/** Branco quente — texto sobre escuro; papel do claro. */
val PosterPaper = Color(0xFFFAF8F5)

/** Texto secundário sobre claro. */
val PosterTextSecondary = Color(0xFF4A453D)

/** Linhas do shell claro (hairlines suaves). */
val PosterLine = Color(0xFFC9C3BF)

/** Fim escuro da vinheta clara. */
val PosterPaperEdge = Color(0xFFE9E2DE)

/** Topo do gradiente radial do escuro. */
val PosterEditorTop = Color(0xFF1D1B1A)

/** Fundo profundo do escuro (v0.12.0: #0A0909). */
val PosterEditorDeep = Color(0xFF0A0909)

/** Superfície dos cartões/painéis sobre o fundo escuro (v0.12.0). */
val PosterSurface = Color(0xFF1A1817)

/** Linhas/bordas sobre o fundo escuro (v0.12.0: #3A3533). */
val PosterSurfaceLine = Color(0xFF3A3533)

// ------------------------------------------------------------- backgrounds

/** Vinheta do escuro: radial #1D1B1A → #0A0909. */
val PosterEditorVignette: Brush = Brush.radialGradient(
    0.0f to PosterEditorTop,
    1.0f to PosterEditorDeep,
)

/** Vinheta suave do claro (definições): radial #FFFFFF 45% → #E9E2DE. */
val PosterPaperVignette: Brush = Brush.radialGradient(
    0.0f to Color(0xFFFFFFFF),
    0.45f to Color(0xFFFFFFFF),
    1.0f to PosterPaperEdge,
)

/**
 * v0.12.1 (RONDA 4, PONTO 4 — «o fundo tem de seguir o tema»): the
 * theme-following background vignette. The Início/Projetos shell was
 * hard-wired to [PosterPaperVignette] — the LIGHT theme's paper — while
 * the app theme is DARK (v0.12.0): the whole shell rendered as a
 * near-white sheet under dark-theme text (#FAF8F5 on near-white —
 * near-zero contrast) and under #0A0909 system bars. Every screen now
 * reads its background brush from HERE: [OvgTheme] provides the DARK
 * vignette when darkTheme, the PAPER one when light.
 */
val LocalPosterVignette = androidx.compose.runtime.staticCompositionLocalOf<Brush> {
    PosterPaperVignette
}

// ------------------------------------------------------------------ schemes

/**
 * O esquema ESCURO (por defeito) — todos os slots Material 3 definidos.
 * `internal` para o ThemeSchemeTest fixar a identidade.
 */
internal val PosterDarkScheme = darkColorScheme(
    // Acento — laranja avermelhado; texto sobre laranja é PRETO.
    primary = PosterOrange,
    onPrimary = PosterInk,
    primaryContainer = PosterOrange,
    onPrimaryContainer = PosterInk,
    inversePrimary = PosterOrange,
    // Neutro quente escuro — secundário é o cinza quente.
    secondary = PosterLine,
    onSecondary = PosterInk,
    secondaryContainer = PosterSurface,
    onSecondaryContainer = PosterLine,
    // Segundo acento — repete o laranja (não há segundo acento).
    tertiary = PosterOrange,
    onTertiary = PosterInk,
    tertiaryContainer = Color(0xFF47231A),
    onTertiaryContainer = Color(0xFFF6B5A8),
    // Fundo profundo + texto branco quente.
    background = PosterEditorDeep,
    onBackground = PosterPaper,
    surface = PosterSurface,
    onSurface = PosterPaper,
    surfaceVariant = PosterEditorTop,
    onSurfaceVariant = PosterLine,
    surfaceTint = PosterSurface,      // sem tint de elevação
    surfaceDim = Color(0xFF0A0909),
    surfaceBright = Color(0xFF2A2725),
    surfaceContainerLowest = PosterEditorDeep,
    surfaceContainerLow = Color(0xFF141312),
    surfaceContainer = PosterSurface,
    surfaceContainerHigh = Color(0xFF22201E),
    surfaceContainerHighest = Color(0xFF2A2725),
    inverseSurface = PosterPaper,
    inverseOnSurface = PosterInk,
    // Erro — claro sobre escuro.
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF410002),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    // Contornos: linhas #3A3533; contorno forte = branco quente.
    outline = PosterPaper,
    outlineVariant = PosterSurfaceLine,
    scrim = Color(0xCC000000),
)

/**
 * O esquema CLARO (só definições) — todos os slots definidos, nada cai no
 * baseline roxo do M3.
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
    // Segundo acento — repete o laranja.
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
    // Erro — vermelho escuro para contraste ≥ 4.5:1 com branco.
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
 * O tema da app. `darkTheme = true` (DEFECTO v0.12.0) — Início, Projetos,
 * Editor e Exportação; `false` — apenas as Definições.
 */
@Composable
fun OvgTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(
        LocalPosterVignette provides if (darkTheme) PosterEditorVignette
        else PosterPaperVignette,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) PosterDarkScheme else PosterLightScheme,
            typography = OvgTypography,
            shapes = OvgShapes,
            content = content,
        )
    }
}

/**
 * Barras de sistema por ecrã: o escuro pinta-nas de #0A0909, as definições
 * claras na cor do papel. Restaura a cor anterior ao sair.
 *
 * v0.11.1 (BUG 1): a COR nunca é suficiente — a APARIÊNCIA dos ícones
 * segue a luminância ([systemBarIconsAreDark], JVM-testada): escura numa
 * barra clara, clara numa escura.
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
