package com.onevideog.editor.editor

import com.onevideog.editor.data.ExportResolutionEnum
import com.onevideog.editor.data.OvgProject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * v0.12.3 (RONDA 6, PONTO 1 — «"720p/1080p/2K" passa a significar o LADO
 * MENOR, em todos os aspectos (SOURCE e fixos)»).
 *
 * The bug in one sentence: with the aspect SOURCE the export used
 * `Presentation.createForHeight(target)`, which fixes the HEIGHT and
 * derives the width — a 720×1600 vertical clip came out 486×1080 at
 * "1080p", and [ExportVideoVerification] (short side must be 1080) rejected
 * the very file the app had just encoded. A preset now means the SHORT side
 * of the output frame, for every aspect:
 *
 *  - [sizeFor]: the frame whose short side is exactly [shortSide] px for an
 *    aspect (width / height) — even dimensions (the encoder contract);
 *  - [requestedSize]: the frame a project asks for — fixed aspects keep
 *    [ExportConfig.outputSize]; SOURCE uses the project's content aspect
 *    ([ExpandedOverlays.projectContentAspect]: project ratio, else the first
 *    clip's aspect, else 16:9 — the same order the preview uses);
 *  - [encoderSize]: Media3 1.4.1 always ENCODES landscape (it swaps a
 *    portrait frame and signals the rotation in the output — see
 *    VideoSampleExporter.getSurfaceInfo), so every encoder query runs on
 *    the swapped size;
 *  - [negotiate]: the size the device will REALLY encode, decided before the
 *    Transformer starts. Media3's DefaultEncoderFactory (enableFallback =
 * its default) silently lowers a size the encoder cannot do
 *    (EncoderUtil.getSupportedResolution); the app then verified against the
 *    REQUESTED size and failed. The negotiation picks, among the encoders,
 *    the closest supported size by the SAME rule Media3 applies (smallest
 *    pixel-count gap, first encoder wins ties) — the composition is built at
 *    that size, the verification expects it, and the user is told.
 *
 * Pure — JVM-tested (ExportFrameTest). The Android side (MediaCodecList
 * through Media3's own EncoderUtil) lives in [ExportEncoderProbe].
 */
object ExportFrame {

    /**
     * One encoder's answers for a requested frame — what Media3 1.4.1's
     * DefaultEncoderFactory asks it, in its own order (EncoderSelector):
     * the closest size it can encode ([closest], encoder orientation — null
     * when it cannot encode the request at all), the bitrate gap and
     * whether it accepts the bitrate mode.
     */
    data class EncoderCandidate(
        val name: String,
        /** Null when this encoder cannot encode the requested size at all. */
        val closest: ExportConfig.OutputSize?,
        /** |clamped bitrate − requested bitrate| (0 when the range contains it). */
        val bitrateGap: Long = 0L,
        /** Whether the encoder accepts the requested bitrate mode (VBR/CBR). */
        val bitrateModeOk: Boolean = true,
    )

    /** The result of negotiating a requested frame with the device's encoders. */
    data class Negotiated(
        val requested: ExportConfig.OutputSize,
        /** The frame the device will really encode (display orientation). */
        val actual: ExportConfig.OutputSize,
        /** The encoder Media3 will pick (diagnostics), when known. */
        val encoder: String? = null,
    ) {
        /** True when the device lowered the frame (fewer pixels than asked). */
        val downgraded: Boolean get() = area(actual) < area(requested)

        /** True when the real frame differs from the request at all (also alignment). */
        val changed: Boolean get() = actual != requested

        val requestedShortSide: Int get() = shortSide(requested)
        val actualShortSide: Int get() = shortSide(actual)
    }

    /** Even rounding of a positive dimension — encoders need multiples of 2. */
    fun even(value: Float): Int {
        val v = value.roundToInt().coerceAtLeast(2)
        return if (v % 2 == 0) v else v - 1
    }

    /** The short side of a frame (px). */
    fun shortSide(size: ExportConfig.OutputSize): Int = minOf(size.width, size.height)

    fun area(size: ExportConfig.OutputSize): Long = size.width.toLong() * size.height

    /**
     * The output frame whose SHORT side is [shortSide] px for [aspect]
     * (width / height; ≥ 1 landscape, < 1 portrait, 1 square). Both
     * dimensions are even; a non-finite or non-positive aspect falls back to
     * the square.
     */
    fun sizeFor(shortSide: Int, aspect: Float): ExportConfig.OutputSize {
        val a = if (aspect.isFinite() && aspect > 0f) aspect else 1f
        return if (a >= 1f) {
            ExportConfig.OutputSize(width = even(shortSide * a), height = even(shortSide.toFloat()))
        } else {
            ExportConfig.OutputSize(width = even(shortSide.toFloat()), height = even(shortSide / a))
        }
    }

    /** The frame a project ASKS for at [resolution]: short side = the preset. */
    fun requestedSize(resolution: ExportResolutionEnum, project: OvgProject): ExportConfig.OutputSize =
        sizeFor(resolution.targetHeight, ExpandedOverlays.projectContentAspect(project))

    /**
     * The size the ENCODER sees (Media3 1.4.1 encodes landscape: a portrait
     * frame is swapped and the rotation is signalled in the output file).
     */
    fun encoderSize(size: ExportConfig.OutputSize): ExportConfig.OutputSize =
        if (size.height > size.width) {
            ExportConfig.OutputSize(width = size.height, height = size.width)
        } else {
            size
        }

    /** Back to the display orientation of a frame whose encoder size is [encoderSize]. */
    fun displaySize(encoderSize: ExportConfig.OutputSize, portrait: Boolean): ExportConfig.OutputSize =
        if (portrait) {
            ExportConfig.OutputSize(width = encoderSize.height, height = encoderSize.width)
        } else {
            encoderSize
        }

    /**
     * v0.12.3 (PONTO 1 — «se o encoder não suportar o tamanho, baixar com
     * aviso claro, sem falhar»): the frame the device will really encode.
     *
     * Mirrors DefaultEncoderFactory.findEncoderWithClosestSupportedFormat
     * (enableFallback — its default), step by step, so the size decided here
     * is the one the Transformer then uses:
     *
     *  1. RESOLUTION — every candidate reports the closest size IT supports
     *     for the requested frame (encoder orientation — [encoderSize]);
     *     the smallest pixel-count gap wins and ties survive;
     *  2. BITRATE — the smallest [EncoderCandidate.bitrateGap] wins, ties survive;
     *  3. BITRATE MODE — the first survivor that accepts the mode.
     *
     * A candidate with no supported size is dropped at step 1. Null when no
     * encoder survives — the caller then keeps the request and lets the
     * Transformer report the real cause.
     */
    fun negotiate(
        requested: ExportConfig.OutputSize,
        candidates: List<EncoderCandidate>,
    ): Negotiated? {
        val enc = encoderSize(requested)
        var minResGap = Long.MAX_VALUE
        val afterResolution = ArrayList<EncoderCandidate>()
        for (candidate in candidates) {
            val closest = candidate.closest ?: continue
            val gap = abs(area(enc) - area(closest))
            if (gap < minResGap) {
                minResGap = gap
                afterResolution.clear()
                afterResolution += candidate
            } else if (gap == minResGap) {
                afterResolution += candidate
            }
        }
        if (afterResolution.isEmpty()) return null
        val minBitrateGap = afterResolution.minOf { it.bitrateGap }
        val afterBitrate = afterResolution.filter { it.bitrateGap == minBitrateGap }
        val pick = afterBitrate.firstOrNull { it.bitrateModeOk } ?: return null
        val size = pick.closest ?: return null
        val actual = displaySize(size, portrait = requested.height > requested.width)
        return Negotiated(requested = requested, actual = actual, encoder = pick.name)
    }
}
