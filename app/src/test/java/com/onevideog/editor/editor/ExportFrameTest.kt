package com.onevideog.editor.editor

import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.ExportResolutionEnum
import com.onevideog.editor.data.OvgProject
import com.onevideog.editor.data.ProjectAspect
import com.onevideog.editor.editor.ExportConfig.OutputSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/**
 * v0.12.3 (RONDA 6, PONTO 1 — «"720p/1080p/2K" passa a significar o LADO
 * MENOR, em todos os aspectos (SOURCE e fixos), incluindo a base preta e o
 * boxPx dos textos. Se o encoder não suportar o tamanho, baixar com aviso
 * claro, sem falhar. Testar 720x1600, 1600x720 e 1:1»).
 *
 * RED on the pre-fix tree for the SOURCE cases: the export used
 * `Presentation.createForHeight(target)` — the HEIGHT fixed at the preset,
 * the width derived from the clip — so a 720×1600 clip at "1080p" was
 * encoded 486×1080 and [ExportVideoVerification] (short side = 1080)
 * rejected the file (`the OLD rule` below reproduces the arithmetic of
 * Media3 1.4.1's Presentation.configure).
 */
class ExportFrameTest {

    /** The three sources the owner asked to test: width to height. */
    private val sources = listOf(720f to 1600f, 1600f to 720f, 1080f to 1080f)

    private fun aspect(w: Float, h: Float) = w / h

    private fun project(aspect: ProjectAspect, vararg clipAspects: Float?): OvgProject = OvgProject(
        id = "p", name = "p", createdAtEpochMs = 0L, updatedAtEpochMs = 0L,
        aspect = aspect.name,
        clips = clipAspects.mapIndexed { i, a ->
            Clip(
                id = "c$i", uri = "u", displayName = "c", sourceDurationMs = 1000,
                width = a?.let { (it * 1000).roundToInt() } ?: 0,
                height = if (a == null) 0 else 1000,
            )
        },
    )

    // ------------------------------------------------- the reported sources

    @Test
    fun `720x1600 - the SHORT side is the preset at every resolution`() {
        val a = aspect(720f, 1600f)
        assertEquals(OutputSize(720, 1600), ExportFrame.sizeFor(720, a))
        assertEquals(OutputSize(1080, 2400), ExportFrame.sizeFor(1080, a))
        assertEquals(OutputSize(1440, 3200), ExportFrame.sizeFor(1440, a))
        ExportResolutionEnum.entries.forEach { res ->
            val s = ExportFrame.sizeFor(res.targetHeight, a)
            assertEquals("preset ${res.name}: short side", res.targetHeight, ExportFrame.shortSide(s))
        }
    }

    @Test
    fun `1600x720 - the SHORT side is the preset at every resolution`() {
        val a = aspect(1600f, 720f)
        assertEquals(OutputSize(1600, 720), ExportFrame.sizeFor(720, a))
        assertEquals(OutputSize(2400, 1080), ExportFrame.sizeFor(1080, a))
        assertEquals(OutputSize(3200, 1440), ExportFrame.sizeFor(1440, a))
        ExportResolutionEnum.entries.forEach { res ->
            val s = ExportFrame.sizeFor(res.targetHeight, a)
            assertEquals("preset ${res.name}: short side", res.targetHeight, ExportFrame.shortSide(s))
        }
    }

    @Test
    fun `1 to 1 - a square at the preset side`() {
        assertEquals(OutputSize(720, 720), ExportFrame.sizeFor(720, 1f))
        assertEquals(OutputSize(1080, 1080), ExportFrame.sizeFor(1080, 1f))
        assertEquals(OutputSize(1440, 1440), ExportFrame.sizeFor(1440, 1f))
    }

    @Test
    fun `the OLD rule - height fixed - gives the vertical clip a 486 px short side`() {
        // Media3 1.4.1 Presentation.createForHeight(h).configure(w, hIn):
        //   outputWidth = h * w / hIn ; outputHeight = h  (Presentation.java)
        val (w, h) = 720f to 1600f
        val oldWidth = (1080 * w / h).roundToInt()
        assertEquals(486, oldWidth)
        val oldShort = minOf(oldWidth, 1080)
        assertEquals(486, oldShort)
        // ... which the app's own verification rejects against "1080p":
        val verdict = ExportVideoVerification.verify(
            facts = ExportVideoVerification.EncodedFacts(
                width = oldWidth, height = 1080, rotation = 0, trackCodec = "video/avc",
                trackFps = 30f, bitrate = 10_000_000, durationMs = 1000, fileSizeBytes = 1_000_000,
            ),
            requestedHeight = 1080, requestedFps = 30,
            requestedCodecMime = "video/avc", requestedBitrateBps = 10_000_000,
        )
        assertFalse("the old frame failed the 1080p verification", verdict.ok)
        assertTrue(verdict.detail.contains("shortSide=486"))
        // The new rule gives the same clip a 1080 px short side.
        assertEquals(1080, ExportFrame.shortSide(ExportFrame.sizeFor(1080, aspect(w, h))))
    }

    // ----------------------------------------------------- SOURCE and fixed

    @Test
    fun `SOURCE - the frame follows the first clip's aspect with the preset as short side`() {
        val vertical = project(ProjectAspect.SOURCE, aspect(720f, 1600f))
        assertEquals(OutputSize(1080, 2400), ExportFrame.requestedSize(ExportResolutionEnum.P1080, vertical))
        val landscape = project(ProjectAspect.SOURCE, aspect(1600f, 720f))
        assertEquals(OutputSize(2400, 1080), ExportFrame.requestedSize(ExportResolutionEnum.P1080, landscape))
        val square = project(ProjectAspect.SOURCE, 1f)
        assertEquals(OutputSize(1080, 1080), ExportFrame.requestedSize(ExportResolutionEnum.P1080, square))
        // Mixed aspects: the FIRST clip decides the frame (the preview's rule).
        val mixed = project(ProjectAspect.SOURCE, aspect(1600f, 720f), aspect(720f, 1600f))
        assertEquals(OutputSize(2400, 1080), ExportFrame.requestedSize(ExportResolutionEnum.P1080, mixed))
    }

    @Test
    fun `SOURCE without clips is 16 by 9 - the black base`() {
        val empty = OvgProject(id = "e", name = "e", createdAtEpochMs = 0L, updatedAtEpochMs = 0L, aspect = ProjectAspect.SOURCE.name)
        assertEquals(OutputSize(1920, 1080), ExportFrame.requestedSize(ExportResolutionEnum.P1080, empty))
        assertEquals(OutputSize(1280, 720), ExportFrame.requestedSize(ExportResolutionEnum.P720, empty))
    }

    @Test
    fun `fixed aspects keep ExportConfig's frame - short side is the preset`() {
        ProjectAspect.entries.filter { it != ProjectAspect.SOURCE }.forEach { aspect ->
            ExportResolutionEnum.entries.forEach { res ->
                val fromConfig = ExportConfig.outputSize(res, aspect)
                val fromFrame = ExportFrame.requestedSize(res, project(aspect, aspect(1600f, 720f)))
                assertEquals("$aspect ${res.name}", fromConfig, fromFrame)
                assertEquals(res.targetHeight, ExportFrame.shortSide(fromFrame))
            }
        }
    }

    @Test
    fun `every preset and aspect gives even dimensions and the preset as short side`() {
        val aspects = listOf(
            16f / 9f, 4f / 3f, 3f / 4f, 9f / 16f, 1f, aspect(720f, 1600f), aspect(1600f, 720f),
            aspect(1080f, 2340f), aspect(2340f, 1080f), 2.39f, 1f / 2.39f, aspect(1080f, 1920f),
            aspect(1440f, 1080f), 0.01f, 100f,
        )
        for (a in aspects) {
            for (short in listOf(720, 1080, 1440, 540, 360)) {
                val s = ExportFrame.sizeFor(short, a)
                assertEquals("aspect=$a short=$short", 0, s.width % 2)
                assertEquals("aspect=$a short=$short", 0, s.height % 2)
                assertEquals("aspect=$a short=$short", short, ExportFrame.shortSide(s))
                assertTrue(s.width >= 2 && s.height >= 2)
            }
        }
    }

    @Test
    fun `a broken aspect falls back to the square`() {
        assertEquals(OutputSize(1080, 1080), ExportFrame.sizeFor(1080, Float.NaN))
        assertEquals(OutputSize(1080, 1080), ExportFrame.sizeFor(1080, 0f))
        assertEquals(OutputSize(1080, 1080), ExportFrame.sizeFor(1080, -1.5f))
    }

    // ------------------------------------------------------ the negotiation

    @Test
    fun `the encoder size is landscape - portrait frames are swapped`() {
        assertEquals(OutputSize(1920, 1080), ExportFrame.encoderSize(OutputSize(1080, 1920)))
        assertEquals(OutputSize(2400, 1080), ExportFrame.encoderSize(OutputSize(1080, 2400)))
        assertEquals(OutputSize(1920, 1080), ExportFrame.encoderSize(OutputSize(1920, 1080)))
        assertEquals(OutputSize(1080, 1080), ExportFrame.encoderSize(OutputSize(1080, 1080)))
        assertEquals(OutputSize(1080, 1920), ExportFrame.displaySize(OutputSize(1920, 1080), portrait = true))
        assertEquals(OutputSize(1920, 1080), ExportFrame.displaySize(OutputSize(1920, 1080), portrait = false))
    }

    @Test
    fun `negotiate - a supported request is kept exactly`() {
        val requested = OutputSize(1080, 1920)
        val n = ExportFrame.negotiate(
            requested,
            listOf(
                ExportFrame.EncoderCandidate("c2.android.avc.encoder", OutputSize(1920, 1080)),
                ExportFrame.EncoderCandidate("OMX.other", OutputSize(1920, 1080)),
            ),
        )!!
        assertEquals(requested, n.actual)
        assertFalse(n.downgraded)
        assertFalse(n.changed)
        assertEquals("c2.android.avc.encoder", n.encoder)
        assertEquals(1080, n.actualShortSide)
    }

    @Test
    fun `negotiate - the encoder's reduction is adopted and reported as a downgrade`() {
        // Media3's getSupportedResolution tries 0.95, 0.9, 0.85 … of the request.
        val requested = OutputSize(1080, 1920)
        val n = ExportFrame.negotiate(
            requested,
            listOf(
                ExportFrame.EncoderCandidate("A", OutputSize(1824, 1026)), // 0.95
                ExportFrame.EncoderCandidate("B", OutputSize(1536, 864)),  // 0.8
            ),
        )!!
        assertEquals(OutputSize(1026, 1824), n.actual)
        assertTrue(n.downgraded)
        assertTrue(n.changed)
        assertEquals("A", n.encoder)
        assertEquals(1080, n.requestedShortSide)
        assertEquals(1026, n.actualShortSide)
    }

    @Test
    fun `negotiate - the smallest gap wins and the first encoder wins a tie`() {
        val requested = OutputSize(1080, 1920)
        val n = ExportFrame.negotiate(
            requested,
            listOf(
                ExportFrame.EncoderCandidate("second", OutputSize(1728, 972)),
                ExportFrame.EncoderCandidate("first-tie", OutputSize(1728, 972)),
                ExportFrame.EncoderCandidate("worse", OutputSize(1440, 810)),
            ),
        )!!
        assertEquals("second", n.encoder)
        assertEquals(OutputSize(972, 1728), n.actual)
        // A larger-than-requested answer (alignment) never beats the exact one.
        val exact = ExportFrame.negotiate(
            requested,
            listOf(
                ExportFrame.EncoderCandidate("big", OutputSize(1944, 1098)),
                ExportFrame.EncoderCandidate("exact", OutputSize(1920, 1080)),
            ),
        )!!
        assertEquals("exact", exact.encoder)
        assertFalse(exact.changed)
    }

    @Test
    fun `negotiate - portrait frames come back in display orientation`() {
        val requested = OutputSize(1080, 2400) // encoder: 2400×1080
        val n = ExportFrame.negotiate(
            requested,
            listOf(ExportFrame.EncoderCandidate("A", OutputSize(2280, 1026))),
        )!!
        assertEquals(OutputSize(1026, 2280), n.actual)
        assertTrue(n.downgraded)
        // Landscape stays landscape.
        val l = ExportFrame.negotiate(
            OutputSize(2400, 1080),
            listOf(ExportFrame.EncoderCandidate("A", OutputSize(2280, 1026))),
        )!!
        assertEquals(OutputSize(2280, 1026), l.actual)
    }

    @Test
    fun `negotiate - encoders without a supported size are dropped - none left is null`() {
        val requested = OutputSize(1440, 2560)
        val n = ExportFrame.negotiate(
            requested,
            listOf(
                ExportFrame.EncoderCandidate("cannot", null),
                ExportFrame.EncoderCandidate("can", OutputSize(1920, 1080)),
            ),
        )!!
        assertEquals("can", n.encoder)
        assertEquals(OutputSize(1080, 1920), n.actual)
        assertNull(ExportFrame.negotiate(requested, listOf(ExportFrame.EncoderCandidate("cannot", null))))
        assertNull(ExportFrame.negotiate(requested, emptyList()))
    }

    @Test
    fun `negotiate - the bitrate step keeps the encoders closest to the requested bitrate`() {
        val requested = OutputSize(1920, 1080)
        val same = OutputSize(1920, 1080)
        val n = ExportFrame.negotiate(
            requested,
            listOf(
                ExportFrame.EncoderCandidate("clamped-far", same, bitrateGap = 4_000_000),
                ExportFrame.EncoderCandidate("clamped-near", same, bitrateGap = 1_000_000),
                ExportFrame.EncoderCandidate("clamped-far-2", same, bitrateGap = 4_000_000),
            ),
        )!!
        assertEquals("clamped-near", n.encoder)
        // A worse resolution never wins through a better bitrate: the steps
        // run in Media3's order (resolution first).
        val byResolution = ExportFrame.negotiate(
            requested,
            listOf(
                ExportFrame.EncoderCandidate("small-but-exact-bitrate", OutputSize(1280, 720), bitrateGap = 0),
                ExportFrame.EncoderCandidate("exact-size", same, bitrateGap = 3_000_000),
            ),
        )!!
        assertEquals("exact-size", byResolution.encoder)
    }

    @Test
    fun `negotiate - the bitrate mode step drops the encoders that refuse CBR`() {
        val requested = OutputSize(1920, 1080)
        val same = OutputSize(1920, 1080)
        val cbr = ExportFrame.negotiate(
            requested,
            listOf(
                ExportFrame.EncoderCandidate("vbr-only", same, bitrateModeOk = false),
                ExportFrame.EncoderCandidate("cbr-ok", same, bitrateModeOk = true),
            ),
        )!!
        assertEquals("cbr-ok", cbr.encoder)
        assertNull(
            ExportFrame.negotiate(
                requested,
                listOf(ExportFrame.EncoderCandidate("vbr-only", same, bitrateModeOk = false)),
            ),
        )
    }

    // ------------------------------------------- verification at the real size

    @Test
    fun `the verification passes at the negotiated size for the three sources`() {
        for ((w, h) in sources) {
            val a = w / h
            ExportResolutionEnum.entries.forEach { res ->
                val requested = ExportFrame.requestedSize(res, project(ProjectAspect.SOURCE, a))
                // The encoder cannot do it: Media3 lowers it by 0.8.
                val n = ExportFrame.negotiate(
                    requested,
                    listOf(
                        ExportFrame.EncoderCandidate(
                            "A",
                            ExportFrame.encoderSize(
                                OutputSize(
                                    (requested.width * 0.8f).roundToInt(),
                                    (requested.height * 0.8f).roundToInt(),
                                ),
                            ),
                        ),
                    ),
                )!!
                // What the output file reports: the coded (landscape) frame + the rotation.
                val coded = ExportFrame.encoderSize(n.actual)
                val rotation = if (n.actual.height > n.actual.width) 90 else 0
                val verdict = ExportVideoVerification.verify(
                    facts = ExportVideoVerification.EncodedFacts(
                        width = coded.width, height = coded.height, rotation = rotation,
                        trackCodec = "video/avc", trackFps = 30f, bitrate = 12_000_000,
                        durationMs = 1000, fileSizeBytes = 1_500_000,
                    ),
                    requestedHeight = n.actualShortSide,
                    requestedFps = 30,
                    requestedCodecMime = "video/avc",
                    requestedBitrateBps = 12_000_000,
                )
                assertTrue("source ${w}x${h} ${res.name}: ${verdict.detail}", verdict.ok)
                // Verifying the SAME file against the REQUESTED preset would have
                // failed — the silent-downgrade failure this round fixes.
                if (n.downgraded) {
                    val stale = ExportVideoVerification.verify(
                        facts = ExportVideoVerification.EncodedFacts(
                            width = coded.width, height = coded.height, rotation = rotation,
                            trackCodec = "video/avc", trackFps = 30f, bitrate = 12_000_000,
                            durationMs = 1000, fileSizeBytes = 1_500_000,
                        ),
                        requestedHeight = res.targetHeight, requestedFps = 30,
                        requestedCodecMime = "video/avc", requestedBitrateBps = 12_000_000,
                    )
                    assertFalse(stale.ok)
                }
            }
        }
    }

    @Test
    fun `an exactly supported file verifies at every preset for the three sources`() {
        for ((w, h) in sources) {
            val a = w / h
            for (res in ExportResolutionEnum.entries) {
                val s = ExportFrame.requestedSize(res, project(ProjectAspect.SOURCE, a))
                assertNotNull(s)
                val coded = ExportFrame.encoderSize(s)
                val rotation = if (s.height > s.width) 90 else 0
                val verdict = ExportVideoVerification.verify(
                    facts = ExportVideoVerification.EncodedFacts(
                        width = coded.width, height = coded.height, rotation = rotation,
                        trackCodec = "video/avc", trackFps = 30f, bitrate = 10_000_000,
                        durationMs = 1000, fileSizeBytes = 1_000_000,
                    ),
                    requestedHeight = res.targetHeight, requestedFps = 30,
                    requestedCodecMime = "video/avc", requestedBitrateBps = 10_000_000,
                )
                assertTrue("source ${w}x${h} ${res.name}: ${verdict.detail}", verdict.ok)
            }
        }
    }
}
