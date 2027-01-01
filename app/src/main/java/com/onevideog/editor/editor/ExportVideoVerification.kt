package com.onevideog.editor.editor

import androidx.media3.common.MimeTypes
import com.onevideog.editor.data.ExportResolutionEnum

/**
 * v0.12.0 (interface — «validar o ficheiro exportado: resolução, FPS, codec
 * e bitrate real») — the PURE checks of the exported file's own metadata.
 *
 * The retriever gives width/height/rotation/fps(codec name)/bitrate; this
 * object decides whether those facts match what the user asked the export
 * screen for, with the tolerances encoders actually produce:
 *  - resolution: short side == requested (±2 px — encoders keep even dims);
 *  - fps: within ±1 (48 vs requested 60 is a failure; 59.94 vs 60 is not);
 *  - codec: the file's codec name/mime CONTAINS the requested family
 *    (avc1/HEVC report as many strings — substring match on the markers);
 *  - bitrate: the REAL average (size×8/duration, the honest number when
 *    the container omits it) within ±25% of the requested (VBR drifts).
 *
 * Returns (ok, detail) — the detail lands in the diagnostics and the
 * failure path. Pure — JVM-tested by ExportVideoVerificationTest.
 */
object ExportVideoVerification {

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

    fun verifyEncoded(
        requestedWidthHeight: Int,
        requestedHeight: Int,
        requestedFps: Int,
        requestedCodecMime: String,
        realWidth: Int,
        realHeight: Int,
        realRotation: Int,
        realFps: Float?,
        realCodec: String,
        realBitrate: Long,
        durationMs: Long,
        fileSizeBytes: Long,
        /** The requested bitrate (bits/s) for the ±25% check. */
        requestedBitrateBps: Long,
    ): Pair<Boolean, String> {
        val problems = mutableListOf<String>()
        // Resolution: the short side must equal the requested height (±2).
        val resOk = requestedWidthHeight in (requestedHeight - 2)..(requestedHeight + 2)
        if (!resOk) {
            problems += "res: shortSide=$requestedWidthHeight want=$requestedHeight"
        }
        // FPS: ±1 of the requested.
        val fpsOk = realFps == null || kotlin.math.abs(realFps - requestedFps) <= 1f
        if (!fpsOk) {
            problems += "fps: real=${realFps} want=$requestedFps"
        }
        // Codec: the file's codec carries the requested family's markers.
        val familyOk = codecMatches(requestedCodecMime, realCodec)
        if (!familyOk) {
            problems += "codec: real='$realCodec' want=${requestedCodecMime}"
        }
        // Bitrate: the honest average (prefer the container's own bitrate;
        // fall back to size×8/duration) within ±25% of the REQUESTED — the
        // VBR drift tolerance. Unknown (avg<0) → skip, never fail blind.
        val avgBps = if (realBitrate > 0) {
            realBitrate
        } else if (durationMs > 0 && fileSizeBytes > 0) {
            fileSizeBytes * 8L * 1000L / durationMs
        } else {
            -1L
        }
        val requestedBps = requestedBitrateBps
        val bitrateOk = avgBps <= 0L ||
            (requestedBps > 0 && kotlin.math.abs(avgBps - requestedBps) <= requestedBps * 0.25f)
        if (!bitrateOk) {
            problems += "bitrate: real=${avgBps / 1_000_000}Mbps want=${requestedBps / 1_000_000}Mbps"
        }
        val ok = resOk && fpsOk && familyOk && bitrateOk
        val detail = if (ok) {
            "encoded ok: ${realWidth}x${realHeight} rot=$realRotation fps=$realFps " +
                "codec=$realCodec avgBps=$avgBps"
        } else {
            problems.joinToString("; ")
        }
        return ok to detail
    }

    /**
     * The requested mime ↔ the file's codec string: H.264 reports as
     * "avc1"/"AVC"/the mime itself; H.265 as "hvc1"/"hev1"/"HEVC". A
     * substring match on the family markers of the REQUESTED mime.
     */
    fun codecMatches(requestedMime: String, realCodec: String): Boolean {
        val real = realCodec.lowercase()
        return when (requestedMime) {
            MimeTypes.VIDEO_H264 -> real.contains("avc") || real.contains("h264") ||
                real.contains("264")
            MimeTypes.VIDEO_H265 -> real.contains("hevc") || real.contains("hvc") ||
                real.contains("hev") || real.contains("265") || real.contains("h265")
            else -> real.contains(requestedMime.lowercase().substringAfterLast('/'))
        }
    }
}
