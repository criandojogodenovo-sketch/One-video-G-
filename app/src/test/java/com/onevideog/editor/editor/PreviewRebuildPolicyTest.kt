package com.onevideog.editor.editor

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.10.1 (PARTE 2) — the preview rebuild lifecycle decisions, pure:
 *
 *  1. A same-clip rebuild that finds the player BUFFERING (owner evidence
 *     10:22:00 / 10:22:33: consecutive curves/camera edits, BUFFERING
 *     forever; the rc.2 READY gate waited 2.5 s and re-applied ANYWAY) must
 *     RECREATE the player, never re-apply effects on the wedged instance.
 *  2. Per-effect PREVIEW suspension: a repeat processing failure suspends
 *     the family the exception's stack frames name (the app's shader program
 *     classes), or the next family of the deterministic fallback order —
 *     ONLY that family's preview; the project/export list is untouched.
 */
class PreviewRebuildPolicyTest {

    // ------------------------------------------------------ wedge decision

    @Test
    fun `a buffering player is never re-applied on - recreate instead`() {
        assertEquals(
            PreviewRebuildPolicy.Action.RECREATE_PLAYER,
            PreviewRebuildPolicy.actionFor(Player.STATE_BUFFERING),
        )
        assertEquals(
            true,
            PreviewRebuildPolicy.isStillWedged(Player.STATE_BUFFERING),
        )
    }

    @Test
    fun `a healthy player state applies the effects on the live player`() {
        for (state in listOf(Player.STATE_READY, Player.STATE_IDLE, Player.STATE_ENDED)) {
            assertEquals(
                PreviewRebuildPolicy.Action.APPLY_LIVE,
                PreviewRebuildPolicy.actionFor(state),
            )
        }
    }

    @Test
    fun `the bounded wait is the documented one`() {
        assertEquals(2_500L, PreviewRebuildPolicy.BUFFERING_WAIT_MS)
    }

    // --------------------------------------------------- culprit detection

    @Test
    fun `stack frames name the failing family`() {
        assertEquals(
            PreviewEffectFamily.BLUR,
            PreviewEffectFamilies.culpritFromThrowable(
                throwableWithFrame("com.onevideog.editor.editor.BlurShaderProgram.drawPass"),
            ),
        )
        assertEquals(
            PreviewEffectFamily.VIGNETTE,
            PreviewEffectFamilies.culpritFromThrowable(
                throwableWithFrame("com.onevideog.editor.editor.VignetteShaderProgram.drawFrame"),
            ),
        )
        assertEquals(
            PreviewEffectFamily.SHARPEN,
            PreviewEffectFamilies.culpritFromThrowable(
                throwableWithFrame("com.onevideog.editor.editor.SharpenShaderProgram.onConfigure"),
            ),
        )
        assertEquals(
            PreviewEffectFamily.CURVES,
            PreviewEffectFamilies.culpritFromThrowable(
                throwableWithFrame("com.onevideog.editor.editor.CurvesShaderProgram.drawFrame"),
            ),
        )
        assertEquals(
            PreviewEffectFamily.COLOR,
            PreviewEffectFamilies.culpritFromThrowable(
                throwableWithFrame("com.onevideog.editor.editor.ColorAdjustmentEffect.toGlShaderProgram"),
            ),
        )
        assertEquals(
            PreviewEffectFamily.TRANSITION,
            PreviewEffectFamilies.culpritFromThrowable(
                throwableWithFrame("com.onevideog.editor.editor.TransitionShaderProgram.drawFrame"),
            ),
        )
        assertEquals(
            PreviewEffectFamily.CAMERA,
            PreviewEffectFamilies.culpritFromThrowable(
                throwableWithFrame("com.onevideog.editor.editor.CameraTransformEffect.createMatrix"),
            ),
        )
    }

    @Test
    fun `cause chains are walked - a wrapped shader fault still names the family`() {
        val inner = IllegalStateException("NPE-ish")
            .withFrame("com.onevideog.editor.editor.BlurShaderProgram.drawPass")
        val outer = RuntimeException("processing failed", inner)
        assertEquals(PreviewEffectFamily.BLUR, PreviewEffectFamilies.culpritFromThrowable(outer))
    }

    @Test
    fun `no marker frames means no culprit`() {
        assertNull(
            PreviewEffectFamilies.culpritFromThrowable(
                RuntimeException("unknown").withFrame("java.lang.Thread.run"),
            ),
        )
        assertNull(PreviewEffectFamilies.culpritFromThrowable(null))
    }

    // ----------------------------------------------------- suspension set

    @Test
    fun `a known culprit suspends exactly that family`() {
        val suspension = PreviewEffectSuspension()
        val out = suspension.onProcessingFailure(
            RuntimeException().withFrame(
                "com.onevideog.editor.editor.CurvesShaderProgram.drawFrame",
            ),
        )
        assertEquals(setOf(PreviewEffectFamily.CURVES), out)
        assertEquals(setOf(PreviewEffectFamily.CURVES), suspension.families)
    }

    @Test
    fun `an unknown culprit follows the deterministic fallback order`() {
        val suspension = PreviewEffectSuspension()
        assertEquals(
            setOf(PreviewEffectFamily.BLUR),
            suspension.onProcessingFailure(RuntimeException("unknown")),
        )
        assertEquals(
            setOf(PreviewEffectFamily.BLUR, PreviewEffectFamily.CURVES),
            suspension.onProcessingFailure(RuntimeException("still unknown")),
        )
        assertEquals(
            setOf(PreviewEffectFamily.BLUR, PreviewEffectFamily.CURVES, PreviewEffectFamily.VIGNETTE),
            suspension.onProcessingFailure(null),
        )
    }

    @Test
    fun `a manual reload re-arms the suspension`() {
        val suspension = PreviewEffectSuspension()
        suspension.onProcessingFailure(RuntimeException().withFrame("xBlurShaderProgram"))
        suspension.onManualReload()
        assertTrue(suspension.families.isEmpty())
        // and the next failure starts the fallback order from scratch
        assertEquals(
            setOf(PreviewEffectFamily.BLUR),
            suspension.onProcessingFailure(RuntimeException("unknown")),
        )
    }

    @Test
    fun `an already-suspended culprit adds nothing new`() {
        val suspension = PreviewEffectSuspension()
        val blur = RuntimeException().withFrame("com.onevideog.editor.editor.BlurShaderProgram.x")
        suspension.onProcessingFailure(blur)
        // The SAME blur fault repeats: the fallback order adds the NEXT
        // family, never a duplicate.
        assertEquals(
            setOf(PreviewEffectFamily.BLUR, PreviewEffectFamily.CURVES),
            suspension.onProcessingFailure(blur),
        )
    }

    // ---------------------------------------------- preview list filtering

    @Test
    fun `the suspension drops ONLY the suspended kinds from the preview list`() {
        val all = listOf(
            com.onevideog.editor.data.ClipEffect(
                com.onevideog.editor.data.EffectKind.BLUR, 0.5f,
            ),
            com.onevideog.editor.data.ClipEffect(
                com.onevideog.editor.data.EffectKind.VIGNETTE, 0.5f,
            ),
            com.onevideog.editor.data.ClipEffect(
                com.onevideog.editor.data.EffectKind.SHARPEN, 0.5f,
            ),
        )
        val full = ClipGlEffects.effectsFor(all)
        assertEquals(3, full.size)

        val withoutBlur = ClipGlEffects.effectsFor(all, setOf(PreviewEffectFamily.BLUR))
        assertEquals(2, withoutBlur.size)
        assertTrue(withoutBlur.none { it is GaussianBlurEffect })
        assertTrue(withoutBlur.any { it is VignetteEffect })
        assertTrue(withoutBlur.any { it is SharpenEffect })

        val withoutAll3 = ClipGlEffects.effectsFor(
            all,
            setOf(
                PreviewEffectFamily.BLUR,
                PreviewEffectFamily.VIGNETTE,
                PreviewEffectFamily.SHARPEN,
            ),
        )
        assertTrue(withoutAll3.isEmpty())
    }

    @Test
    fun `the export list is untouched by any suspension`() {
        val all = listOf(
            com.onevideog.editor.data.ClipEffect(
                com.onevideog.editor.data.EffectKind.BLUR, 0.5f,
            ),
        )
        // The export path never passes a suspension set — same call, default
        // argument: the full list regardless of any device fault.
        val exportList = ClipGlEffects.effectsFor(all)
        val defaultList = ClipGlEffects.effectsFor(all, emptySet())
        assertEquals(exportList.size, defaultList.size)
        assertTrue(exportList.all { it is GaussianBlurEffect })
        assertTrue(defaultList.all { it is GaussianBlurEffect })
    }

    // ------------------------------------------------------------ helper

    private fun Throwable.withFrame(className: String): Throwable = apply {
        stackTrace = arrayOf(
            StackTraceElement(className, "anyMethod", "File.kt", 1),
            StackTraceElement("java.lang.Thread", "run", "Thread.java", 1),
        )
    }

    private fun throwableWithFrame(className: String): Throwable =
        RuntimeException("processing fault").withFrame(className)
}
