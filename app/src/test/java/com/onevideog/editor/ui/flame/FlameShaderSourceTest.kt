package com.onevideog.editor.ui.flame

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.0 — the flame shader porting contract:
 *  - the AGSL source is the attached GLSL with ONLY the dialect
 *    adaptations (no math change, no drawn replacement);
 *  - the static fallback freezes a real instant;
 *  - the API gate is 33+.
 */
class FlameShaderSourceTest {

    @Test
    fun `o porto AGSL mantem a matematica do GLSL anexo - linha a linha`() {
        // Every constant of the attached shader, in the AGSL source.
        val a = FlameShader.AGSL_SOURCE
        // hash/noise/fbm constants.
        assertTrue(a.contains("123.34,456.21"))
        assertTrue(a.contains("45.32"))
        assertTrue(a.contains("3.0-2.0*f"))
        assertTrue(a.contains("for(int i=0;i<5;i++)"))
        assertTrue(a.contains("p*2.03+float2(1.7,9.2)"))
        // The body shape constants.
        assertTrue(a.contains("(uv.y-0.04)/0.92"))
        assertTrue(a.contains("x*1.7,y*2.1-t*1.9"))
        assertTrue(a.contains("5.2,1.3"))
        assertTrue(a.contains("t*0.6"))
        assertTrue(a.contains("0.4"))
        assertTrue(a.contains("p*1.35+w*2.2"))
        assertTrue(a.contains("sin(t*2.3+y*4.0)*0.05"))
        assertTrue(a.contains("0.72*pow(max(1.0-h,0.0),0.75)"))
        assertTrue(a.contains("smoothstep(-0.02,0.2,y)"))
        assertTrue(a.contains("(n-0.5)*(0.7+2.6*h)-h*0.25"))
        assertTrue(a.contains("smoothstep(0.0,0.55,d)*smoothstep(-0.02,0.06,y)*(1.0-smoothstep(0.86,1.0,y))"))
        // The heat gradient's five stops.
        assertTrue(a.contains("0.35,0.02,0.0"))
        assertTrue(a.contains("0.95,0.23,0.07"))
        assertTrue(a.contains("1.0,0.55,0.08"))
        assertTrue(a.contains("1.0,0.83,0.35"))
        assertTrue(a.contains("1.0,0.97,0.86"))
        // Glow + flicker + embers + edge fade.
        assertTrue(a.contains("0.85+0.15*noise"))
        assertTrue(a.contains("exp(-3.2*length"))
        assertTrue(a.contains("i<14;i++"))
        assertTrue(a.contains("0.012*(1.0-life)+0.002"))
        assertTrue(a.contains("0.28+0.2*hash"))
        assertTrue(a.contains("0.22+life*0.76"))
        assertTrue(a.contains("smoothstep(1.0,0.7,uv.y)"))
    }

    @Test
    fun `as adaptacoes de dialecto sao SO mecanicas`() {
        val a = FlameShader.AGSL_SOURCE
        // float2/float3/float4 — the AGSL types; vec2/vec3/vec4 are gone…
        assertTrue(a.contains("float2"))
        assertTrue(a.contains("float3"))
        assertTrue(a.contains("float4"))
        assertFalse(a.contains("vec2"))
        assertFalse(a.contains("vec3("))
        assertFalse(a.contains("vec4("))
        // …the GLSL entry points are replaced by the AGSL ones…
        assertFalse(a.contains("gl_FragColor"))
        assertFalse(a.contains("gl_FragCoord"))
        assertFalse(a.contains("precision highp"))
        assertFalse(a.contains("void main()"))
        // …and the AGSL contract is present: the uniforms + the main that
        // takes fragCoord and RETURNS the colour (AGSL main signature)…
        assertTrue(a.contains("uniform float2 u_res; uniform float u_time;"))
        assertTrue(a.contains("float4 main(float2 fragCoord)"))
        assertTrue(a.contains("return float4(col,al)*edge;"))
        // …and PR#34's orientation fix: the y is FLIPPED to GL semantics
        // (AGSL's origin is the top-left) so the flame rises UP like the
        // GLSL/CPU paths.
        assertTrue(a.contains("float2(fragCoord.x, u_res.y-fragCoord.y)/u_res"))
    }

    @Test
    fun `o GLSL de referencia e o ficheiro anexo verbatim`() {
        val g = FlameShader.GLSL_REFERENCE
        // The attached file's first and last lines, verbatim.
        assertTrue(g.trim().startsWith("precision highp float;"))
        assertTrue(g.trim().endsWith("}"))
        assertTrue(g.contains("gl_FragColor=vec4(col,al)*edge;"))
        assertTrue(g.contains("uniform vec2 u_res; uniform float u_time;"))
    }

    @Test
    fun `o porto AGSL e o GLSL tem a MESMA matematica - constantes`() {
        // A matemática prova-se pelas CONSTANTES: o mesmo multiset de
        // literais numéricos (ordem-insensível) nos DOIS dialectos — nada
        // foi mudado, acrescentado ou removido no campo de valores.
        fun constants(src: String): List<String> =
            // Literal NÚMEROS only — \b keeps the dialect's float2/float4
            // type tokens out of the math comparison.
            Regex("""(?<![\w.])-?\d+\.?\d*(?![\w])""").findAll(src)
                .map { it.value }.sorted().toList()
        val agsl = constants(FlameShader.AGSL_SOURCE)
        val glsl = constants(FlameShader.GLSL_REFERENCE)
        assertEquals(glsl, agsl)
    }

    @Test
    fun `o gate de suporte e API 33+`() {
        assertFalse(FlameShader.supported(32))
        assertTrue(FlameShader.supported(33))
        assertTrue(FlameShader.supported(34))
    }

    @Test
    fun `o fallback estatico congela um instante real do shader`() {
        assertEquals(1.7f, FlameFallbackRenderer.FROZEN_T)
        assertEquals(480, FlameFallbackRenderer.OUTPUT_W)
        assertEquals(960, FlameFallbackRenderer.OUTPUT_H)
    }
}
