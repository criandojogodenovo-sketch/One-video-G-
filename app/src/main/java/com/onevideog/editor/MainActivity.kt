package com.onevideog.editor

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.runtime.CompositionLocalProvider
import com.onevideog.editor.data.LanguageMode
import com.onevideog.editor.data.SettingsRepository
import com.onevideog.editor.editor.EditorViewModel
import com.onevideog.editor.ui.editor.EditorScreen
import com.onevideog.editor.ui.export.ExportScreen
import com.onevideog.editor.ui.home.ProjectsScreen
import com.onevideog.editor.ui.settings.SettingsScreen
import com.onevideog.editor.ui.theme.OvgTheme
import com.onevideog.editor.ui.theme.PosterEditorDeep
import com.onevideog.editor.ui.theme.PosterPaper
import com.onevideog.editor.ui.theme.SystemBarsColor

/**
 * Single-activity Compose app. Extends AppCompatActivity so that per-app
 * locales (AppCompatDelegate) work down to API 24 with autoStoreLocales.
 *
 * v0.12.0 (chama): ESCURO por defeito — Início, Projetos, Editor e
 * Exportação usam a vinheta escura (#1D1B1A → #0A0909); v0.12.2 (PONTO 5):
 * as DEFINIÇÕES também (todos os ecrãs escuros). O night mode
 * do AppCompat fica em NO (recursos XML claros onde a app é clara); os
 * ecrãs pintam as barras de sistema através de [SystemBarsColor].
 */
class MainActivity : AppCompatActivity() {

    private lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v0.12.2 (RONDA 5, PONTO 9 — «travagens»): the activity mark and the
        // frame-pacing monitor (FRAME_SLOW per screen, with/without animation).
        com.onevideog.editor.diag.AppStartup.markActivity(android.os.SystemClock.elapsedRealtime())
        com.onevideog.editor.diag.FramePacingMonitor.install(this)
        settings = SettingsRepository(this)
        applyLocale(settings.language.value)

        setContent {
            LaunchedEffect(Unit) {
                // v0.11.0: o shell é claro — os recursos XML (fundo da janela,
                // barras) seguem o papel; os ecrãs escuros pintam as suas.
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
            CompositionLocalProvider(
                LocalSettings provides settings,
            ) {
                OvgNavHost(
                    settings = settings,
                    applyLocale = { mode -> applyLocale(mode) },
                )
            }
        }
    }

    fun applyLocale(mode: LanguageMode) {
        val locales = when (mode) {
            LanguageMode.SYSTEM -> LocaleListCompat.getEmptyLocaleList()
            LanguageMode.PT -> LocaleListCompat.forLanguageTags("pt")
            LanguageMode.EN -> LocaleListCompat.forLanguageTags("en")
        }
        if (AppCompatDelegate.getApplicationLocales() != locales) {
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }
}

/** Access to the settings repository from composables. */
val LocalSettings = staticCompositionLocalOf<SettingsRepository> {
    error("SettingsRepository not provided")
}

/**
 * v0.12.0: a atmosfera DEFAULT — escuro (Início, Projetos, Editor,
 * Exportação) + barras de sistema escuras.
 * v0.12.2 (PONTO 5): também as Definições — TODOS os ecrãs são escuros.
 */
@Composable
private fun PosterDark(content: @Composable () -> Unit) {
    OvgTheme(darkTheme = true) {
        SystemBarsColor(color = PosterEditorDeep)
        content()
    }
}

/**
 * v0.12.0: só as DEFINIÇÕES — papel claro + barras claras.
 * v0.12.2 (PONTO 5): sem chamadores — as Definições passaram a escuras;
 * mantém-se (nenhuma função desaparece) para uma eventual preferência de
 * tema claro.
 */
@Composable
private fun PosterLight(content: @Composable () -> Unit) {
    OvgTheme(darkTheme = false) {
        SystemBarsColor(color = PosterPaper)
        content()
    }
}

/**
 * v0.12.1 (RONDA 4, PONTO 5 — crash «Cannot transition entry that is not
 * in the back stack»): a back/pop that can never crash. A second pop
 * arriving while the first pop's EXIT TRANSITION is still running (back
 * gesture + top-bar back, predictive back re-dispatching during the
 * pop-exit window) hit an entry the NavController had already taken off
 * the back stack — IllegalStateException. The editor exit is now gated
 * ONCE ([EditorViewModel.exitAndCleanup] — ExitOnceGate); this wrapper
 * is the belt-and-braces layer for EVERY screen's back.
 */
private fun backSafely(navController: androidx.navigation.NavHostController) {
    runCatching { navController.popBackStack() }
        .onFailure {
            com.onevideog.editor.diag.DiagnosticsLogger.w(
                "nav", "BACK_POP", null,
                "popBackStack rejected (entry already popping) — ignored",
                throwable = it,
            )
        }
}

@Composable
private fun OvgNavHost(
    settings: SettingsRepository,
    applyLocale: (LanguageMode) -> Unit,
) {
    val navController = rememberNavController()
    val editorViewModel: EditorViewModel = viewModel()
    // v0.12.2 (PONTO 9): the monitor knows whether the flame animates.
    androidx.compose.runtime.LaunchedEffect(settings) {
        settings.flameAnimations.collect { com.onevideog.editor.diag.FramePacingMonitor.setAnimations(it) }
    }

    // Transições suaves entre ecrãs — fade + slide curto, 200-350 ms,
    // amigas da GPU (sem shared-element, sem blur).
    NavHost(
        navController = navController,
        startDestination = "home",
        enterTransition = {
            fadeIn(tween(280)) + slideInVertically(tween(280)) { it / 22 }
        },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = {
            fadeIn(tween(280)) + slideInVertically(tween(280)) { -it / 22 }
        },
        popExitTransition = { fadeOut(tween(180)) + slideOutVertically(tween(220)) { it / 22 } },
    ) {
        composable("home") {
            androidx.compose.runtime.LaunchedEffect(Unit) { com.onevideog.editor.diag.FramePacingMonitor.setScreen("home") }
            PosterDark {
                ProjectsScreen(
                    onOpenProject = { id -> navController.navigate("editor/$id") },
                    onOpenSettings = { navController.navigate("settings") },
                    viewModel = editorViewModel,
                )
            }
        }
        composable(
            route = "editor/{projectId}",
            arguments = listOf(navArgument("projectId") { }),
        ) { entry ->
            val projectId = entry.arguments?.getString("projectId").orEmpty()
            androidx.compose.runtime.LaunchedEffect(Unit) { com.onevideog.editor.diag.FramePacingMonitor.setScreen("editor") }
            PosterDark {
                EditorScreen(
                    projectId = projectId,
                    viewModel = editorViewModel,
                    onBack = { backSafely(navController) },
                    onExport = { id -> navController.navigate("export/$id") },
                )
            }
        }
        composable(
            route = "export/{projectId}",
            arguments = listOf(navArgument("projectId") { }),
        ) { entry ->
            val projectId = entry.arguments?.getString("projectId").orEmpty()
            androidx.compose.runtime.LaunchedEffect(Unit) { com.onevideog.editor.diag.FramePacingMonitor.setScreen("export") }
            PosterDark {
                ExportScreen(
                    projectId = projectId,
                    viewModel = editorViewModel,
                    settings = settings,
                    onBack = { backSafely(navController) },
                )
            }
        }
        composable("settings") {
            androidx.compose.runtime.LaunchedEffect(Unit) { com.onevideog.editor.diag.FramePacingMonitor.setScreen("settings") }
            // v0.12.0: as Definições eram o ÚNICO ecrã claro (leitura de
            // texto longo, luz do dia) — todo o resto é escuro.
            // v0.12.2 (RONDA 5, PONTO 5 — «Definições em escuro, como o
            // início»): as Definições passam a ESCURAS como o Início/Projetos
            // (vinheta radial #1D1B1A → #0A0909, texto #FAF8F5) — o salto
            // claro→escuro ao abrir a página desaparece. O esquema claro
            // ([PosterLightScheme]) mantém-se definido (nenhuma função
            // desaparece); [PosterLight] fica sem chamadores.
            PosterDark {
                SettingsScreen(
                    settings = settings,
                    onBack = { backSafely(navController) },
                    onLocaleChanged = { mode -> applyLocale(mode) },
                )
            }
        }
    }
}
