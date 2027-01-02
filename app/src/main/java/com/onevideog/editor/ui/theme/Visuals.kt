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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
    // v0.12.0 (chama): a animação leve ao premir ganhou também uma ESCALA
    // mínima (0.98) — o botão "assenta" sobre a sombra e encolhe um cabelo,
    // o mesmo discurso do mockup.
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
                val scale = 1f - 0.02f * drop
                scaleX = scale
                scaleY = scale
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
 *
 * v0.11.1 (BUG 2 — «a sombra aparece através do fundo»): a face é
 * TRANSPARENTE e nunca pintou o `container` — o rectângulo de sombra
 * desenhado deslocado por baixo via-se INTEIRO através da face. A sombra
 * passa a ser o "L" FORA da face ([secondaryShadowRects]): tira à direita +
 * tira em baixo, sem desfoque, e ao premir o L esvanece na mesma proporção
 * do assentar (a face desce sobre ela). O `container`, se não for
 * transparente, é pintado DEPOIS da sombra (a face opaca cobre-a como no
 * primário).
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
    /**
     * v0.12.3 (RONDA 6, PONTO 4 — «"Tentar novamente" (e outros
     * PosterSecondaryButton em escuro) com texto invisível: corrigir a cor no
     * componente»): the colour of the button's content. It is PROVIDED to the
     * content as the LocalContentColor, so a plain `Text(...)` inside the
     * button is legible on the dark shell. Before, the component left it to
     * the caller and every caller wrote a bare `Text(stringResource(...))` —
     * which falls back to Material's default content colour, BLACK, because
     * the app paints its own vignette instead of using a Surface: black text
     * on the near-black background.
     */
    contentColor: Color = MaterialTheme.colorScheme.onBackground,
    content: @Composable RowScope.() -> Unit,
) {
    val pressed by interactionSource.collectIsPressedAsState()
    val drop by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = 100),
        label = "posterSecondaryDrop",
    )
    val shadowPx = with(LocalDensity.current) { shadowOffset.toPx() }
    // v0.12.3 (PONTO 4): the content colour is the COMPONENT's job — a bare
    // Text inside the button is legible on the dark shell (see contentColor).
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .graphicsLayer {
                    // v0.12.0 (chama): o mesmo assentar leve do primário —
                    // deslocamento + escala 0.98 na draw phase.
                    translationX = drop * shadowPx
                    translationY = drop * shadowPx
                    val scale = 1f - 0.02f * drop
                    scaleX = scale
                    scaleY = scale
                    alpha = if (enabled) 1f else 0.4f
                }
                .drawBehind {
                    for (rect in secondaryShadowRects(
                        widthPx = size.width,
                        heightPx = size.height,
                        offsetPx = shadowPx,
                    )) {
                        drawRect(
                            color = PosterInk.copy(alpha = 0.55f * (1f - drop)),
                            topLeft = rect.topLeft,
                            size = rect.size,
                        )
                    }
                }
                .background(container)
                .border(outlineWidth, outlineColor)
                .heightIn(min = minHeight)
                .clickableNoRipple(interactionSource) { if (enabled) onClick() }
                .padding(contentPadding),
            content = content,
        )
    }
}

/** Um rectângulo (topLeft + size) da sombra em L do secundário. */
data class ShadowRect(val topLeft: Offset, val size: Size)

/**
 * v0.11.1 (BUG 2): a sombra sólida deslocada de um botão de FACE
 * TRANSPARENTE — só a região FORA da face (o rectângulo deslocado s×s MENOS
 * a própria face), em dois rectângulos disjuntos (tira direita + tira
 * baixo), para nada mostrar através do fundo do botão. Pure —
 * JVM-testada por SecondaryShadowRectsTest.
 */
fun secondaryShadowRects(
    widthPx: Float,
    heightPx: Float,
    offsetPx: Float,
): List<ShadowRect> {
    val w = widthPx.coerceAtLeast(0f)
    val h = heightPx.coerceAtLeast(0f)
    val s = offsetPx.coerceAtLeast(0f)
    if (w <= 0f || h <= 0f || s <= 0f) return emptyList()
    return listOf(
        // Tira DIREITA: x∈[w, w+s], y∈[s, h] (o canto já vem na tira de baixo).
        ShadowRect(Offset(w, s), Size(s, (h - s).coerceAtLeast(0f))),
        // Tira BAIXO: x∈[s, s+w], y∈[h, h+s] (inclui o canto inferior direito).
        ShadowRect(Offset(s, h), Size(w, s)),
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
