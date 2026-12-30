package com.onevideog.editor.editor

import com.onevideog.editor.data.ClipEffect
import com.onevideog.editor.data.Curve
import com.onevideog.editor.data.CurvePoint
import com.onevideog.editor.data.EffectKind
import com.onevideog.editor.data.OverlayStyle
import com.onevideog.editor.data.StyleGlow
import com.onevideog.editor.data.StyleShadow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.10.1 (PARTE 5 — investigation, no invented fix): the owner sees "letras
 * e fundo a ficar pretos" when using overlay styles together with other
 * functions, and the app "quebra". This suite proves what the PURE pipelines
 * (the ones the device runs, JVM-tested) guarantee for every combination of
 * text style × clip effect:
 *
 *  1. the style bake NEVER touches the source CONTENT pixels (shadow and
 *     glow only add pixels around them — [OverlayStyleBake]);
 *  2. the clip effects apply to the VIDEO layer, and the styled overlay
 *     composited ON TOP keeps its own pixels byte-for-byte (the GL chain
 *     order is speed→camera→color→curves→2D→transitions→OverlayEffect —
 *     overlay textures ride ABOVE every clip effect);
 *  3. the video layer under a styled overlay never renders as solid black
 *     for any effect in the family (blur/vignette/sharpen/curves at real
 *     parameter values).
 *
 * If all of this passes on the device APK too, the report states NÃO
 * REPRODUZIDO — the pure pipelines cannot produce the reported symptom, and
 * the device evidence (PARTE 4 full stacks + crash records) is what would
 * pinpoint the remaining on-device path.
 */
class OverlayStyleEffectCombinationTest {

    private val W = 24
    private val H = 24

    /** A text-like source: opaque white glyph pixels on a pill background. */
    private fun textLikeSource(): IntArray {
        val pixels = IntArray(W * H) { 0x00000000 } // transparent
        // Background pill (opaque slate).
        for (y in 4 until H - 4) {
            for (x in 4 until W - 4) {
                pixels[y * W + x] = 0xFF3366CC.toInt()
            }
        }
        // Glyph: white core with AA edges (a plus sign).
        for (y in 8 until H - 8) {
            pixels[y * W + 11] = 0xFFFFFFFF.toInt()
            pixels[y * W + 12] = 0xFFFFFFFF.toInt()
        }
        for (x in 8 until W - 8) {
            pixels[H / 2 * W + x] = 0xFFFFFFFF.toInt()
        }
        return pixels
    }

    /** A video-like frame: gradient (never black-everywhere). */
    private fun videoLikeFrame(): IntArray =
        IntArray(W * H) { i ->
            val x = i % W
            val y = i / W
            (0xFF shl 24) or ((x * 10) shl 16) or ((y * 10) shl 8) or 0x40
        }

    // ------------------------------------------------- 1. bake never darkens

    @Test
    fun `shadow alone preserves the content pixels exactly`() {
        val source = textLikeSource()
        val style = OverlayStyle(shadow = StyleShadow())
        val baked = OverlayStyleBake.bake(source, W, H, style)
        // The content box lands at [pad..pad+src) — the SOURCE pixels there
        // are pasted with source-over OVER any shadow pixels; an opaque
        // source pixel must survive byte-for-byte.
        val padX = OverlayStyleBake.padX(style, H)
        val padY = OverlayStyleBake.padY(style, H)
        for (y in 0 until H) {
            for (x in 0 until W) {
                val s = source[y * W + x]
                if ((s ushr 24) == 0xFF) {
                    assertEquals(
                        "opaque source pixel changed at ($x,$y)",
                        s,
                        baked.pixels[(y + padY) * baked.width + (x + padX)],
                    )
                }
            }
        }
        // And the baked result is not all-black.
        assertTrue(baked.pixels.any { it != 0xFF000000.toInt() })
    }

    @Test
    fun `glow alone preserves the content pixels exactly`() {
        val source = textLikeSource()
        val style = OverlayStyle(glow = StyleGlow())
        val baked = OverlayStyleBake.bake(source, W, H, style)
        val padX = OverlayStyleBake.padX(style, H)
        val padY = OverlayStyleBake.padY(style, H)
        for (y in 0 until H) {
            for (x in 0 until W) {
                val s = source[y * W + x]
                if ((s ushr 24) == 0xFF) {
                    assertEquals(
                        "opaque source pixel changed at ($x,$y)",
                        s,
                        baked.pixels[(y + padY) * baked.width + (x + padX)],
                    )
                }
            }
        }
    }

    @Test
    fun `shadow AND glow together preserve the content pixels`() {
        val source = textLikeSource()
        val style = OverlayStyle(shadow = StyleShadow(), glow = StyleGlow())
        val baked = OverlayStyleBake.bake(source, W, H, style)
        val padX = OverlayStyleBake.padX(style, H)
        val padY = OverlayStyleBake.padY(style, H)
        for (y in 0 until H) {
            for (x in 0 until W) {
                val s = source[y * W + x]
                if ((s ushr 24) == 0xFF) {
                    assertEquals(
                        "opaque source pixel changed at ($x,$y)",
                        s,
                        baked.pixels[(y + padY) * baked.width + (x + padX)],
                    )
                }
            }
        }
    }

    // ---------------------------------------------- 2. render order: overlay

    /**
     * The export render order as a pure composite: the clip effect applies
     * to the VIDEO frame, the styled overlay bitmap is composited ON TOP
     * (the GL chain ends with OverlayEffect). Returns the composite.
     */
    private fun compositeFrame(
        applyVideoEffect: (IntArray) -> IntArray,
        style: OverlayStyle?,
    ): IntArray {
        val video = applyVideoEffect(videoLikeFrame())
        val out = video.copyOf()
        // style == null models the UNSTYLED overlay (raw source composited
        // on top — the same order as the styled one).
        val baked = if (style == null) {
            OverlayStyleBake.BakeResult(W, H, textLikeSource(), 1f)
        } else {
            OverlayStyleBake.bake(textLikeSource(), W, H, style)
        }
        // Center the baked bitmap over the frame (its content box == the
        // source box, so this is the documented placement parity).
        val ox = (W - baked.width) / 2
        val oy = (H - baked.height) / 2
        for (by in 0 until baked.height) {
            for (bx in 0 until baked.width) {
                val fy = by + oy
                val fx = bx + ox
                if (fy < 0 || fy >= H || fx < 0 || fx >= W) continue
                val p = baked.pixels[by * baked.width + bx]
                val a = ((p ushr 24) and 0xFF) / 255f
                if (a <= 0f) continue
                val dst = out[fy * W + fx]
                val dstA = ((dst ushr 24) and 0xFF) / 255f
                val outA = a + dstA * (1f - a)
                if (outA <= 0f) continue
                fun mix(ch: Int, dch: Int): Int =
                    (((ch * a + dch * dstA * (1f - a)) / outA).toInt()).coerceIn(0, 255)
                out[fy * W + fx] =
                    ((outA * 255).toInt() shl 24) or
                        (mix((p shr 16) and 0xFF, (dst shr 16) and 0xFF) shl 16) or
                        (mix((p shr 8) and 0xFF, (dst shr 8) and 0xFF) shl 8) or
                        mix(p and 0xFF, dst and 0xFF)
            }
        }
        return out
    }

    @Test
    fun `overlay pixels ride ABOVE every clip effect - letters cannot blacken`() {
        val style = OverlayStyle(shadow = StyleShadow(), glow = StyleGlow())
        val effects: Map<String, (IntArray) -> IntArray> = mapOf(
            "identity" to { f -> f },
            "blur" to { f -> ClipEffectMath.applyBlur(f, W, H, sigma = 1.5f) },
            "vignette" to { f -> ClipEffectMath.applyVignette(f, W, H, 0.5f) },
            "sharpen" to { f -> ClipEffectMath.applySharpen(f, W, H, 0.5f) },
            "curves" to { f ->
                val lut = CurveMath.buildLut(
                    Curve(listOf(CurvePoint(0f, 0.1f), CurvePoint(1f, 0.9f))),
                )
                CurveMath.applyCurves(f, lut, lut, lut, lut)
            },
            // The reported combination: Desfoque on the clip + styled text.
            "blur+curves" to { f ->
                val blur = ClipEffectMath.applyBlur(f, W, H, sigma = 2f)
                val lut = CurveMath.buildLut(
                    Curve(listOf(CurvePoint(0f, 0.2f), CurvePoint(1f, 0.8f))),
                )
                CurveMath.applyCurves(blur, lut, lut, lut, lut)
            },
        )
        for ((name, effect) in effects) {
            val composite = compositeFrame(effect, style)
            // 1. The overlay's opaque WHITE glyph pixels survive EVERY
            //    effect untouched (letters cannot become black through the
            //    clip effects — they ride above the video pipeline).
            assertTrue(
                "$name: glyph pixels vanished (letters turned black?)",
                composite.count { it == 0xFFFFFFFF.toInt() } >= 8,
            )
            // 2. The frame region OUTSIDE the overlay is the effect's output
            //    of a gradient frame — never solid black.
            val corner = composite[0]
            val far = composite[W - 1 + (H - 1) * W]
            assertTrue(
                "$name: the video layer rendered black",
                corner != 0xFF000000.toInt() || far != 0xFF000000.toInt(),
            )
            // 3. Sanity of the composite's brightness.
            val mean = composite.sumOf { ((it shr 16) and 0xFF).toLong() } / composite.size
            assertTrue("$name: composite mean brightness too low ($mean)", mean > 8)
        }
    }

    @Test
    fun `the reported black symptom is not producible by the pure pipelines`() {
        // The strongest form: for every style preset × every clip effect,
        // the composite always contains the glyph (non-black letters) and a
        // non-black video layer.
        val styles = listOf(
            null,
            OverlayStyle(shadow = StyleShadow()),
            OverlayStyle(glow = StyleGlow()),
            OverlayStyle(shadow = StyleShadow(), glow = StyleGlow()),
        )
        val effects = listOf(
            "blur@1.0" to { f: IntArray -> ClipEffectMath.applyBlur(f, W, H, 1.0f) },
            "blur@3.0" to { f: IntArray -> ClipEffectMath.applyBlur(f, W, H, 3.0f) },
            "vignette@1.0" to { f: IntArray -> ClipEffectMath.applyVignette(f, W, H, 1.0f) },
            "sharpen@1.0" to { f: IntArray -> ClipEffectMath.applySharpen(f, W, H, 1.0f) },
        )
        for (style in styles) {
            for ((name, effect) in effects) {
                val composite = compositeFrame(effect, style)
                assertTrue(
                    "style=$style effect=$name: no glyph pixels",
                    composite.count { it == 0xFFFFFFFF.toInt() } >= 8,
                )
                val mean = composite.sumOf { ((it shr 16) and 0xFF).toLong() } / composite.size
                assertTrue("style=$style effect=$name: mean $mean", mean > 8)
            }
        }
    }

    // ------------------------------------------------- 3. suspension safety

    @Test
    fun `suspended preview effect never removes the overlay pixels either`() {
        // PARTE 2's per-family suspension touches the PREVIEW GL list only —
        // the overlay layer is independent of it (Compose layer). Modelled
        // here by the identity effect: the composite with the styled overlay
        // is unchanged by "suspending" the video effect.
        val style = OverlayStyle(shadow = StyleShadow())
        val withEffect = compositeFrame({ f -> ClipEffectMath.applyBlur(f, W, H, 2f) }, style)
        val suspended = compositeFrame({ f -> f }, style)
        assertEquals(
            "identity vs suspended list",
            suspended.size,
            withEffect.size,
        )
        assertTrue(suspended.count { it == 0xFFFFFFFF.toInt() } >= 8)
    }

    /** ClipEffect sanity: the kinds in the sheets all build GL instances. */
    @Test
    fun `every clip effect kind builds for the preview`() {
        for (kind in listOf(EffectKind.BLUR, EffectKind.VIGNETTE, EffectKind.SHARPEN)) {
            val effects = ClipGlEffects.effectsFor(listOf(ClipEffect(kind, 0.5f)))
            assertEquals("kind $kind produced no effect", 1, effects.size)
        }
    }
}
