package com.onevideog.editor.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.0 (interface — «EXPORTAR»): the pure export video options —
 * resolution/fps/bitrate/mode/codec, the size estimate, and the
 * device-support gates.
 */
class ExportVideoOptionsTest {

    // ---- the enums carry the mockup's values ----

    @Test
    fun `resolucoes - 720p 1080p 2K`() {
        val res = ExportVideoOptions.Resolution.entries
        assertEquals(3, res.size)
        assertEquals(720, res[0].height)
        assertEquals(1080, res[1].height)
        assertEquals(1440, res[2].height)
        assertEquals("2K", res[2].label)
    }

    @Test
    fun `fps - 24 30 60`() {
        val fps = ExportVideoOptions.Fps.entries
        assertEquals(listOf(24, 30, 60), fps.map { it.fps })
    }

    @Test
    fun `bitrates - 8 12 20 Mbps`() {
        val b = ExportVideoOptions.Bitrate.entries
        assertEquals(listOf(8_000_000, 12_000_000, 20_000_000), b.map { it.bps })
        assertEquals("8 Mbps", b[0].label)
    }

    @Test
    fun `codecs - mimes do Media3`() {
        assertEquals(
            androidx.media3.common.MimeTypes.VIDEO_H264,
            ExportVideoOptions.Codec.H264.mime,
        )
        assertEquals(
            androidx.media3.common.MimeTypes.VIDEO_H265,
            ExportVideoOptions.Codec.H265.mime,
        )
    }

    // ---- the size estimate ----

    @Test
    fun `estimativa - bitrate x duracao com overhead`() {
        // 12 Mbps × 60 s × 1.15 / 8 = 103.5 MB (CBR).
        val cbr = ExportVideoOptions.estimatedBytes(
            ExportVideoOptions.Bitrate.B12,
            ExportVideoOptions.BitrateMode.CBR,
            60_000L,
        )
        assertTrue("cbr=$cbr", kotlin.math.abs(cbr - 103_500_000L) <= 4L)
        // VBR shaves 10%: 93.15 MB.
        val vbr = ExportVideoOptions.estimatedBytes(
            ExportVideoOptions.Bitrate.B12,
            ExportVideoOptions.BitrateMode.VBR,
            60_000L,
        )
        assertTrue("vbr=$vbr", kotlin.math.abs(vbr - 93_150_000L) <= 4L)
    }

    @Test
    fun `formato - MB acima de 1, KB abaixo`() {
        assertEquals("≈ 320 MB", ExportVideoOptions.formatEstimatedSize(320L * 1024 * 1024))
        // 99.5e6 bytes = 94.9 MiB — MB binário (1024²).
        assertEquals("≈ 94.9 MB", ExportVideoOptions.formatEstimatedSize(99_500_000L))
        assertEquals("≈ 100 MB", ExportVideoOptions.formatEstimatedSize(100L * 1024 * 1024))
        assertEquals("≈ 512 KB", ExportVideoOptions.formatEstimatedSize(512 * 1024))
        assertEquals("—", ExportVideoOptions.formatEstimatedSize(-1))
    }

    // ---- device support gates ----

    @Test
    fun `suporte completo - tudo oferecido`() {
        val s = ExportVideoOptions.deviceSupport(
            h264Encodable = true,
            h265Encodable = true,
            maxSupportedHeight = 2160,
            maxSupportedFps = 60,
        )
        assertEquals(3, s.resolutions().size) // 2K incluída
        assertEquals(3, s.fps().size)         // 60 incluído
        assertEquals(2, s.codecs().size)      // H.264 + H.265
    }

    @Test
    fun `sem 2K - a resolucao para em 1080p`() {
        val s = ExportVideoOptions.deviceSupport(
            h264Encodable = true,
            h265Encodable = true,
            maxSupportedHeight = 1080,
            maxSupportedFps = 60,
        )
        assertFalse(ExportVideoOptions.Resolution.P1440 in s.resolutions())
        assertTrue(ExportVideoOptions.Resolution.P1080 in s.resolutions())
    }

    @Test
    fun `sem 60fps - fps para em 30`() {
        val s = ExportVideoOptions.deviceSupport(
            h264Encodable = true,
            h265Encodable = true,
            maxSupportedHeight = 2160,
            maxSupportedFps = 30,
        )
        assertFalse(ExportVideoOptions.Fps.FPS60 in s.fps())
        assertTrue(ExportVideoOptions.Fps.FPS30 in s.fps())
    }

    @Test
    fun `sem H265 - so H264`() {
        val s = ExportVideoOptions.deviceSupport(
            h264Encodable = true,
            h265Encodable = false,
            maxSupportedHeight = 2160,
            maxSupportedFps = 60,
        )
        assertEquals(listOf(ExportVideoOptions.Codec.H264), s.codecs())
    }

    @Test
    fun `sem H264 o H265 fica sozinho - nunca uma lista vazia`() {
        // Um aparelho exótico sem H.264: o H.265 é oferecido sozinho (a
        // lista de codecs NUNCA fica vazia — ver ifEmpty no EncoderSupport).
        val s = ExportVideoOptions.EncoderSupport(h264 = false, h265 = true)
        assertEquals(listOf(ExportVideoOptions.Codec.H265), s.codecs())
        // E o caso patológico sem NENHUM codec conhecido cai no H.264.
        val none = ExportVideoOptions.EncoderSupport(h264 = false, h265 = false)
        assertEquals(listOf(ExportVideoOptions.Codec.H264), none.codecs())
    }
}

/**
 * v0.12.0 → PR#34 — the exported-file VERIFICATION (pure): the codec from
 * the VIDEO TRACK (video/avc|video/hevc), FPS/bitrate as WARNINGS (never
 * discard a playable file), resolution/codec as the only failures.
 */
class ExportVideoVerificationTest {

    private fun facts(
        w: Int = 1920,
        h: Int = 1080,
        rot: Int = 0,
        codec: String = "video/avc",
        fps: Float? = 30f,
        bitrate: Long = 12_000_000L,
        dur: Long = 10_000L,
        size: Long = 100_000_000L,
    ) = ExportVideoVerification.EncodedFacts(
        width = w, height = h, rotation = rot, trackCodec = codec,
        trackFps = fps, bitrate = bitrate, durationMs = dur, fileSizeBytes = size,
    )

    @Test
    fun `ficheiro conforme - tudo passa, sem avisos`() {
        val v = ExportVideoVerification.verify(
            facts(), 1080, 30, androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        assertTrue(v.detail, v.ok)
        assertTrue(v.warnings.isEmpty())
    }

    @Test
    fun `o codec vem da FAIXA - video avc e video hevc sao os nomes reais`() {
        // PR#34 (ponto 1): o que o MediaExtractor devolve de verdade.
        val avc = ExportVideoVerification.verify(
            facts(codec = "video/avc"), 1080, 30,
            androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        assertTrue(avc.detail, avc.ok)
        val hevc = ExportVideoVerification.verify(
            facts(codec = "video/hevc"), 1080, 30,
            androidx.media3.common.MimeTypes.VIDEO_H265, 12_000_000L,
        )
        assertTrue(hevc.detail, hevc.ok)
        // O container-level "video/mp4" (o que o MIMETYPE do retriever
        // devolvia) NÃO casa com nada — era o bug do ponto 1.
        val mp4 = ExportVideoVerification.verify(
            facts(codec = "video/mp4"), 1080, 30,
            androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        assertFalse(mp4.ok)
    }

    @Test
    fun `codec errado FALHA`() {
        val v = ExportVideoVerification.verify(
            facts(codec = "video/avc"), 1080, 30,
            androidx.media3.common.MimeTypes.VIDEO_H265, 12_000_000L,
        )
        assertFalse(v.ok)
        assertTrue(v.detail.contains("codec:"))
    }

    @Test
    fun `resolucao errada FALHA`() {
        val v = ExportVideoVerification.verify(
            facts(w = 1280, h = 720), 1080, 30,
            androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        assertFalse(v.ok)
        assertTrue(v.detail.contains("res:"))
    }

    @Test
    fun `fps fora de +-1 e AVISO - nunca descarta`() {
        val v = ExportVideoVerification.verify(
            facts(fps = 48f), 1080, 60,
            androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        // Reproduzível: ok=true com o aviso registado.
        assertTrue(v.detail, v.ok)
        assertTrue(v.warnings.any { it.contains("fps:") })
        assertTrue(v.detail.contains("WARN"))
    }

    @Test
    fun `fps 59_94 vs 60 passa sem aviso`() {
        val v = ExportVideoVerification.verify(
            facts(fps = 59.94f), 1080, 60,
            androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        assertTrue(v.ok)
        assertTrue(v.warnings.isEmpty())
    }

    @Test
    fun `bitrate fora de +-25 e AVISO - nunca descarta`() {
        val v = ExportVideoVerification.verify(
            facts(bitrate = 20_000_000L), 1080, 30,
            androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        assertTrue(v.detail, v.ok)
        assertTrue(v.warnings.any { it.contains("bitrate:") })
    }

    @Test
    fun `bitrate desconhecido - sem aviso cego`() {
        // Bitrate ausente E tamanho/duração desconhecidos: nada a medir —
        // nenhum aviso, nenhum falhanço.
        val v = ExportVideoVerification.verify(
            facts(bitrate = -1L, size = 0L, dur = 0L), 1080, 30,
            androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        assertTrue(v.ok)
        assertTrue(v.warnings.isEmpty())
    }

    @Test
    fun `fps desconhecido - sem aviso`() {
        val v = ExportVideoVerification.verify(
            facts(fps = null), 1080, 30,
            androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        assertTrue(v.ok)
        assertTrue(v.warnings.isEmpty())
    }

    @Test
    fun `codec matching - os nomes de REPORTAGEM do container`() {
        assertTrue(
            ExportVideoVerification.codecMatches(
                androidx.media3.common.MimeTypes.VIDEO_H264, "video/avc",
            ),
        )
        assertTrue(
            ExportVideoVerification.codecMatches(
                androidx.media3.common.MimeTypes.VIDEO_H264, "avc1.640028",
            ),
        )
        assertTrue(
            ExportVideoVerification.codecMatches(
                androidx.media3.common.MimeTypes.VIDEO_H265, "video/hevc",
            ),
        )
        assertTrue(
            ExportVideoVerification.codecMatches(
                androidx.media3.common.MimeTypes.VIDEO_H265, "hvc1.1.6.L93.B0",
            ),
        )
        assertTrue(
            ExportVideoVerification.codecMatches(
                androidx.media3.common.MimeTypes.VIDEO_H265, "HEVC",
            ),
        )
        assertFalse(
            ExportVideoVerification.codecMatches(
                androidx.media3.common.MimeTypes.VIDEO_H264, "hvc1",
            ),
        )
        // O container-level mp4 não casa com H.264 (o bug do ponto 1).
        assertFalse(
            ExportVideoVerification.codecMatches(
                androidx.media3.common.MimeTypes.VIDEO_H264, "video/mp4",
            ),
        )
    }

    @Test
    fun `shortSide com rotacao 90 - w_h trocados`() {
        assertEquals(
            1080,
            ExportVideoVerification.shortSideOf(
                com.onevideog.editor.data.ExportResolutionEnum.P1080, 90, 1080, 1920,
            ),
        )
        assertEquals(
            1080,
            ExportVideoVerification.shortSideOf(
                com.onevideog.editor.data.ExportResolutionEnum.P1080, 0, 1920, 1080,
            ),
        )
    }

    @Test
    fun `bitrate medio honesto por tamanho quando o container omite`() {
        // bitrate=-1: cai para size×8/dur — 100MB×8/10s = 80Mbps → aviso
        // contra 12Mbps pedidos.
        val v = ExportVideoVerification.verify(
            facts(bitrate = -1L), 1080, 30,
            androidx.media3.common.MimeTypes.VIDEO_H264, 12_000_000L,
        )
        assertTrue(v.ok) // aviso, não falha
        assertTrue(v.warnings.any { it.contains("bitrate:") })
    }
}
