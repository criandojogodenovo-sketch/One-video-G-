package com.onevideog.editor.editor

import androidx.media3.common.Player

/**
 * v0.10.1 (PARTE 2) — pure decisions for the preview rebuild lifecycle, all
 * JVM-tested; the composable only wires them.
 *
 * Device evidence (owner, realme RMX3624 / Android 13, 10:22:00 and
 * 10:22:33): several consecutive curves/camera edits left the player wedged
 * in BUFFERING; the rc.2 PREVIEW_REBUILD_READY_GATE waited 2.5 s and then
 * RE-APPLIED the effects on the wedged player anyway. The rc.2 waits with no
 * proven effect (surface gate, first-load latch) are REMOVED in the same
 * change — the root causes were the v0.10.1 PARTE 1 uniform bug and this
 * re-apply-on-wedge behaviour, not timing.
 */
object PreviewRebuildPolicy {

    /**
     * Bounded wait for a BUFFERING player before declaring it wedged. The
     * wait itself is kept (a normal prepare also passes through BUFFERING
     * briefly); what changes is the DECISION after it expires.
     */
    const val BUFFERING_WAIT_MS = 2_500L

    /** What the rebuild effect must do for the observed player state. */
    enum class Action {
        /** Attach the new effect list on the LIVE player (healthy path). */
        APPLY_LIVE,

        /**
         * The player never left BUFFERING — NEVER re-apply effects on it:
         * RECREATE the player and attach the effects BEFORE prepare, at the
         * same video instant.
         */
        RECREATE_PLAYER,
    }

    /**
     * The decision for a rebuild that found the player in [playerState]
     * (after the bounded wait — see [isStillWedged]).
     */
    fun actionFor(playerState: Int): Action =
        if (playerState == Player.STATE_BUFFERING) Action.RECREATE_PLAYER else Action.APPLY_LIVE

    /** True when the bounded wait expired with the player still BUFFERING. */
    fun isStillWedged(playerState: Int): Boolean =
        playerState == Player.STATE_BUFFERING
}

/**
 * v0.10.1 (PARTE 2) — one preview-suspendable GL effect family.
 *
 * granularity rule: one family per SHADER PROGRAM the pipeline can fail on
 * (the names are the app's own classes — the culprit of a
 * VIDEO_FRAME_PROCESSING_FAILED is identified from the exception's stack
 * frames when the device reports one; otherwise the fallback order in
 * [PreviewEffectSuspension] applies).
 */
enum class PreviewEffectFamily {
    BLUR,
    VIGNETTE,
    SHARPEN,
    CURVES,
    COLOR,
    TRANSITION,
    CAMERA,
}

/**
 * v0.10.1 (PARTE 2) — maps a processing exception to the effect family that
 * produced it, from the FULL cause chain's stack frames (app class names are
 * stable and unique). Pure — JVM-tested with synthetic stack frames.
 */
object PreviewEffectFamilies {

    private val frameMarkers: List<Pair<String, PreviewEffectFamily>> = listOf(
        "BlurShaderProgram" to PreviewEffectFamily.BLUR,
        "GaussianBlurEffect" to PreviewEffectFamily.BLUR,
        "VignetteShaderProgram" to PreviewEffectFamily.VIGNETTE,
        "SharpenShaderProgram" to PreviewEffectFamily.SHARPEN,
        "CurvesShaderProgram" to PreviewEffectFamily.CURVES,
        "ColorCurvesEffect" to PreviewEffectFamily.CURVES,
        "ColorAdjustmentEffect" to PreviewEffectFamily.COLOR,
        "TransitionShaderProgram" to PreviewEffectFamily.TRANSITION,
        "TransitionEffect" to PreviewEffectFamily.TRANSITION,
        "CameraTransformEffect" to PreviewEffectFamily.CAMERA,
    )

    /**
     * The family whose program appears in the throwable's cause chain
     * (each cause's stack frames scanned), or null when no marker matches
     * (the caller falls back to the deterministic order).
     */
    fun culpritFromThrowable(throwable: Throwable?): PreviewEffectFamily? {
        var current = throwable
        var hops = 0
        while (current != null && hops < 16) {
            for (frame in current.stackTrace) {
                for ((marker, family) in frameMarkers) {
                    if (frame.className.contains(marker)) return family
                }
            }
            val cause = current.cause
            if (cause === current) break
            current = cause
            hops++
        }
        return null
    }
}

/**
 * v0.10.1 (PARTE 2) — the per-effect preview suspension.
 *
 * Prescription (owner): "Se um efeito falhar, desligar só o preview dele e
 * avisar, sem apagar nada do projecto."
 *
 * The PROJECT keeps every effect (the export list is never built from this
 * object); only the PREVIEW list drops the failing family. A suspension is
 * permanent for the session (a READY pipeline proves the REDUCED list
 * works, not the full one); a MANUAL reload clears it (the user explicitly
 * re-enters the loop — the same re-arm the recovery budget gets).
 *
 * Fallback order (when the culprit cannot be identified): drop the
 * device-evidence poison families first — BLUR was the v0.10.0 crasher
 * (pvw-d3c53b2f/pvw-516f3f89), CURVES/CAMERA the rc.2 reporters — then the
 * rest, keeping timing-critical speed/Presentation to the very end (they
 * are never dropped here; see ClipEffectsFactory.degradedPreviewEffects).
 */
class PreviewEffectSuspension {

    private val suspended = LinkedHashSet<PreviewEffectFamily>()

    /** The families currently suspended from the PREVIEW list. */
    val families: Set<PreviewEffectFamily> get() = suspended

    /**
     * Registers one processing failure and returns the NEW suspension set:
     * the culprit identified from [throwable]'s stack, or the next family
     * of the fallback order when the culprit is unknown.
     */
    fun onProcessingFailure(throwable: Throwable?): Set<PreviewEffectFamily> {
        val culprit = PreviewEffectFamilies.culpritFromThrowable(throwable)
        val addedCulprit = culprit != null && culprit !in suspended
        if (culprit != null && addedCulprit) {
            suspended.add(culprit)
        } else {
            // Unknown culprit, OR the SAME culprit repeating (it is already
            // suspended, so the fault lies elsewhere now) — the deterministic
            // fallback order advances.
            FALLBACK_ORDER.firstOrNull { it !in suspended }?.let { suspended.add(it) }
        }
        return families
    }

    /** A manual reload ("Recarregar pré-visualização") re-arms everything. */
    fun onManualReload() {
        suspended.clear()
    }

    companion object {
        val FALLBACK_ORDER: List<PreviewEffectFamily> = listOf(
            PreviewEffectFamily.BLUR,
            PreviewEffectFamily.CURVES,
            PreviewEffectFamily.VIGNETTE,
            PreviewEffectFamily.SHARPEN,
            PreviewEffectFamily.TRANSITION,
            PreviewEffectFamily.COLOR,
            PreviewEffectFamily.CAMERA,
        )
    }
}
