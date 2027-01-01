package com.onevideog.editor.ui.flame

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.1 (RONDA 4, PONTO 7 — «chama parada fora do ecrã, em segundo plano
 * e com animações desligadas») — the flame's run/stop decisions, pure.
 */
class FlameRunPolicyTest {

    @Test
    fun `the animated shader needs API support AND the animations toggle`() {
        assertTrue(FlameRunPolicy.useRuntimeShader(apiSupported = true, animationsEnabled = true))
        assertFalse(FlameRunPolicy.useRuntimeShader(apiSupported = false, animationsEnabled = true))
        assertFalse(FlameRunPolicy.useRuntimeShader(apiSupported = true, animationsEnabled = false))
        assertFalse(FlameRunPolicy.useRuntimeShader(apiSupported = false, animationsEnabled = false))
    }

    @Test
    fun `the clock freezes when the lifecycle stops - no GPU work in background`() {
        assertFalse(FlameRunPolicy.animated(animationsEnabled = true, stopped = true))
        assertFalse(FlameRunPolicy.animated(animationsEnabled = false, stopped = true))
    }

    @Test
    fun `the clock runs only while enabled and on screen`() {
        assertTrue(FlameRunPolicy.animated(animationsEnabled = true, stopped = false))
        assertFalse(FlameRunPolicy.animated(animationsEnabled = false, stopped = false))
    }

    // ---- source contracts: the policy is WIRED into FlameEffect ---------

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `FlameEffect decides through the policy - not inline booleans`() {
        val effect = source("src/main/java/com/onevideog/editor/ui/flame/FlameEffect.kt")
        assertTrue(
            "the Runtime/Fallback decision must go through FlameRunPolicy",
            effect.contains("FlameRunPolicy.useRuntimeShader(supported, animations)"),
        )
    }

    @Test
    fun `ON_STOP freezes and ON_START re-reads the toggle - through the policy`() {
        val effect = source("src/main/java/com/onevideog/editor/ui/flame/FlameEffect.kt")
        val observer = effect.substringAfter("DisposableEffect(lifecycleOwner, settings)")
            .substringBefore("var time by remember")
        assertTrue(
            "the lifecycle observer must decide through FlameRunPolicy",
            observer.contains("FlameRunPolicy.animated"),
        )
        assertTrue(observer.contains("stopped = true"))
        assertTrue(observer.contains("stopped = false"))
    }

    @Test
    fun `the off-screen stop is structural - the clock lives in a LaunchedEffect`() {
        // Leaving the composition disposes the effect and cancels the
        // LaunchedEffect — the off-screen flame does not exist at all.
        val effect = source("src/main/java/com/onevideog/editor/ui/flame/FlameEffect.kt")
        assertTrue(effect.contains("LaunchedEffect(clockRunning)"))
    }
}
