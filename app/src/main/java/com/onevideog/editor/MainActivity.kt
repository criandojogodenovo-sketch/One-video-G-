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
 * v0.11.0 (cartaz): duas atmosferas por destino — o SHELL (Início, Projetos,
 * Ajustes) é claro (papel #FAF8F5, vinheta suave); o EDITOR e a EXPORTAÇÃO
 * são escuros (radial #1D1B1A → #050505). O night mode do AppCompat fica em
 * NO para os recursos XML (fundo de janela) acompanharem o shell claro; os
 * ecrãs escuros pintam as barras de sistema através de [SystemBarsColor].
 */
class MainActivity : AppCompatActivity() {

    private lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(this)
        applyLocale(settings.language.value)

        setContent {
            LaunchedEffect(Unit) {
                // v0.11.0: o shell é claro — os recursos XML (fundo da janela,
                // barras) seguem o papel; os ecrãs escuros pintam as suas.
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
            OvgNavHost(
                settings = settings,
                applyLocale = { mode -> applyLocale(mode) },
            )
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

/** Atmosfera do shell: papel claro + barras de sistema claras. */
@Composable
private fun PosterShell(content: @Composable () -> Unit) {
    OvgTheme(darkTheme = false) {
        SystemBarsColor(color = PosterPaper)
        content()
    }
}

/** Atmosfera do editor: escuro + barras de sistema escuras. */
@Composable
private fun PosterDark(content: @Composable () -> Unit) {
    OvgTheme(darkTheme = true) {
        SystemBarsColor(color = PosterEditorDeep)
        content()
    }
}

@Composable
private fun OvgNavHost(
    settings: SettingsRepository,
    applyLocale: (LanguageMode) -> Unit,
) {
    val navController = rememberNavController()
    val editorViewModel: EditorViewModel = viewModel()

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
            PosterShell {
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
            PosterDark {
                EditorScreen(
                    projectId = projectId,
                    viewModel = editorViewModel,
                    onBack = { navController.popBackStack() },
                    onExport = { id -> navController.navigate("export/$id") },
                )
            }
        }
        composable(
            route = "export/{projectId}",
            arguments = listOf(navArgument("projectId") { }),
        ) { entry ->
            val projectId = entry.arguments?.getString("projectId").orEmpty()
            PosterDark {
                ExportScreen(
                    projectId = projectId,
                    viewModel = editorViewModel,
                    settings = settings,
                    onBack = { navController.popBackStack() },
                )
            }
        }
        composable("settings") {
            // v0.11.0: os Ajustes abrem a partir do Início — seguem o shell
            // claro. (Chega ao shell claro no commit das definições.)
            PosterShell {
                SettingsScreen(
                    settings = settings,
                    onBack = { navController.popBackStack() },
                    onLocaleChanged = { mode -> applyLocale(mode) },
                )
            }
        }
    }
}
