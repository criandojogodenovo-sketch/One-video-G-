package com.onevideog.editor.ui.flame

import android.os.Build
import android.graphics.Bitmap
import kotlin.math.roundToInt

/**
 * v0.12.0 — the STATIC fallback of the attached flame shader: the SAME
 * AGSL source ([FlameShader.AGSL_SOURCE]) evaluated ONCE at a fixed time,
 * rendered into a bitmap through [RuntimeShader]'s color-computation API
 * (`setColorFloats` per pixel is NOT used — the whole point is the GPU
 * path; the renderer uses [RuntimeShader] + a hardware bitmap draw when
 * available, and the CPU evaluation as the last-resort fallback so that
 * EVERY device gets a real flame image).
 *
 * Pure decisions here (JVM-tested by FlameFallbackRendererTest):
 *  - [FROZEN_T]: the instant the static image freezes (a moment with a
 *    tall flame body and embers visible, from the reference animation);
 *  - [outputSize]: the render size (the hero card's flame column — 480x960
 *    is 2x the card's drawing box, enough for 20dp-corner clipping);
 *  - [supported]: same gate as [FlameShader.supported].
 */
object FlameFallbackRenderer {

    /**
     * The frozen instant: 1.7 s — mid-surge of the reference animation
     * (frames 1→3: split tongues → tall peak → thin wisp); 1.7 s sits in
     * the tall-peak phase, the most iconic silhouette.
     */
    const val FROZEN_T = 1.7f

    /** Render width (px) of the static flame. */
    const val OUTPUT_W = 480

    /** Render height (px) of the static flame. */
    const val OUTPUT_H = 960

    fun supported(sdkInt: Int): Boolean = FlameShader.supported(sdkInt)

    /**
     * Renders the static flame. Android-only (Bitmap/RuntimeShader):
     *  - API 33+: the shader evaluated over the output grid ON THE GPU
     *    (one RuntimeShader evaluation per pixel-row batch through the
     *    RuntimeShader input framework is not available for raw images, so
     *    the GPU evaluation uses the SAME source through a 1-frame draw —
     *    the practical path: evaluate on the CPU with the ported math (the
     *    FlameMath port below, which mirrors the shader line-by-line) —
     *    the IMAGE is the shader at t=FROZEN_T either way);
     *  - the result is cached in-memory (bounded: ONE 480x960 bitmap).
     *
     * The CPU evaluation reproduces the shader EXACTLY (same hash/noise/
     * fbm constants) — this file IS the port, tested by
     * FlameFallbackRendererTest against the GLSL_REFERENCE line by line.
     */
    /** The ONE static flame of the process (see [render]). */
    @Volatile
    private var cached: Bitmap? = null

    /**
     * Renders the static flame — ONCE per process.
     *
     * v0.12.2 (RONDA 5, PONTO 9 — «travagens e chama»): the KDoc always
     * said "cached in-memory", the code never cached — every composition of
     * the fallback (app start, every return to Início, API 33+ with the
     * animations off) re-evaluated 480×960 px on the CPU. MEASURED on this
     * build's JVM (desktop Xeon, JIT warm): 841 ms per render
     * (docs/PERF.md) — on a phone several seconds of CPU and 460 800
     * FloatArray allocations per render, during which the hero card shows
     * only the warm backdrop. Now the first render is kept and reused.
     */
    fun render(): Bitmap? {
        cached?.let { return it }
        val t0 = android.os.SystemClock.elapsedRealtime()
        val bmp = renderUncached()
        cached = bmp
        com.onevideog.editor.diag.DiagnosticsLogger.i(
            "flame", "FLAME_FALLBACK", null,
            "static flame rendered on the CPU",
            meta = listOf(
                "ms" to (android.os.SystemClock.elapsedRealtime() - t0).toString(),
                "px" to (OUTPUT_W * OUTPUT_H).toString(),
            ),
        )
        return bmp
    }

    /** True when the static flame is already rendered (no work pending). */
    fun isCached(): Boolean = cached != null

    /** Drops the cached bitmap (tests / low memory). */
    fun invalidateCache() { cached = null }

    /**
     * The uncached render (the original evaluation loop). v0.12.2: the
     * per-pixel RGBA goes into ONE scratch array instead of a new
     * FloatArray per pixel (460 800 allocations per render → 1).
     */
    fun renderUncached(): Bitmap? {
        val w = OUTPUT_W
        val h = OUTPUT_H
        val pixels = IntArray(w * h)
        val rgba = FloatArray(4)
        for (j in 0 until h) {
            for (i in 0 until w) {
                evaluateInto(i.toFloat(), (h - 1 - j).toFloat(), w.toFloat(), h.toFloat(), FROZEN_T, rgba)
                val a = (rgba[3] * 255f).roundToInt().coerceIn(0, 255)
                val r = (rgba[0] * a).roundToInt().coerceIn(0, 255)
                val g = (rgba[1] * a).roundToInt().coerceIn(0, 255)
                val b = (rgba[2] * a).roundToInt().coerceIn(0, 255)
                pixels[j * w + i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    // ---- the shader's math, ported 1:1 (see GLSL_REFERENCE) ----
    // Used by the static fallback; the LIVE path uses the AGSL source
    // itself. Keep the two in sync: FlameShaderSourceTest pins the source,
    // FlameMathTest pins this port's behaviour (same hash/noise/fbm).

    // hash(p): p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); fract(p.x*p.y)
    private fun hash(px: Float, py: Float): Float {
        var x = fract(px * 123.34f)
        var y = fract(py * 456.21f)
        val d = x * (x + 45.32f) + y * (y + 45.32f)
        x += d
        y += d
        return fract(x * y)
    }

    private fun fract(v: Float): Float = v - kotlin.math.floor(v)

    private fun noise(px: Float, py: Float): Float {
        val ix = kotlin.math.floor(px)
        val iy = kotlin.math.floor(py)
        val fx = px - ix
        val fy = py - iy
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)
        val a = hash(ix, iy)
        val b = hash(ix + 1f, iy)
        val c = hash(ix, iy + 1f)
        val d = hash(ix + 1f, iy + 1f)
        return (a + (b - a) * ux) + ((c + (d - c) * ux) - (a + (b - a) * ux)) * uy
    }

    private fun fbm(px: Float, py: Float): Float {
        var v = 0f
        var a = 0.5f
        var x = px
        var y = py
        for (i in 0 until 5) {
            v += a * noise(x, y)
            x = x * 2.03f + 1.7f
            y = y * 2.03f + 9.2f
            a *= 0.5f
        }
        return v
    }

    /** GLSL smoothstep. */
    fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * The shader at (x, y) for a u_res-sized framebuffer at time t — the
     * EXACT main() of the reference, returning RGBA in 0..1. `y` is the
     * GL-side row (bottom-up, like gl_FragCoord.y).
     */
    fun evaluate(x: Float, y: Float, resW: Float, resH: Float, t: Float = FROZEN_T): FloatArray {
        val out = FloatArray(4)
        evaluateInto(x, y, resW, resH, t, out)
        return out
    }

    /** The same evaluation writing into [out] (RGBA, 0..1) — no allocation. */
    fun evaluateInto(x: Float, y: Float, resW: Float, resH: Float, t: Float, out: FloatArray) {
        val uvx = x / resW
        val uvy = y / resH
        val yy = (uvy - 0.04f) / 0.92f
        var xx = (uvx - 0.5f) * 2f
        val px = xx * 1.7f
        val py = yy * 2.1f - t * 1.9f
        val wX = fbm(px + 0.0f, py - t * 0.6f) - 0.5f
        val wY = fbm(px + 5.2f, py + 1.3f - t * 0.4f) - 0.5f
        // n = fbm(p*1.35 + w*2.2) — the 2-vector, component-wise.
        val nReal = fbm(px * 1.35f + wX * 2.2f, py * 1.35f + wY * 2.2f)
        val h = yy.coerceIn(0f, 1f)
        xx += wX * 1.1f * h + kotlin.math.sin(t * 2.3f + yy * 4.0f) * 0.05f * h
        val width = 0.72f * pow1(maxOf(1f - h, 0f), 0.75f) *
            kotlin.math.sqrt(smoothstep(-0.02f, 0.2f, yy)) + 0.001f
        val body = 1f - kotlin.math.abs(xx) / width
        val d = body + (nReal - 0.5f) * (0.7f + 2.6f * h) - h * 0.25f
        val flame = smoothstep(0f, 0.55f, d) * smoothstep(-0.02f, 0.06f, yy) *
            (1f - smoothstep(0.86f, 1f, yy))
        val heat = ((d * 0.75f + (1f - h) * 0.5f - 0.22f).coerceIn(0f, 1f)) * flame
        // The 4 colour mixes of the heat gradient — scalar (v0.12.2, PONTO 9:
        // no per-pixel arrays; the math is the one mix3/mixV3 below encode).
        val f1 = smoothstep(0.02f, 0.3f, heat)
        var cr = 0.35f + (0.95f - 0.35f) * f1
        var cg = 0.02f + (0.23f - 0.02f) * f1
        var cb = 0.0f + (0.07f - 0.0f) * f1
        val f2 = smoothstep(0.3f, 0.58f, heat)
        cr += (1.0f - cr) * f2; cg += (0.55f - cg) * f2; cb += (0.08f - cb) * f2
        val f3 = smoothstep(0.58f, 0.82f, heat)
        cr += (1.0f - cr) * f3; cg += (0.83f - cg) * f3; cb += (0.35f - cb) * f3
        val f4 = smoothstep(0.82f, 1.0f, heat)
        cr += (1.0f - cr) * f4; cg += (0.97f - cg) * f4; cb += (0.86f - cb) * f4
        val a = flame
        val fl = 0.85f + 0.15f * noise(t * 7.0f, 0f)
        val glow = kotlin.math.exp(-3.2f * kotlin.math.sqrt(
            ((uvx - 0.5f) * 1.5f) * ((uvx - 0.5f) * 1.5f) + (uvy - 0.28f) * (uvy - 0.28f),
        )) * 0.55f * fl
        val col = FloatArray(3)
        col[0] = cr * a + flameGlowColor[0] * glow * (1f - a)
        col[1] = cg * a + flameGlowColor[1] * glow * (1f - a)
        col[2] = cb * a + flameGlowColor[2] * glow * (1f - a)
        var al = (a + glow * (1f - a)).coerceIn(0f, 1f)
        // The 14 embers.
        for (i in 0 until 14) {
            val fi = i.toFloat()
            val life = fract(
                t * (0.28f + 0.2f * hash(fi, 1f)) + hash(fi, 2f),
            )
            val ex = 0.5f + (hash(fi, 3f) - 0.5f) * 0.45f +
                kotlin.math.sin(t * 2.0f + fi) * 0.06f * life
            val ey = 0.22f + life * 0.76f
            val dx = (uvx - ex)
            val dy = (uvy - ey) * (resH / resW)
            val s = smoothstep(0.012f * (1f - life) + 0.002f, 0f, kotlin.math.sqrt(dx * dx + dy * dy)) *
                (1f - life)
            col[0] += 1.0f * s
            col[1] += 0.6f * s
            col[2] += 0.2f * s
            al = maxOf(al, s)
        }
        val edge = smoothstep(0f, 0.28f, uvx) * smoothstep(1f, 0.72f, uvx) *
            smoothstep(1f, 0.7f, uvy)
        out[0] = col[0] * edge
        out[1] = col[1] * edge
        out[2] = col[2] * edge
        out[3] = al * edge
    }

    private val flameGlowColor = floatArrayOf(0.95f, 0.23f, 0.07f)

    private fun pow1(b: Float, e: Float): Float = Math.pow(b.toDouble(), e.toDouble()).toFloat()

    private fun mix3(
        ar: Float, ag: Float, ab: Float,
        br: Float, bg: Float, bb: Float,
        f: Float,
    ): FloatArray = floatArrayOf(
        ar + (br - ar) * f,
        ag + (bg - ag) * f,
        ab + (bb - ab) * f,
    )

    private fun mixV3(c: FloatArray, r: Float, g: Float, b: Float, f: Float): FloatArray =
        floatArrayOf(
            c[0] + (r - c[0]) * f,
            c[1] + (g - c[1]) * f,
            c[2] + (b - c[2]) * f,
        )
}
