package com.onevideog.editor.editor

import android.media.MediaCodecInfo
import android.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.EncoderSelector
import androidx.media3.transformer.EncoderUtil
import com.onevideog.editor.editor.ExportConfig.OutputSize
import kotlin.math.abs

/**
 * v0.12.3 (RONDA 6, PONTO 1 — «se o encoder não suportar o tamanho, baixar
 * com aviso claro, sem falhar»): the Android side of the size negotiation.
 *
 * Asks the device's encoders EXACTLY what Media3 1.4.1's
 * DefaultEncoderFactory asks them (the same public utilities, the same
 * encoder order), and hands the answers to the pure
 * [ExportFrame.negotiate]:
 *
 *  - `EncoderSelector.DEFAULT.selectEncoderInfos(mime)` — Media3's order;
 *  - `EncoderUtil.getSupportedResolution(encoder, mime, w, h)` — the closest
 *    size the encoder can do (the very call DefaultEncoderFactory makes);
 *  - `EncoderUtil.getSupportedBitrateRange(...)` — the bitrate clamp;
 *  - `EncoderUtil.isBitrateModeSupported(...)` — VBR/CBR.
 *
 * Every query is guarded: vendor blobs have thrown here. When the device
 * cannot answer at all the result is null and the export keeps the
 * requested size (the Transformer then reports the real cause).
 *
 * Android-only by nature — the decisions are pure and JVM-tested
 * (ExportFrameTest); this class is covered by a source contract.
 */
@UnstableApi
object ExportEncoderProbe {

    /** Media3's bitrate-mode constants (EncoderCapabilities values). */
    const val BITRATE_MODE_VBR = 1
    const val BITRATE_MODE_CBR = 2

    /**
     * One [ExportFrame.EncoderCandidate] per encoder Media3 would consider
     * for [mime], in Media3's own order. Null when the encoder list itself
     * cannot be read.
     */
    fun candidates(
        mime: String,
        bitrateBps: Int,
        bitrateMode: Int,
        requested: OutputSize,
    ): List<ExportFrame.EncoderCandidate>? = runCatching {
        val encoderSize = ExportFrame.encoderSize(requested)
        EncoderSelector.DEFAULT.selectEncoderInfos(mime).map { info ->
            candidate(info, mime, bitrateBps, bitrateMode, encoderSize)
        }
    }.getOrNull()

    private fun candidate(
        info: MediaCodecInfo,
        mime: String,
        bitrateBps: Int,
        bitrateMode: Int,
        encoderSize: OutputSize,
    ): ExportFrame.EncoderCandidate {
        val closest: Size? = runCatching {
            EncoderUtil.getSupportedResolution(info, mime, encoderSize.width, encoderSize.height)
        }.getOrNull()
        val bitrateGap = runCatching {
            val clamped = EncoderUtil.getSupportedBitrateRange(info, mime).clamp(bitrateBps)
            abs(clamped.toLong() - bitrateBps)
        }.getOrDefault(Long.MAX_VALUE)
        val modeOk = runCatching {
            EncoderUtil.isBitrateModeSupported(info, mime, bitrateMode)
        }.getOrDefault(false)
        return ExportFrame.EncoderCandidate(
            name = info.name,
            closest = closest?.let { OutputSize(width = it.width, height = it.height) },
            bitrateGap = bitrateGap,
            bitrateModeOk = modeOk,
        )
    }
}
