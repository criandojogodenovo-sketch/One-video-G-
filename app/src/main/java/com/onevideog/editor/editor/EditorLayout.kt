package com.onevideog.editor.editor

import kotlin.math.max

/**
 * v0.12.2 (RONDA 5, PONTO 3 — «Preview grande (pelo menos 40% da altura em
 * retrato): ferramentas numa linha com scroll, timeline compacta, painel da
 * camada fora do preview») — the pure layout arithmetic of the editor's
 * portrait column, JVM-tested by EditorLayoutTest.
 *
 * The column is: TOP BAR → STAGE (weight 1) → CHROME (transport, layer panel,
 * timeline, tool row — capped, scrolls internally). Non-weighted children are
 * measured first, so the stage always receives
 * `window − topBar − chrome`; capping the chrome at
 * [chromeMaxHeightDp] makes the stage's 40% a construction, not a hope —
 * the v0.5.5 lesson (`heightIn(min)` under a `weight` is a no-op).
 */
object EditorLayout {

    /** The editor top bar's height (dp): a 48 dp icon button row + 2+2 dp. */
    const val TOP_BAR_DP = 52f

    /** The stage's minimum share of the window height in portrait. */
    const val STAGE_MIN_FRACTION = 0.4f

    /** The transport row (48 dp buttons + 2+2 dp). */
    const val TRANSPORT_DP = 52f

    /** The one-line tool row: a 12 dp tile (icon 20 + 6 + label 14 + 10+10) + the row's 6+6. */
    const val TOOL_ROW_DP = 72f

    /** The collapsed layer panel row (48 dp icon buttons + 2+2). */
    const val LAYER_PANEL_COLLAPSED_DP = 52f

    /** The ruler's height — the timeline's fixed top strip. */
    const val TIMELINE_RULER_DP = 26f

    /** The compact timeline's maximum height (dp): it scrolls inside beyond this. */
    const val TIMELINE_COMPACT_MAX_DP = 170f

    /** The zoom row above the timeline body (48 dp) + the strip's 4+4 dp padding. */
    const val TIMELINE_CHROME_DP = 56f

    /**
     * The maximum height (dp) the chrome below the stage may take so that
     * the stage keeps at least [STAGE_MIN_FRACTION] of a [windowHeightDp]
     * window, the top bar included.
     */
    fun chromeMaxHeightDp(windowHeightDp: Float): Float =
        max(0f, windowHeightDp * (1f - STAGE_MIN_FRACTION) - TOP_BAR_DP)

    /**
     * The stage height (dp) that results when the chrome takes [chromeDp]
     * (≤ its cap): never below 40% of the window.
     */
    fun stageHeightDp(windowHeightDp: Float, chromeDp: Float): Float {
        val capped = chromeDp.coerceAtMost(chromeMaxHeightDp(windowHeightDp))
        return windowHeightDp - TOP_BAR_DP - capped
    }

    /** Whether the stage keeps its 40% for this window/chrome pair. */
    fun stageKeepsMinimum(windowHeightDp: Float, chromeDp: Float): Boolean =
        stageHeightDp(windowHeightDp, chromeDp) >= STAGE_MIN_FRACTION * windowHeightDp - 0.01f

    /**
     * The compact timeline body's height (dp) from its track heads
     * ([com.onevideog.editor.ui.editor.timelineTrackHeads] gives
     * (name, heightDp) per track): the ruler plus exactly the rows the
     * project has, capped at [TIMELINE_COMPACT_MAX_DP] — the body scrolls
     * inside beyond the cap. A project with only a video track gets
     * 26 + 64 = 90 dp (was a fixed 220 dp). When the video row itself is
     * hidden ([videoRowVisible] = false) the floor drops to the ruler.
     */
    fun timelineHeightDp(trackHeightsDp: List<Float>, videoRowVisible: Boolean = true): Float {
        val content = TIMELINE_RULER_DP + trackHeightsDp.fold(0f) { acc, h -> acc + h }
        val floor = TIMELINE_RULER_DP + if (videoRowVisible) 64f else 0f
        return content.coerceIn(floor, TIMELINE_COMPACT_MAX_DP)
    }

    /** The whole timeline strip (zoom row + body + padding) in dp. */
    fun timelineStripHeightDp(trackHeightsDp: List<Float>, videoRowVisible: Boolean = true): Float =
        timelineHeightDp(trackHeightsDp, videoRowVisible) + TIMELINE_CHROME_DP

    /**
     * The chrome's natural height (dp) with the compact layout: transport +
     * layer panel (when [layerSelected]) + timeline + tool row. Everything
     * here is scrollable inside its cap, so this may exceed the cap on a
     * short window — the stage still keeps its 40%.
     */
    fun chromeHeightDp(trackHeightsDp: List<Float>, layerSelected: Boolean): Float =
        TRANSPORT_DP +
            (if (layerSelected) LAYER_PANEL_COLLAPSED_DP else 0f) +
            timelineStripHeightDp(trackHeightsDp) +
            TOOL_ROW_DP
}
