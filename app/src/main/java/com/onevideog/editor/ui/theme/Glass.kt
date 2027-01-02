package com.onevideog.editor.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Flame Editor — «GLASS» (v0.12.2, RONDA 5, PONTO 6): the panel language of
 * the dark theme.
 *
 * Regras do proprietário: painéis TRANSLÚCIDOS, borda clara FINA,
 * gradiente SUAVE, identidade LARANJA/PRETO, texto LEGÍVEL, e NENHUM
 * desfoque em tempo real sobre o vídeo (sem `Modifier.blur`, sem
 * RenderEffect — a chama AGSL e o vídeo ficam intactos).
 *
 * Cada painel é, por desenho (sem camadas de desfoque):
 *  1. um preenchimento em GRADIENTE VERTICAL translúcido — topo #1D1B1A a
 *     [TOP_ALPHA], base #0A0909 a [BOTTOM_ALPHA]: o fundo (vinheta,
 *     letra-do-vídeo) vê-se através, suavemente;
 *  2. uma BORDA CLARA FINA — 1dp de branco quente a [BORDER_ALPHA];
 *  3. uma linha laranja 2dp no topo ([ACCENT_ALPHA]) — a identidade
 *     laranja/preto;
 *  4. cantos 12dp ([OvgShapes]).
 *
 * LEGIBILIDADE por construção: o texto dos painéis é o do tema escuro
 * (#FAF8F5 e #C9C3BF); mesmo sobre um fundo BRANCO puro (o pior caso — um
 * frame claro sob uma folha) o preenchimento composto mantém ≥ 4.5:1 —
 * provado em FlameGlassTest ([compositeOver] é a mesma aritmética que o
 * canvas faz).
 */
object FlameGlass {

    /** Alpha do topo do gradiente (mais opaco — onde ficam os títulos). */
    const val TOP_ALPHA = 0.88f

    /** Alpha da base do gradiente. */
    const val BOTTOM_ALPHA = 0.80f

    /** Alpha da borda clara fina. */
    const val BORDER_ALPHA = 0.18f

    /** Alpha da linha laranja do topo. */
    const val ACCENT_ALPHA = 0.95f

    /** Espessura da borda (dp). */
    val BORDER_DP: Dp = 1.dp

    /** Espessura da linha laranja (dp). */
    val ACCENT_DP: Dp = 2.dp

    /** Cor do topo do gradiente — a superfície quente do tema escuro. */
    val topColor: Color = PosterEditorTop

    /** Cor da base do gradiente — o fundo profundo. */
    val bottomColor: Color = PosterEditorDeep

    /** A borda clara fina. */
    val borderColor: Color = PosterPaper.copy(alpha = BORDER_ALPHA)

    /** A linha laranja do topo. */
    val accentColor: Color = PosterOrange.copy(alpha = ACCENT_ALPHA)

    /** O gradiente suave do painel. */
    val fillBrush: Brush = Brush.verticalGradient(
        0f to topColor.copy(alpha = TOP_ALPHA),
        1f to bottomColor.copy(alpha = BOTTOM_ALPHA),
    )

    /** A cor translúcida de cada paragem (para a aritmética dos testes). */
    fun stopColor(atTop: Boolean): Color =
        if (atTop) topColor.copy(alpha = TOP_ALPHA) else bottomColor.copy(alpha = BOTTOM_ALPHA)

    /**
     * A cor que resulta de pintar [fill] (translúcida) sobre [backdrop] —
     * a composição source-over que o canvas faz. Pura; usada pelos testes
     * de legibilidade.
     */
    fun compositeOver(fill: Color, backdrop: Color): Color {
        val a = fill.alpha
        fun ch(f: Float, b: Float) = f * a + b * (1f - a)
        return Color(
            red = ch(fill.red, backdrop.red),
            green = ch(fill.green, backdrop.green),
            blue = ch(fill.blue, backdrop.blue),
            alpha = 1f,
        )
    }
}

/**
 * O modificador «glass»: gradiente translúcido + borda clara fina + linha
 * laranja no topo, recortado à forma. Barato por desenho — sem desfoque.
 */
fun Modifier.flameGlass(
    shape: Shape = RoundedCornerShape(12.dp),
    accentEdge: Boolean = true,
): Modifier = composed {
    this
        .clip(shape)
        .background(FlameGlass.fillBrush, shape)
        .border(FlameGlass.BORDER_DP, FlameGlass.borderColor, shape)
        .drawBehind {
            if (accentEdge) {
                val w = FlameGlass.ACCENT_DP.toPx()
                drawLine(
                    color = FlameGlass.accentColor,
                    start = Offset(0f, w / 2f),
                    end = Offset(size.width, w / 2f),
                    strokeWidth = w,
                )
            }
        }
}

/**
 * A folha comum do editor — TODOS os ModalBottomSheet passam por aqui
 * (ToolSheet, TransitionSheet, CategorySheet): o contentor da folha é
 * transparente e o conteúdo é um painel glass com cantos superiores 16dp.
 * O scrim preto do Material mantém-se — é ele que escurece o vídeo por
 * baixo; nunca há desfoque em tempo real.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlameSheet(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = state,
        shape = shape,
        containerColor = Color.Transparent,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .flameGlass(shape = shape),
        ) {
            // Pega de arrasto discreta (branco quente a 40%).
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.CenterHorizontally)
                    .padding(top = 10.dp, bottom = 2.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(PosterPaper.copy(alpha = 0.4f)),
            )
            content()
        }
    }
}
