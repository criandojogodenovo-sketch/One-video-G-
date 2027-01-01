package com.onevideog.editor.editor

/**
 * v0.12.0 (ronda de INTERFACE — «EXPORTAR»): the pure video-encoding model
 * of the export screen. Everything the screen offers, decided here, fully
 * JVM-testable:
 *
 *  - [ExportResolution]: 720p / 1080p / 2K (the enum grows a P1440 entry);
 *  - [ExportFps]: 24 / 30 / 60;
 *  - [ExportBitrate]: 8 / 12 / 20 Mbps (the preset chips);
 *  - [ExportBitrateMode]: VBR / CBR;
 *  - [ExportCodec]: H.264 / H.265 (mime types included);
 *  - [estimatedBytes]: the «TAMANHO ESTIMADO ≈ N MB» of the mockup;
 *  - [EncoderSupport]: which entries a DEVICE can actually encode — from
 *    MediaCodecList's declarations, injected as pure booleans here (the
 *    Android query lives in the UI layer; the DECISIONS and the fallbacks
 *    are pure and tested).
 */
object ExportVideoOptions {

    /** Output resolutions (short-side heights). 2K = 1440. */
    enum class Resolution(val height: Int, val label: String) {
        P720(720, "720p"),
        P1080(1080, "1080p"),
        P1440(1440, "2K"),
    }

    /** Output frame rate (fps). */
    enum class Fps(val fps: Int, val label: String) {
        FPS24(24, "24"),
        FPS30(30, "30"),
        FPS60(60, "60"),
    }

    /** Video bitrate presets (bits per second). */
    enum class Bitrate(val bps: Int, val label: String) {
        B8(8_000_000, "8 Mbps"),
        B12(12_000_000, "12 Mbps"),
        B20(20_000_000, "20 Mbps"),
    }

    /** Bitrate mode — VBR (smaller file) or CBR (constant rate). */
    enum class BitrateMode(val label: String) {
        VBR("VBR"),
        CBR("CBR"),
    }

    /** Video codec. The mime is what setVideoMimeType takes. */
    enum class Codec(val mime: String, val label: String) {
        H264(androidx.media3.common.MimeTypes.VIDEO_H264, "H.264"),
        H265(androidx.media3.common.MimeTypes.VIDEO_H265, "H.265"),
    }

    /**
     * The estimated output size (bytes): bitrate × duration × 1.15 (the
     * same +15% audio/muxer overhead the legacy estimate uses; CBR adds
     * nothing, VBR shaves ~10% — the mockup's «VBR: ficheiro menor»).
     */
    fun estimatedBytes(
        bitrate: Bitrate,
        mode: BitrateMode,
        durationMs: Long,
    ): Long {
        val vbrFactor = if (mode == BitrateMode.VBR) 0.9f else 1f
        val bitsPerSecond = bitrate.bps * 1.15f * vbrFactor
        return (bitsPerSecond * (durationMs.coerceAtLeast(0)) / 1000.0 / 8.0).toLong()
    }

    /**
     * Formats the estimate as the mockup's «≈ 320 MB»: MB when ≥ 1 MB,
     * KB below. Pure formatting — the UI prints it verbatim.
     */
    fun formatEstimatedSize(bytes: Long): String {
        if (bytes < 0) return "—"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            "≈ " + (if (mb >= 100.0) mb.toInt().toString() else "%.1f".format(mb)) + " MB"
        } else {
            "≈ " + (bytes / 1024L) + " KB"
        }
    }

    /**
     * The device's encoder capabilities, as PURE booleans (the Android
     * MediaCodecList query is injected by the UI layer; see
     * [deviceSupport] for the mapping). Defaults: everything supported —
     * the legacy single-path behaviour when the query is unavailable.
     */
    data class EncoderSupport(
        val h264: Boolean = true,
        val h265: Boolean = true,
        val can2K: Boolean = true,
        val can60fps: Boolean = true,
    ) {
        fun codecs(): List<Codec> = buildList {
            if (h264) add(Codec.H264)
            if (h265) add(Codec.H265)
        }.ifEmpty { listOf(Codec.H264) }

        fun resolutions(): List<Resolution> =
            if (can2K) Resolution.entries
            else listOf(Resolution.P720, Resolution.P1080)

        fun fps(): List<Fps> =
            if (can60fps) Fps.entries
            else listOf(Fps.FPS24, Fps.FPS30)
    }

    /** The supported-codec list gate: H.264 whenever encodable at all. */
    fun deviceSupport(
        h264Encodable: Boolean,
        h265Encodable: Boolean,
        maxSupportedHeight: Int?,
        maxSupportedFps: Int?,
    ): EncoderSupport {
        val can2K = maxSupportedHeight?.let { it >= Resolution.P1440.height } ?: true
        val can60 = maxSupportedFps?.let { it >= Fps.FPS60.fps } ?: true
        return EncoderSupport(
            h264 = h264Encodable,
            h265 = h265Encodable && h264Encodable, // H.264 é o fallback: sem
            // ele o H.265 fica sozinho só se o 264 NÃO for encodável — o
            // contrário nunca esconde o 264 (o 265 pode faltar, o 264 não).
            can2K = can2K,
            can60fps = can60,
        )
    }
}

/** The 2K label resource id exists per-locale (res_2k). */
val ExportVideoOptions.Resolution.labelResId: Int
    get() = when (this) {
        ExportVideoOptions.Resolution.P720 -> com.onevideog.editor.R.string.res_720
        ExportVideoOptions.Resolution.P1080 -> com.onevideog.editor.R.string.res_1080
        ExportVideoOptions.Resolution.P1440 -> com.onevideog.editor.R.string.res_2k
    }
