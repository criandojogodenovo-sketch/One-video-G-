package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.3 (RONDA 6, PONTO 1 — «"720p/1080p/2K" passa a significar o LADO
 * MENOR, em todos os aspectos (SOURCE e fixos), incluindo a base preta e o
 * boxPx dos textos. Se o encoder não suportar o tamanho, baixar com aviso
 * claro, sem falhar. … A mensagem de erro tem de dizer a causa real»).
 *
 * The static contract of the export pipeline — the repository's technique
 * (source contracts reading the .kt files). RED on the pre-fix tree:
 * CompositionFactory used `Presentation.createForHeight(resolution
 * .targetHeight)` for SOURCE, generated the black base at a 720 px short
 * side, verified against the PRESET (so Media3's silent size fallback failed
 * the export) and reported a verification failure as COPY_ERROR.
 */
class ExportShortSideContractTest {

    private fun source(rel: String): String {
        val f = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
        return f.readText()
    }

    private val factory by lazy { source("src/main/java/com/onevideog/editor/editor/CompositionFactory.kt") }
    private val manager by lazy { source("src/main/java/com/onevideog/editor/editor/ExportManager.kt") }
    private val probe by lazy { source("src/main/java/com/onevideog/editor/editor/ExportEncoderProbe.kt") }
    private val clipEffects by lazy { source("src/main/java/com/onevideog/editor/editor/ClipEffectsFactory.kt") }
    private val screen by lazy { source("src/main/java/com/onevideog/editor/ui/export/ExportScreen.kt") }
    private val service by lazy { source("src/main/java/com/onevideog/editor/editor/ExportService.kt") }
    private val stringsEn by lazy { source("src/main/res/values/strings.xml") }
    private val stringsPt by lazy { source("src/main/res/values-pt/strings.xml") }

    // --------------------------------------------------- the composition frame

    @Test
    fun `the composition never fixes the HEIGHT again - createForHeight is gone`() {
        // Code lines only (comments may name the old call while explaining the fix).
        val code = factory.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        assertFalse(
            "Presentation.createForHeight fixes the height: a vertical clip's short side became its width",
            code.contains("createForHeight("),
        )
    }

    @Test
    fun `every aspect gets the same explicit frame with the preset as short side`() {
        // The build takes an optional negotiated size…
        assertTrue(factory.contains("outputSize: ExportConfig.OutputSize? = null,"))
        // …defaults to the requested frame (short side = preset)…
        assertTrue(factory.contains("val output = outputSize ?: ExportFrame.requestedSize(resolution, project)"))
        // …and the composition Presentation is that frame, for SOURCE and fixed alike
        // (no ProjectAspect.SOURCE branch around the Presentation any more).
        val presentation = factory.substringAfter("val compositionEffects = mutableListOf")
            .substringBefore("val composition = Composition.Builder")
        assertTrue(presentation.contains("Presentation.createForWidthAndHeight("))
        assertTrue(presentation.contains("output.width,"))
        assertTrue(presentation.contains("output.height,"))
        assertTrue(presentation.contains("Presentation.LAYOUT_SCALE_TO_FIT"))
        assertFalse(presentation.contains("ProjectAspect.SOURCE"))
    }

    @Test
    fun `the black base is the OUTPUT frame - never a 720 px stub stretched by the Presentation`() {
        val base = factory.substringAfter("private fun blackFrameFile(")
        assertTrue(base.contains("val size = output ?: ExportFrame.sizeFor(targetHeight, aspect)"))
        // The size is part of the file name — a stale file of another size is never reused.
        assertTrue(base.contains("\"black_base_\${size.width}x\${size.height}.png\""))
        assertTrue(base.contains(".createBitmap(w, h,"))
        assertFalse(base.contains("val shortSide = 720"))
        // The item is built from the frame's aspect and pixel size.
        val item = factory.substringAfter("private fun buildBlackBaseItem(").substringBefore("private fun blackFrameFile(")
        assertTrue(item.contains("it.width.toFloat() / it.height.toFloat()"))
        assertTrue(item.contains("val outW = fixedOutput?.width ?: ExportFrame.sizeFor(targetHeight, aspect).width"))
        assertTrue(item.contains("val outH = fixedOutput?.height ?: ExportFrame.sizeFor(targetHeight, aspect).height"))
    }

    @Test
    fun `the text boxPx follows the same output frame for every clip item`() {
        // buildClipItem and buildSegmentItem derive their frame px basis from
        // the frame — short side = preset — not from targetHeight × clip aspect.
        val clipItem = factory.substringAfter("private fun buildClipItem(").substringBefore("private fun buildSegmentItem(")
        val segment = factory.substringAfter("private fun buildSegmentItem(").substringBefore("// ------------------------------------------------------------------ audio")
        for (part in listOf(clipItem, segment)) {
            assertTrue(part.contains("?: ExportFrame.sizeFor(targetHeight, ExpandedOverlays.projectContentAspect(project))"))
            assertFalse(part.contains("Math.round(targetHeight * (clip.sourceAspect"))
            assertTrue(part.contains("outputWidthPx = outW,"))
            assertTrue(part.contains("outputHeightPx = outH,"))
        }
    }

    @Test
    fun `SOURCE overlays are laid out on the one output frame - like the fixed aspects`() {
        // The overlayWindowsForClip call lays the overlays on the OUTPUT frame.
        val call = clipEffects.substringAfter("frameAspect = ExpandedOverlays")
        assertTrue(call.startsWith(".projectContentAspect(project),"))
        assertFalse(clipEffects.contains("?: clip.sourceAspect ?: 16f / 9f,"))
        assertTrue(clipEffects.contains("frameAspect = window.frameAspect,"))
    }

    // ------------------------------------------------------- the negotiation

    @Test
    fun `the size is negotiated BEFORE the composition is built and used everywhere`() {
        val body = manager.substringAfter("val negotiated = negotiateSize(")
            .substringBefore("// ------------------------------------------------------------------ engine")
        // Order: negotiate → build at the negotiated frame (the body starts
        // right after the negotiation call).
        assertTrue(body.startsWith("project, resolution, quality, videoOptions, exportOp)"))
        assertTrue(body.indexOf("sizePlan = negotiated") < body.indexOf("CompositionFactory.build("))
        assertTrue(body.contains("outputSize = negotiated.actual,"))
        // The notice reaches the user while running and when done.
        assertTrue(body.contains("emit(State.Running(0, sizeNote))"))
        assertTrue(body.contains("emit(State.Done(destinationUri, durationMs, sizeDoneNote(negotiated)))"))
        // The verification expects the NEGOTIATED short side.
        assertTrue(body.contains("expectedShortSide = negotiated.actualShortSide,"))
        assertTrue(manager.contains("requestedHeight = expectedShortSide ?: videoOptions.resolution.targetHeight,"))
    }

    @Test
    fun `the probe asks Media3's own utilities in Media3's own order`() {
        assertTrue(probe.contains("EncoderSelector.DEFAULT.selectEncoderInfos(mime)"))
        assertTrue(probe.contains("EncoderUtil.getSupportedResolution(info, mime, encoderSize.width, encoderSize.height)"))
        assertTrue(probe.contains("EncoderUtil.getSupportedBitrateRange(info, mime).clamp(bitrateBps)"))
        assertTrue(probe.contains("EncoderUtil.isBitrateModeSupported(info, mime, bitrateMode)"))
        // Every query guarded (vendor blobs have thrown here).
        assertTrue(probe.contains("}.getOrDefault(Long.MAX_VALUE)"))
        assertTrue(probe.contains("}.getOrDefault(false)"))
    }

    @Test
    fun `the export state carries the size notice`() {
        assertTrue(manager.contains("data class Running(val progressPercent: Int, val note: String? = null) : State"))
        assertTrue(manager.contains("data class Done(val outputUri: Uri, val durationMs: Long, val note: String? = null) : State"))
        assertTrue(manager.contains("emit(State.Running(pct, sizeNote(sizePlan)))"))
    }

    @Test
    fun `the size decision and Media3's own fallback report are in the diagnostics`() {
        assertTrue(manager.contains("\"EXPORT_SIZE\""))
        assertTrue(manager.contains("override fun onFallbackApplied("))
        assertTrue(manager.contains("\"EXPORT_FALLBACK\""))
        assertTrue(manager.contains("\"outputHeight\" to fallbackTransformationRequest.outputHeight.toString()"))
    }

    // ------------------------------------------------- the real cause of a failure

    @Test
    fun `a verification failure is its own category - never COPY_ERROR again`() {
        assertTrue(manager.contains("VERIFY_FAILED,"))
        assertTrue(manager.contains("val failure = if (verifyFailed != null) Failure.VERIFY_FAILED else Failure.COPY_ERROR"))
        assertTrue(manager.contains("cat=\${failure.name} detail=\${detail ?: \"-\"}"))
        // The causes are localized and specific.
        for (s in listOf(
            "R.string.export_verify_no_video",
            "R.string.export_verify_duration",
            "R.string.export_verify_res_mismatch",
            "R.string.export_verify_codec_mismatch",
            "R.string.export_verify_exception",
        )) {
            assertTrue("missing $s", manager.contains(s))
        }
        // …and the verdict exposes the measured facts.
        val verdict = source("src/main/java/com/onevideog/editor/editor/ExportVideoVerification.kt")
        assertTrue(verdict.contains("val resolutionMismatch: Pair<Int, Int>? = null,"))
        assertTrue(verdict.contains("val codecMismatch: Pair<String, String>? = null,"))
        assertTrue(verdict.contains("resolutionMismatch = if (resOk) null else realShort to requestedHeight,"))
    }

    @Test
    fun `the UI and the notification name the real cause`() {
        assertTrue(screen.contains("ExportManager.Failure.VERIFY_FAILED -> stringResource(R.string.error_verify_failed)"))
        assertTrue(screen.contains("ExportManager.Failure.COPY_ERROR -> stringResource(R.string.error_copy_failed)"))
        assertFalse(screen.contains("Failure.COPY_ERROR -> stringResource(R.string.error_file_unreadable)"))
        assertTrue(service.contains("ExportManager.Failure.VERIFY_FAILED -> R.string.error_verify_failed"))
        assertTrue(service.contains("ExportManager.Failure.COPY_ERROR -> R.string.error_copy_failed"))
        assertFalse(service.contains("Failure.COPY_ERROR -> R.string.error_file_unreadable"))
        // The lowered-export notice is shown while running and when done.
        assertEquals(2, Regex("""s\.note\?\.let \{ note ->""").findAll(screen).count())
    }

    @Test
    fun `the new strings exist in both locales with the same format arguments`() {
        for (name in listOf(
            "export_size_downgraded", "export_size_downgraded_done", "error_verify_failed",
            "error_copy_failed", "export_verify_no_video", "export_verify_duration",
            "export_verify_res_mismatch", "export_verify_codec_mismatch", "export_verify_exception",
        )) {
            val en = Regex("""name="$name">([^<]*)<""").find(stringsEn)?.groupValues?.get(1)
            val pt = Regex("""name="$name">([^<]*)<""").find(stringsPt)?.groupValues?.get(1)
            assertTrue("missing en $name", en != null)
            assertTrue("missing pt $name", pt != null)
            assertEquals(
                "format arguments differ for $name: '$en' vs '$pt'",
                Regex("""%\d+\$(?:\.\d+)?[sdf]""").findAll(en!!).map { it.value }.sorted().toList(),
                Regex("""%\d+\$(?:\.\d+)?[sdf]""").findAll(pt!!).map { it.value }.sorted().toList(),
            )
        }
    }
}
