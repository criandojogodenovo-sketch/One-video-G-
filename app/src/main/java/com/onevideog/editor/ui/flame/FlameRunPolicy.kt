package com.onevideog.editor.ui.flame

/**
 * v0.12.1 (RONDA 4, PONTO 7 — «chama parada fora do ecrã / em segundo
 * plano / com animações desligadas») — the flame's run/stop decisions,
 * extracted PURE (JVM-tested):
 *
 *  - [useRuntimeShader]: the ANIMATED AGSL path only when the device
 *    supports RuntimeShader (API 33+) AND the animations toggle is ON —
 *    anything else renders the SAME shader's static frame (FlameFallback);
 *  - [animated]: the frame clock runs only while the animations toggle is
 *    ON AND the lifecycle is NOT stopped. ON_STOP freezes the clock (no
 *    GPU work in the background); ON_START re-reads the toggle; leaving
 *    the composition disposes the effect (the clock coroutine cancels —
 *    off-screen the flame does not exist at all).
 */
object FlameRunPolicy {

    /** The animated AGSL path requires support AND the toggle. */
    fun useRuntimeShader(apiSupported: Boolean, animationsEnabled: Boolean): Boolean =
        apiSupported && animationsEnabled

    /** The frame clock runs only when enabled AND not stopped. */
    fun animated(animationsEnabled: Boolean, stopped: Boolean): Boolean =
        animationsEnabled && !stopped
}
