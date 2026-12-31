package com.onevideog.editor.ui.theme

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * FICHEIRO TEMPORÁRIO (v0.11.0, transição cartaz): aliases dos nomes antigos
 * para que cada commit do PR compile por si só. Os ecrãs migram para os
 * componentes novos (PosterButton/PosterSecondaryButton) nos seus próprios
 * commits — Início, Projetos, Editor, Folhas — e este ficheiro desaparece no
 * último deles. Nenhum símbolo daqui deve ser usado em código novo.
 */

@Deprecated("Cartaz v0.11.0 — usar PosterInk (o texto sobre laranja é preto).")
val OnOrange: Color = PosterInk

@Deprecated("Cartaz v0.11.0 — usar PosterOrange.")
val OrangeMid: Color = PosterOrange

@Deprecated("Cartaz v0.11.0 — usar PosterPaper (texto sobre escuro).")
val TextPrimary: Color = PosterPaper

@Deprecated("Cartaz v0.11.0 — usar PosterLine (secundário do editor escuro).")
val TextSecondary: Color = PosterLine

@Deprecated("Cartaz v0.11.0 — usar PosterTextSecondary/PosterLine conforme o fundo.")
val TextFaint: Color = PosterLine

@Deprecated("Cartaz v0.11.0 — usar PosterLine.")
val EdgeLight: Color = PosterLine

@Deprecated("Cartaz v0.11.0 — usar PosterEditorDeep.")
val BgDeep: Color = PosterEditorDeep

@Deprecated("Cartaz v0.11.0 — usar PosterEditorTop.")
val BgElevated: Color = PosterEditorTop

/** Botão principal antigo → PosterButton (sombra sólida, cantos rectos). */
@Deprecated("Cartaz v0.11.0 — usar PosterButton (o parâmetro shape é ignorado).")
@Composable
fun GlazedOrangeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") shape: Shape? = null,
    @Suppress("UNUSED_PARAMETER") elevation: Dp = 0.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    PosterButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

/** Botão secundário antigo → PosterSecondaryButton (transparente, contorno 1dp). */
@Deprecated("Cartaz v0.11.0 — usar PosterSecondaryButton (o parâmetro shape é ignorado).")
@Composable
fun GraphiteButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") shape: Shape? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    PosterSecondaryButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

/** Hairline antigo → contorno 1dp em PosterLine (removido no commit Início). */
@Deprecated("Cartaz v0.11.0 — usar border/posterPanel.", level = DeprecationLevel.WARNING)
fun Modifier.litEdge(
    shape: Shape,
    @Suppress("UNUSED_PARAMETER") color: Color = Color.White,
    @Suppress("UNUSED_PARAMETER") topAlpha: Float = 0.30f,
    @Suppress("UNUSED_PARAMETER") bottomAlpha: Float = 0.04f,
    width: Dp = 1.dp,
): Modifier = border(width, PosterLine, shape)

/** Glow antigo → no-op (o cartaz só usa sombras sólidas nos botões). */
@Deprecated("Cartaz v0.11.0 — sem glow; usar PosterButton.", level = DeprecationLevel.WARNING)
fun Modifier.softGlow(
    @Suppress("UNUSED_PARAMETER") elevation: Dp = 10.dp,
    @Suppress("UNUSED_PARAMETER") shape: Shape,
    @Suppress("UNUSED_PARAMETER") tint: Color = PosterOrange,
): Modifier = this

/** Press-scale antigo → no-op (o cartaz "desce" para a sombra em vez de encolher). */
@Deprecated("Cartaz v0.11.0 — sem scale; o PosterButton desce para a sombra.", level = DeprecationLevel.WARNING)
fun Modifier.pressScale(
    @Suppress("UNUSED_PARAMETER") interactionSource: MutableInteractionSource,
    @Suppress("UNUSED_PARAMETER") pressedScale: Float = 0.97f,
): Modifier = this

/** Wordmark antigo → plano, Inter Tight 800, laranja (removido no commit Início). */
@Deprecated("Cartaz v0.11.0 — a marca passa a ser texto no cabeçalho (commit Início).")
@Composable
fun FlameWordmarkAnimation(
    @Suppress("UNUSED_PARAMETER") fontSize: TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") entranceDelayMs: Long = 0,
    @Suppress("UNUSED_PARAMETER") letterStaggerMs: Long = 0,
) {
    Text(
        text = "Flame",
        style = MaterialTheme.typography.headlineLarge.copy(
            fontWeight = FontWeight.Black,
        ),
        color = PosterOrange,
        modifier = modifier,
    )
}
