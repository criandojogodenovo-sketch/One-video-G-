package com.onevideog.editor.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Vocabulário visual "cartaz" (v0.11.0) — substitui o kit glazed/graphite.
 *
 * Regras dos componentes (aprovadas nos prints):
 *  - cantos RECTOS em todo o lado;
 *  - botão principal: laranja #F23A12, contorno preto 2dp, sombra sólida
 *    deslocada 5dp SEM desfoque; ao premir, o botão "desce" para a sombra;
 *  - botão secundário: transparente, contorno 1dp;
 *  - listas separadas por linhas (sem cartões arredondados);
 *  - toque mínimo 48dp.
 *
 * Tudo é barato por desenho (drawBehind + graphicsLayer): sem blur, sem
 * shaders, uma recomposição por evento de toque.
 */

/** Ripple-free click que continua a alimentar o interaction source. */
fun Modifier.clickableNoRipple(
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
): Modifier = composed {
    clickable(
        interactionSource = interactionSource,
        indication = null,
        onClick = onClick,
    )
}

/**
 * Botão PRINCIPAL do cartaz. A face desce sobre a sombra quando premida:
 * a sombra é desenhada por baixo (drawBehind) e a posição local dela recua
 * na mesma proporção do deslocamento da face — em repouso fica 5dp abaixo
 * à direita, ao premir é totalmente coberta (o botão "assenta" nela).
 *
 * A cor do conteúdo é responsabilidade do chamador (sobre laranja é SEMPRE
 * preto — `MaterialTheme.colorScheme.onPrimary`).
 */
@Composable
fun PosterButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = MaterialTheme.colorScheme.primary,
    containerBorder: Color = MaterialTheme.colorScheme.outline,
    outlineWidth: Dp = 2.dp,
    shadowOffset: Dp = 5.dp,
    minHeight: Dp = 48.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    val pressed by interactionSource.collectIsPressedAsState()
    // 100 ms — dentro da faixa 80–120 ms do press; motion só na draw phase.
    val drop by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = 100),
        label = "posterDrop",
    )
    val shadowPx = with(LocalDensity.current) { shadowOffset.toPx() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .graphicsLayer {
                translationX = drop * shadowPx
                translationY = drop * shadowPx
                alpha = if (enabled) 1f else 0.4f
            }
            .drawBehind {
                // Sombra sólida deslocada, SEM desfoque. À medida que a face
                // desce (translation = drop*offset), a sombra local recua
                // (1-drop)*offset — fica parada no sítio e é coberta no fim.
                val s = shadowPx * (1f - drop)
                drawRect(
                    color = PosterInk,
                    topLeft = Offset(s, s),
                    size = size,
                )
            }
            .background(container)
            .border(outlineWidth, containerBorder)
            .heightIn(min = minHeight)
            .clickableNoRipple(interactionSource) { if (enabled) onClick() }
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Botão SECUNDÁRIO do cartaz: transparente, contorno 1dp. A premir dá um
 * pequeno "assentar" de 2dp (a mesma linguagem do primário, mais discreta).
 * A cor do contorno segue o esquema (preto no shell claro, branco quente no
 * editor escuro); a do conteúdo é do chamador.
 */
@Composable
fun PosterSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = Color.Transparent,
    outlineColor: Color = MaterialTheme.colorScheme.outline,
    outlineWidth: Dp = 1.dp,
    shadowOffset: Dp = 2.dp,
    minHeight: Dp = 48.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    val pressed by interactionSource.collectIsPressedAsState()
    val drop by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = 100),
        label = "posterSecondaryDrop",
    )
    val shadowPx = with(LocalDensity.current) { shadowOffset.toPx() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .graphicsLayer {
                translationX = drop * shadowPx
                translationY = drop * shadowPx
                alpha = if (enabled) 1f else 0.4f
            }
            .drawBehind {
                val s = shadowPx * (1f - drop)
                drawRect(
                    color = PosterInk.copy(alpha = 0.55f),
                    topLeft = Offset(s, s),
                    size = size,
                )
            }
            .border(outlineWidth, outlineColor)
            .heightIn(min = minHeight)
            .clickableNoRipple(interactionSource) { if (enabled) onClick() }
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Painel do cartaz: superfície com contorno 1dp e cantos rectos (usado por
 * secções de definições/exportação e por agrupamentos em folhas).
 */
fun Modifier.posterPanel(
    outlineColor: Color,
    outlineWidth: Dp = 1.dp,
): Modifier = composed {
    border(outlineWidth, outlineColor)
}
