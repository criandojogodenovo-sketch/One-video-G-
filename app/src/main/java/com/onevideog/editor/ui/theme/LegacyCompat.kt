package com.onevideog.editor.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * FICHEIRO TEMPORÁRIO (v0.11.0, transição cartaz): aliases dos nomes antigos
 * para que cada commit do PR compile por si só. Os ecrãs migram para os
 * componentes novos (PosterButton/PosterSecondaryButton) nos seus próprios
 * commits — Editor (EXPORTAR) e Folhas/Exportação/Diagnóstico — e este
 * ficheiro desaparece no último deles. Nenhum símbolo daqui deve ser usado
 * em código novo.
 */

@Deprecated("Cartaz v0.11.0 — usar PosterInk (o texto sobre laranja é preto).")
val OnOrange: Color = PosterInk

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
