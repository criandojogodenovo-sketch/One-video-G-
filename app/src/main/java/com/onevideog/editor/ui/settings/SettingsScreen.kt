package com.onevideog.editor.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.onevideog.editor.BuildConfig
import com.onevideog.editor.R
import com.onevideog.editor.data.ExportResolutionEnum
import com.onevideog.editor.data.LanguageMode
import com.onevideog.editor.data.SettingsRepository
import com.onevideog.editor.ui.common.OvgFilterChip
import com.onevideog.editor.ui.common.OvgRadioRow
import com.onevideog.editor.ui.common.OvgSectionCard
import com.onevideog.editor.ui.common.OvgTopBar

/**
 * Settings: language (pt/en/system, applied via AppCompat per-app locales and
 * persisted), default export resolution (pre-selected on the export screen),
 * about.
 *
 * v0.12.0 (chama): this was the app's ONLY LIGHT screen (the theme flipped
 * to the paper scheme here). v0.12.2 (RONDA 5, PONTO 5 — «Definições em
 * escuro, como o início»): it is DARK like every other screen — the same
 * radial vignette and the same dark Material scheme (MainActivity
 * PosterDark); the screen paints its background from LocalPosterVignette
 * like Início/Projetos. Every setting has a real effect:
 *  - Language   -> AppCompatDelegate.setApplicationLocales (persisted)
 *  - Resolution -> initial selection on the Export screen
 *  - Animações  -> the hero flame runs animated or freezes its static frame
 */
@Composable
fun SettingsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    onLocaleChanged: (LanguageMode) -> Unit,
) {
    val language by settings.language.collectAsState()
    val defaultRes by settings.defaultResolution.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            // v0.12.2 (PONTO 5): o fundo segue o TEMA (a vinheta escura, como
            // o Início) — era a cor sólida do esquema.
            .background(com.onevideog.editor.ui.theme.LocalPosterVignette.current),
    ) {
        OvgTopBar(title = stringResource(R.string.settings), onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(R.string.language),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            OvgSectionCard {
                OvgRadioRow(
                    label = stringResource(R.string.language_system),
                    selected = language == LanguageMode.SYSTEM,
                ) {
                    settings.setLanguage(LanguageMode.SYSTEM)
                    onLocaleChanged(LanguageMode.SYSTEM)
                }
                OvgRadioRow(
                    label = stringResource(R.string.portuguese),
                    selected = language == LanguageMode.PT,
                ) {
                    settings.setLanguage(LanguageMode.PT)
                    onLocaleChanged(LanguageMode.PT)
                }
                OvgRadioRow(
                    label = stringResource(R.string.english),
                    selected = language == LanguageMode.EN,
                ) {
                    settings.setLanguage(LanguageMode.EN)
                    onLocaleChanged(LanguageMode.EN)
                }
            }

            Text(
                stringResource(R.string.export_default_resolution),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            OvgSectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExportResolutionEnum.entries.forEach { res ->
                        OvgFilterChip(
                            selected = defaultRes == res,
                            onClick = { settings.setDefaultResolution(res) },
                            label = stringResource(res.labelRes),
                        )
                    }
                }
                Text(
                    stringResource(R.string.export_default_resolution_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            // v0.12.0 (chama): ANIMAÇÕES — the flame's animation toggle
            // (off = the SAME shader's static frame; the diagnostics and
            // diagnostics data stay untouched).
            Text(
                stringResource(R.string.flame_animations),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            OvgSectionCard {
                val flameAnimations by settings.flameAnimations.collectAsState()
                com.onevideog.editor.ui.common.OvgSwitchRow(
                    label = stringResource(R.string.flame_animations),
                    subtitle = stringResource(R.string.flame_animations_subtitle),
                    checked = flameAnimations,
                ) { settings.setFlameAnimations(it) }
            }

            // Temporary diagnostics (v0.2.3): opt-in, on-device evidence
            // collection for field debugging (toggle/copy/clear/export).
            DiagnosticsSection(settings = settings)

            Text(
                stringResource(R.string.about),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            OvgSectionCard {
                Column(modifier = Modifier.padding(vertical = 10.dp)) {
                    Text(
                        stringResource(R.string.app_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.version_label, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
