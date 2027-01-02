package com.onevideog.editor.editor

import androidx.media3.common.MimeTypes
import com.onevideog.editor.data.ExportResolutionEnum

/**
 * v0.12.0 → PR#34 fix — the exported-file verification, PURE.
 *
 * The PR#34 prescription:
 *  - the CODEC comes from the VIDEO TRACK's own mime (MediaExtractor's
 *    video/avc, video/hevc — NOT the container-level video/mp4 the
 *    retriever's MIMETYPE key returns);
 *  - FPS and BITRATE mismatches are WARNINGS — they never discard a
 *    playable file; only resolution and codec mismatches fail (those mean
 *    the wrong thing was encoded);
 *  - every check reports its fact so the diagnostic line carries the
 *    real measured values.
 *
 * Decision object: [EncodedFacts] in (what the file really is) + what the
 * user asked for → [Verdict] (fail?, warnings, detail). Pure — JVM-tested
 * (ExportVideoVerificationTest) with the values Android really returns
 * (video/avc, video/hevc, "avc1.640028"-style names, frame rates).
 */
object ExportVideoVerification {

    /** What the exported file REALLY contains (measured by the caller). */
    data class EncodedFacts(
        val width: Int,
        val height: Int,
        val rotation: Int,
        /** The video track's own mime (video/avc|video/hevc) or csd name. */
        val trackCodec: String,
        /** Measured frame rate of the track, null when unknown. */
        val trackFps: Float?,
        /** The container's declared bitrate, -1 when absent. */
        val bitrate: Long,
        val durationMs: Long,
        val fileSizeBytes: Long,
    )

    /** The result of verifying the facts against the request. */
    data class Verdict(
        /** False ONLY for resolution/codec mismatches (wrong encoding). */
        val ok: Boolean,
        /** Non-fatal observations (fps/bitrate drift) — surfaced, never fatal. */
        val warnings: List<String>,
        /** The one-line detail for diagnostics. */
        val detail: String,
        /**
         * v0.12.3 (RONDA 6, PONTO 1 — «a mensagem de erro tem de dizer a
         * causa real»): the facts behind a resolution mismatch, for the
         * user-facing message — the file's rotation-aware short side and
         * the expected one. Null when the resolution matched.
         */
        val resolutionMismatch: Pair<Int, Int>? = null,
        /** v0.12.3: the file's codec and the requested one when they differ. Null when they matched. */
        val codecMismatch: Pair<String, String>? = null,
    )

    /** The file's short side, rotation-aware (portrait files swap w/h). */
    fun shortSideOf(
        resolution: ExportResolutionEnum,
        rotation: Int,
        realWidth: Int,
        realHeight: Int,
    ): Int {
        val swapped = rotation == 90 || rotation == 270
        val (w, h) = if (swapped) realHeight to realWidth else realWidth to realHeight
        return minOf(w, h)
    }

    /**
     * The verdict for [facts] against the request (resolution/fps/codec/
     * bitrate). Resolution ±2 (encoder even dims) and the codec family
     * are FATAL; fps beyond ±1 and bitrate beyond ±25% are WARNINGS.
     */
    fun verify(
        facts: EncodedFacts,
        requestedHeight: Int,
        requestedFps: Int,
        requestedCodecMime: String,
        requestedBitrateBps: Long,
    ): Verdict {
        val problems = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        // Resolution: the short side must equal the requested height (±2).
        val shortSide = shortSideOf(
            ExportResolutionEnum.P1080, facts.rotation, facts.width, facts.height,
        )
        // NOTE: shortSideOf above is for the LEGACY call shape; compute the
        // real short side here directly (rotation-aware):
        val swapped = facts.rotation == 90 || facts.rotation == 270
        val (rw, rh) = if (swapped) facts.height to facts.width else facts.width to facts.height
        val realShort = minOf(rw, rh)
        val resOk = realShort in (requestedHeight - 2)..(requestedHeight + 2)
        if (!resOk) {
            problems += "res: shortSide=$realShort want=$requestedHeight"
        }

        // Codec: the video track's mime carries the requested family.
        val codecOk = codecMatches(requestedCodecMime, facts.trackCodec)
        if (!codecOk) {
            problems += "codec: track='${facts.trackCodec}' want=$requestedCodecMime"
        }

        // FPS: ±1 of the requested — a WARNING, never fatal.
        val fps = facts.trackFps
        if (fps != null && kotlin.math.abs(fps - requestedFps) > 1f) {
            warnings += "fps: track=$fps want=$requestedFps"
        }

        // Bitrate: the honest average (prefer the container's own bitrate;
        // fall back to size×8/duration) within ±25% — a WARNING.
        val avgBps = if (facts.bitrate > 0) {
            facts.bitrate
        } else if (facts.durationMs > 0 && facts.fileSizeBytes > 0) {
            facts.fileSizeBytes * 8L * 1000L / facts.durationMs
        } else {
            -1L
        }
        if (avgBps > 0 && requestedBitrateBps > 0 &&
            kotlin.math.abs(avgBps - requestedBitrateBps) > requestedBitrateBps * 0.25
        ) {
            warnings += "bitrate: real=${avgBps / 1_000_000}Mbps want=${requestedBitrateBps / 1_000_000}Mbps"
        }

        val ok = resOk && codecOk
        val detail = buildString {
            append("encoded ")
            append(if (ok) "ok" else "FAIL")
            append(": ${facts.width}x${facts.height} rot=${facts.rotation}")
            append(" track=${facts.trackCodec}")
            append(" fps=${facts.trackFps}")
            append(" avgBps=$avgBps")
            if (warnings.isNotEmpty()) append(" WARN: ${warnings.joinToString("; ")}")
            if (problems.isNotEmpty()) append(" FAIL: ${problems.joinToString("; ")}")
        }
        return Verdict(
            ok = ok,
            warnings = warnings,
            detail = detail,
            resolutionMismatch = if (resOk) null else realShort to requestedHeight,
            codecMismatch = if (codecOk) null else facts.trackCodec to requestedCodecMime,
        )
    }

    /**
     * The requested mime ↔ the video track's codec string: H.264 reports
     * as video/avc, avc1.64…, "AVC"; H.265 as video/hevc, hvc1/hev1, HEVC.
     * A substring match on the requested family's markers.
     */
    fun codecMatches(requestedMime: String, trackCodec: String): Boolean {
        val real = trackCodec.lowercase()
        return when (requestedMime) {
            MimeTypes.VIDEO_H264 -> real.contains("avc") || real.contains("h264") ||
                real.contains("264")
            MimeTypes.VIDEO_H265 -> real.contains("hevc") || real.contains("hvc") ||
                real.contains("hev") || real.contains("265") || real.contains("h265")
            else -> real.contains(requestedMime.lowercase().substringAfterLast('/'))
        }
    }
}
