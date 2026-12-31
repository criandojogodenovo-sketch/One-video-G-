package com.onevideog.editor.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.onevideog.editor.data.Clip
import com.onevideog.editor.diag.DiagContext
import com.onevideog.editor.diag.DiagSanitizer
import com.onevideog.editor.diag.DiagnosticsLogger
import com.onevideog.editor.diag.ImageImportStages
import java.io.File

/**
 * Media import pipeline built on the Storage Access Framework.
 *
 * - No broad storage permissions: the user picks files with the document
 *   picker and read permission is persisted per document.
 * - Metadata probing and thumbnails use MediaMetadataRetriever, which streams
 *   from the file — long videos are never loaded into RAM.
 */
class MediaImporter(private val context: Context) {

    class ImportException(val kind: Kind, cause: Throwable? = null) : Exception(kind.name, cause) {
        enum class Kind { UNREADABLE, NO_VIDEO, UNSUPPORTED, IMAGE_UNREADABLE }
    }

    data class VideoMeta(
        val durationMs: Long,
        val width: Int,
        val height: Int,
    )

    data class AudioMeta(val durationMs: Long)

    /**
     * Persists read permission so the document survives process restarts.
     * Returns true when the grant was taken (best-effort — some providers
     * reject persistable grants; the import can still succeed for this
     * session). Never throws.
     */
    fun persistReadPermission(uri: Uri): Boolean = runCatching {
        context.contentResolver.takePersistableUriPermission(
            uri,
            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        true
    }.getOrDefault(false)

    /** True when the document can still be opened (used for missing-media detection). */
    fun isReadable(uri: Uri): Boolean = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    }.getOrDefault(false)

    /** Probed image metadata (bounds only — pixels are never loaded here). */
    data class ImageMeta(
        val mimeType: String?,
        val boundsWidth: Int,
        val boundsHeight: Int,
        val sizeBytes: Long,
    )

    /**
     * Probes an image document WITHOUT decoding pixels: scheme/authority,
     * MIME type, byte size and bitmap bounds. Throws [ImportException] with
     * a UI-mappable kind. Used by the image-import instrumentation to
     * attribute failures to the exact stage (spec section 3 B–E).
     */
    fun probeImage(uri: Uri): ImageMeta {
        DiagnosticsLogger.i(
            SUBSYSTEM, ImageImportStages.URI_META, DiagContext.currentOpId(),
            "image document ${DiagSanitizer.sanitizeUri(uri.toString())}",
        )
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val size = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
        }.getOrDefault(-1L)
        DiagnosticsLogger.i(
            SUBSYSTEM, ImageImportStages.ACCESS, DiagContext.currentOpId(),
            "image document opened",
            meta = listOf("mime" to (mime ?: "?"), "sizeBytes" to size.toString()),
        )
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        var streamOpened = false
        runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                // NOTE: with inJustDecodeBounds=true decodeStream returns
                // null by design; only the outWidth/outHeight are meaningful.
                streamOpened = true
                BitmapFactory.decodeStream(it, null, bounds)
            }
        }
        if (!streamOpened) {
            throw ImportException(ImportException.Kind.UNREADABLE)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw ImportException(ImportException.Kind.UNSUPPORTED)
        }
        return ImageMeta(mime, bounds.outWidth, bounds.outHeight, size)
    }

    /** Probes a video document. Throws [ImportException] with a UI-mappable kind. */
    fun probeVideo(uri: Uri): VideoMeta {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if (durationMs <= 0) throw ImportException(ImportException.Kind.UNSUPPORTED)
            val frame = runCatching {
                retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }.getOrNull()
            if (frame == null && width <= 0) {
                throw ImportException(ImportException.Kind.NO_VIDEO)
            }
            val (w, h) = if (rotation == 90 || rotation == 270) height to width else width to height
            return VideoMeta(durationMs, w.coerceAtLeast(0), h.coerceAtLeast(0))
        } catch (e: ImportException) {
            throw e
        } catch (e: Exception) {
            throw ImportException(ImportException.Kind.UNREADABLE, e)
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Probes an audio document (music import). Crash-hardened: every
     * failure — unreadable document, retriever runtime failure, unknown
     * duration — maps to an [ImportException] the UI can localize. Diagnostics
     * are sanitized (kind + exception class only; never file names or URIs).
     */
    fun probeAudio(uri: Uri): AudioMeta {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            if (durationMs <= 0) {
                // Metadata present but unusable (e.g. a document with an audio
                // extension that contains no decodable media).
                throw ImportException(ImportException.Kind.UNSUPPORTED)
            }
            return AudioMeta(durationMs)
        } catch (e: ImportException) {
            Log.w(DIAG_TAG, "audio probe unsupported (no decodable media)")
            throw e
        } catch (t: Throwable) {
            // Includes RuntimeException from setDataSource and any OEM
            // retriever quirk — surfaced as a localized error, never a crash.
            Log.w(DIAG_TAG, "audio probe failed: ${t.javaClass.simpleName}")
            throw ImportException(ImportException.Kind.UNREADABLE, t)
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Builds a [Clip] from a picked video and writes its POSTER frame (cell
     * 0) synchronously. v0.10.1 (PARTE 3): the FULL strip (one cell per 2 s
     * of the OUTPUT timeline, up to [MAX_THUMBS_PER_CLIP]) is generated IN
     * THE BACKGROUND by the ViewModel's regeneration path immediately after
     * the import returns — the import itself is no longer held hostage by a
     * long clip's frame decoding ("sem atrasar a importação").
     */
    fun createClip(
        uri: Uri,
        displayName: String,
        projectId: String,
        thumbsDir: File,
    ): Clip {
        val meta = probeVideo(uri)
        val clip = Clip(
            id = TimelineLogic.newId(),
            uri = uri.toString(),
            displayName = displayName,
            sourceDurationMs = meta.durationMs,
            width = meta.width,
            height = meta.height,
            trimStartMs = 0,
            trimEndMs = meta.durationMs,
        )
        generateThumbnails(clip, thumbsDir, onlyPoster = true)
        return clip
    }

    /**
     * Generates the thumbnail files for [clip], one per OUTPUT-timeline cell
     * (one cell per 2 s of the ruler's time — [ThumbStripMath]), each frame
     * decoded at the cell's ramp-aware SOURCE instant and downscaled to
     * [THUMB_WIDTH] px. Failures are logged (sanitized) but remain
     * best-effort.
     *
     * v0.10.1 (PARTE 3): frames are taken with OPTION_CLOSEST — not only
     * keyframes ("não usar só keyframes"): a sync-frame grab can sit far
     * from the cell's instant and the strip must show the frame the RULER
     * indicates. The background generation absorbs the decode cost.
     *
     * v0.10.0 (AUDIT a): the clip's STALE thumbnail files are swept FIRST
     * ([ThumbFiles.sweep]) — after a trim or a split the window is narrower
     * than the one the old files were sampled from, and the timeline must
     * never keep showing pre-split tail frames. The second half of a split
     * has a NEW id (no files at all until the ViewModel regenerates them).
     *
     * [onlyPoster] writes just cell 0 (the import path — fast, one sync
     * frame); the full strip is regenerated in the background right after.
     */
    fun generateThumbnails(
        clip: Clip,
        thumbsDir: File,
        thumbWidth: Int = THUMB_WIDTH,
        onlyPoster: Boolean = false,
    ): Int {
        ThumbFiles.sweep(clip, thumbsDir)
        val count = if (onlyPoster) 1 else ThumbFiles.expectedCount(clip)
        val retriever = MediaMetadataRetriever()
        var written = 0
        try {
            retriever.setDataSource(context, Uri.parse(clip.uri))
            for (i in 0 until count) {
                // v0.10.1 (PARTE 3): cell i shows the frame of the OUTPUT
                // instant the ruler marks at the cell's left edge — trim,
                // speed and ramp aware (pure mapping in ThumbStripMath).
                val localMs = ThumbStripMath.cellSourceMs(clip, i)
                val frame = runCatching {
                    retriever.getFrameAtTime(
                        localMs * 1000,
                        MediaMetadataRetriever.OPTION_CLOSEST,
                    )
                }.getOrNull() ?: continue
                val scaled = downscale(frame, thumbWidth)
                val file = File(thumbsDir, "${clip.id}_$i.jpg")
                file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 70, it) }
                if (scaled !== frame) scaled.recycle()
                frame.recycle()
                written++
            }
        } catch (e: Exception) {
            // Thumbnails are best-effort; the clip itself remains usable —
            // but the failure is now recorded, not silently swallowed.
            DiagnosticsLogger.w(
                SUBSYSTEM, "THUMBNAILS", DiagContext.currentOpId(),
                "thumbnail generation incomplete (written=$written)", e,
            )
        } finally {
            runCatching { retriever.release() }
        }
        return written
    }

    private fun downscale(bitmap: Bitmap, targetWidth: Int): Bitmap {
        if (bitmap.width <= targetWidth) return bitmap
        val h = bitmap.height.toLong() * targetWidth / bitmap.width
        return Bitmap.createScaledBitmap(bitmap, targetWidth, h.toInt().coerceAtLeast(1), true)
    }

    companion object {
        /**
     * v0.10.1 (PARTE 3): the thumbnail-cell cap — the reasonable limit for
     * one clip's strip at 1 cell / 2 s (= a 10-minute clip). Was 8 (the
     * pre-PARTE-3 strip showed at most 8 thumbnails regardless of length).
     */
    const val MAX_THUMBS_PER_CLIP = 300
        const val THUMB_WIDTH = 160
        private const val DIAG_TAG = "OvgMediaImport"
        internal const val SUBSYSTEM = "import"
    }
}

/** Small bounded LruCache for decoded timeline/home thumbnails. */
class ThumbnailCache(maxBytes: Int = 6 * 1024 * 1024) {
    private val cache = object : android.util.LruCache<String, Bitmap>(maxBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(path: String): Bitmap? = cache.get(path)

    fun put(path: String, bitmap: Bitmap) {
        cache.put(path, bitmap)
    }

    /**
     * v0.10.0 (BUG A): regeneration OVERWRITES files in place (same
     * `${id}_i.jpg` paths, new frames), so the decoded bitmaps under those
     * paths are stale. Evicted when the generation revision bumps — the
     * next read decodes the fresh files.
     */
    fun evictAll() {
        cache.evictAll()
    }
}


