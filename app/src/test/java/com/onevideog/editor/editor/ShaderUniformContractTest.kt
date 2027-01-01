package com.onevideog.editor.editor

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.10.1 (PARTE 1) — the Media3 1.4.1 uniform-binding contract, asserted as
 * static facts about EVERY shader the app ships:
 *
 * 1. NO shader declares a uniform ARRAY. GlProgram keys active uniforms by
 *    the name `glGetActiveUniform` reports, and for `uniform float x[7]` the
 *    active name is `x[0]` — so `setFloatsUniform("x", …)` failed
 *    `checkNotNull(uniformByName.get("x"))` with an NPE on the GL thread,
 *    surfacing as ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED (op=pvw-d3c53b2f,
 *    pvw-516f3f89; realme RMX3624 / Mali-G57 / Android 13). Renaming to
 *    `x[0]` is NOT a fix either: `Uniform.bind` calls
 *    `glUniform1fv(location, count=1, …)`, which uploads element 0 only.
 *    (Verified in the 1.4.1 sources, GlProgram.java lines 205–206 and 438.)
 *
 * 2. EVERY name the glue passes to `setBufferAttribute` / `setSamplerTexIdUniform`
 *    / `setInt(s)Uniform` / `setFloat(s)Uniform` is declared as a uniform or
 *    attribute in a shader the app compiles — an undeclared name is the same
 *    `checkNotNull` NPE class (uniformByName only knows ACTIVE names).
 *
 * RED on the pre-fix tree: the blur shader declared `u_Weights[7]` (assertion
 * 1 fails). GREEN after the fix.
 */
class ShaderUniformContractTest {

    /** Every GLSL source the app compiles (shader label -> code). */
    private val shaders: List<Pair<String, String>> = listOf(
        "vertex" to GlShaderProgramBase.VERTEX_SHADER_CODE,
        "blur" to ClipEffectMath.blurFragmentShaderCode(),
        "vignette" to ClipEffectMath.vignetteFragmentShaderCode(),
        "sharpen" to ClipEffectMath.sharpenFragmentShaderCode(),
        "curves" to CurveMath.curvesFragmentShaderCode(),
        "transition" to TransitionShaders.fragmentShaderCode(),
    )

    @Test
    fun `no app shader declares a uniform array`() {
        for ((label, code) in shaders) {
            val arrays = Regex("""uniform\s+\w+\s+(\w+)\s*\[""")
                .findAll(code).map { it.groupValues[1] }.toList()
            assertTrue(
                "$label shader declares uniform arrays $arrays — Media3 1.4.1 " +
                    "binds the ACTIVE name 'x[0]' and setFloatsUniform('x') NPEs " +
                    "(ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED)",
                arrays.isEmpty(),
            )
        }
    }

    @Test
    fun `every uniform name the glue sets is declared in an app shader`() {
        val declared = shaders
            .flatMap { (_, code) ->
                Regex("""(?:uniform|attribute)\s+\w+\s+(\w+)""")
                    .findAll(code).map { it.groupValues[1] }
            }.toSet()
        // v0.12.0: the AGSL flame (RuntimeShader.setFloatUniform) is a DIFFERENT
        // API from Media3's GlProgram glue this contract asserts — scanning
        // it would flag u_res/u_time against the Media3 GLSL set. The flame's
        // uniform contract is pinned by FlameShaderSourceTest.
        val sources = productionKotlinSources()
            .filter { (file, _) -> file.name != "FlameEffect.kt" }
        val setter = Regex(
            """set(?:BufferAttribute|SamplerTexIdUniform|IntUniform|IntsUniform|FloatUniform|FloatsUniform)\(\s*"([^"]+)"""",
        )
        val used = sources.flatMap { (_, text) -> setter.findAll(text).map { it.groupValues[1] } }
            .toSortedSet()
        // The scan must be non-vacuous (it found the app's real call sites).
        assertTrue(
            "source scan found no set*Uniform call — scanner is broken, not the code",
            used.isNotEmpty(),
        )
        for (name in used) {
            // A template name (e.g. "u_Weight$i" — the loop variable fills
            // 0..6) resolves when a declared uniform starts with its prefix.
            val resolves = if ('$' in name) {
                declared.any { it.startsWith(name.substringBefore('$')) }
            } else {
                name in declared
            }
            assertTrue(
                "set*Uniform(\"$name\") is not declared in any app shader — Media3 " +
                    "1.4.1 uniformByName only knows ACTIVE names, this NPEs on the GL thread",
                resolves,
            )
        }
    }

    @Test
    fun `transition uniform constants are declared in the transition shader`() {
        // TransitionEffects passes names via TransitionShaders constants, not
        // string literals — the source scan of the other test cannot see
        // them, so the contract is asserted here directly.
        val code = TransitionShaders.fragmentShaderCode()
        for (constant in listOf(
            TransitionShaders.UNIFORM_PROGRESS,
            TransitionShaders.UNIFORM_PHASE,
            TransitionShaders.UNIFORM_MODE,
            TransitionShaders.UNIFORM_DIR,
        )) {
            assertTrue(
                "TransitionShaders constant $constant must be declared in the shader",
                Regex("""uniform\s+\w+\s+$constant\s*;""").containsMatchIn(code),
            )
        }
    }

    @Test
    fun `blur kernel is 7 scalar uniforms bound one by one`() {
        // The PARTE 1 fix itself: 7 scalar uniforms in the shader, 7 scalar
        // setFloatUniform calls in the glue (ClipGlEffects.kt), zero arrays.
        val code = ClipEffectMath.blurFragmentShaderCode()
        for (i in 0 until ClipEffectMath.TAPS) {
            assertTrue(code.contains("uniform float u_Weight$i;"))
        }
        val glue = productionKotlinSources()
            .first { (file, _) -> file.name == "ClipGlEffects.kt" }.second
        // The glue binds the taps in ONE loop with the template name
        // `setFloatUniform("u_Weight$i", weights[i])` — assert that exact
        // call exists (each i resolves to the shader's u_Weight0..6).
        assertTrue(
            "glue must bind the taps through setFloatUniform(\"u_Weight\$i\", weights[i])",
            glue.contains("setFloatUniform(\"u_Weight\$i\", weights[i])"),
        )
        assertTrue(
            "glue must not bind the old array uniform",
            !glue.contains("setFloatsUniform(\"u_Weights\""),
        )
    }

    /**
     * Production Kotlin sources (file + COMMENT-STRIPPED text), found from
     * the test working dir — the scan must see CODE, not the doc comments
     * that quote the old bug (the v0.10.1 fix comments legitimately mention
     * `setFloatsUniform("u_Weights", ...)` while explaining what was wrong).
     */
    private fun productionKotlinSources(): List<Pair<File, String>> {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null &&
            !File(dir, "app/src/main/java").isDirectory &&
            !File(dir, "src/main/java").isDirectory
        ) {
            dir = dir.parentFile
        }
        val base = dir?.let {
            if (File(it, "app/src/main/java").isDirectory) File(it, "app/src/main/java")
            else File(it, "src/main/java")
        } ?: error("project root not found from " + System.getProperty("user.dir"))
        return base.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.name }
            .map { it to stripComments(it.readText()) }
            .toList()
    }

    /** Removes /* */ and // comments — string literals survive untouched. */
    private fun stripComments(source: String): String =
        source
            .replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
            .replace(Regex("//[^\\n]*"), "")
}
