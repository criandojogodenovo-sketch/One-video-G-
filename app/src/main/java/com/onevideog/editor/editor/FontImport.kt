package com.onevideog.editor.editor

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.onevideog.editor.diag.DiagContext
import com.onevideog.editor.diag.DiagnosticsLogger
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * v0.12.2 (RONDA 5, PONTO 8 — «Importar .ttf, .otf e .zip (só extrair fontes,
 * limite de tamanho, caminhos validados), copiando para a app. Ficheiro
 * inválido dá erro sem crash»).
 *
 * [FontImportRules] is the pure rule set (JVM-tested — FontImportRulesTest):
 * magic bytes of TrueType/OpenType, size limits (per font, per zip), entry
 * count limit, ZIP-ENTRY PATH VALIDATION (no `..`, no absolute paths, no
 * backslashes, no drive letters — zip-slip is impossible by construction:
 * the file is always written under the fonts directory under a SANITISED
 * name), only `.ttf`/`.otf` entries are extracted. [FontImporter] is the
 * Android side: reads the SAF Uri, writes the font into
 * `filesDir/fonts/<sanitised name>`, parses it once with the platform
 * (an unreadable file is REJECTED with a message — never a crash).
 */
object FontImportRules {

    /** Maximum size of one font file (bytes). */
    const val MAX_FONT_BYTES: Long = 4L * 1024 * 1024

    /** Maximum size of a zip (bytes). */
    const val MAX_ZIP_BYTES: Long = 20L * 1024 * 1024

    /** Maximum number of font entries accepted in one zip. */
    const val MAX_ZIP_ENTRIES: Int = 50

    /** Maximum length of a stored file name. */
    const val MAX_NAME_LENGTH: Int = 64

    private val fontExtensions = setOf("ttf", "otf")

    /** Why an import was rejected (user-facing message chosen in the UI). */
    enum class Reject { NOT_A_FONT, TOO_BIG, ZIP_EMPTY, ZIP_TOO_MANY, BAD_PATH, CORRUPT }

    /** Result of validating one candidate file. */
    sealed interface Verdict {
        data object Ok : Verdict
        data class Rejected(val reason: Reject) : Verdict
    }

    fun isFontFile(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in fontExtensions

    fun isZipFile(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() == "zip"

    /**
     * The kind of a font file from its first 4 bytes: TrueType (0x00010000
     * or 'true'), OpenType CFF ('OTTO'), a collection ('ttcf') — or null
     * when the bytes are not a font.
     */
    fun sfntKind(head: ByteArray): String? {
        if (head.size < 4) return null
        val magic = String(head, 0, 4, Charsets.ISO_8859_1)
        return when {
            head[0] == 0.toByte() && head[1] == 1.toByte() && head[2] == 0.toByte() && head[3] == 0.toByte() -> "ttf"
            magic == "true" -> "ttf"
            magic == "OTTO" -> "otf"
            magic == "ttcf" -> "ttc"
            else -> null
        }
    }

    /**
     * Validate a font file before it is stored: extension, size, magic bytes.
     */
    fun validateFont(name: String, sizeBytes: Long, head: ByteArray): Verdict {
        if (!isFontFile(name)) return Verdict.Rejected(Reject.NOT_A_FONT)
        if (sizeBytes > MAX_FONT_BYTES) return Verdict.Rejected(Reject.TOO_BIG)
        if (sfntKind(head) == null) return Verdict.Rejected(Reject.CORRUPT)
        return Verdict.Ok
    }

    fun validateZipSize(sizeBytes: Long): Verdict =
        if (sizeBytes > MAX_ZIP_BYTES) Verdict.Rejected(Reject.TOO_BIG) else Verdict.Ok

    /**
     * A zip entry path may only be a relative path with normal segments:
     * no `..` segment, no leading `/`, no backslash, no `C:` drive prefix,
     * no empty. (The file is written under a sanitised BASE NAME anyway —
     * this is the belt to that braces.)
     */
    fun isSafeEntryPath(path: String): Boolean {
        if (path.isBlank() || path.startsWith("/") || path.startsWith("\\") || path.contains("\\")) return false
        if (Regex("^[A-Za-z]:").containsMatchIn(path)) return false
        val segments = path.split('/')
        return segments.none { it == ".." || it.isEmpty() && path.contains("//") }
    }

    /**
     * A safe file name to store under: the BASE NAME only (every path
     * separator dropped), spaces kept, every character outside
     * letters/digits/space/`-`/`_`/`.` replaced by `_`, no leading dot, at
     * most [MAX_NAME_LENGTH] characters before the extension.
     */
    fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        val ext = if (dot > 0) base.substring(dot) else ""
        val cleaned = stem.replace(Regex("[^A-Za-z0-9 _.-]"), "_")
            .replace(Regex("^[. ]+"), "")
            .take(MAX_NAME_LENGTH)
            .ifBlank { "font" }
        return cleaned + ext.lowercase()
    }

    /** Whether a mime type / display name pair looks like something we accept. */
    fun looksImportable(displayName: String?, mime: String?): Boolean {
        if (displayName != null && (isFontFile(displayName) || isZipFile(displayName))) return true
        if (mime == null) return false
        val m = mime.lowercase()
        return m.startsWith("font/") || m == "application/font-sfnt" ||
            m == "application/x-font-ttf" || m == "application/x-font-otf" ||
            m.contains("zip") || m == "application/octet-stream"
    }
}

/** The outcome of one import: what was stored and what was refused (with why). */
data class FontImportResult(
    val imported: List<String>,
    val rejected: List<Pair<String, FontImportRules.Reject>>,
) {
    val ok: Boolean get() = imported.isNotEmpty()
    val allRejected: Boolean get() = imported.isEmpty() && rejected.isNotEmpty()
}

/** Reads a document (SAF Uri) and copies its fonts into the app — no crash path. */
class FontImporter(private val context: Context) {

    fun fontsDir(): File = File(context.filesDir, "fonts").apply { mkdirs() }

    /**
     * Import a document: a font file or a zip of fonts. Every failure is a
     * [FontImportRules.Reject] in the result — never an exception.
     */
    fun importFromUri(uri: Uri, displayName: String?): FontImportResult {
        val t0 = SystemClock.elapsedRealtime()
        val dir = fontsDir()
        val imported = mutableListOf<String>()
        val rejected = mutableListOf<Pair<String, FontImportRules.Reject>>()
        val name = displayName ?: uri.lastPathSegment ?: "font"
        val resolver = context.contentResolver
        val size = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)

        runCatching {
            resolver.openInputStream(uri)?.use { input ->
                if (FontImportRules.isZipFile(name)) {
                    if (FontImportRules.validateZipSize(size) is FontImportRules.Verdict.Rejected) {
                        rejected += name to FontImportRules.Reject.TOO_BIG
                        return@use
                    }
                    importZip(input, dir, imported, rejected)
                } else {
                    importOne(input, name, dir, imported, rejected, declaredSize = size)
                }
            } ?: rejected.add(name to FontImportRules.Reject.CORRUPT)
        }.onFailure {
            DiagnosticsLogger.w(
                "text", "FONT_IMPORT", DiagContext.currentOpId(),
                "font import failed to read the document", throwable = it,
            )
            rejected += name to FontImportRules.Reject.CORRUPT
        }
        DiagnosticsLogger.i(
            "text", "FONT_IMPORT", DiagContext.currentOpId(),
            if (imported.isNotEmpty()) "font imported" else "font import rejected",
            meta = listOf(
                "imported" to imported.size.toString(),
                "rejected" to rejected.size.toString(),
                "ms" to (SystemClock.elapsedRealtime() - t0).toString(),
            ),
        )
        return FontImportResult(imported, rejected)
    }

    private fun importOne(
        input: InputStream,
        rawName: String,
        dir: File,
        imported: MutableList<String>,
        rejected: MutableList<Pair<String, FontImportRules.Reject>>,
        declaredSize: Long,
    ) {
        val target = File(dir, uniqueName(dir, FontImportRules.sanitizeFileName(rawName)))
        // Copy with a hard cap: a file bigger than the limit is cut and rejected.
        val head = ByteArray(4)
        var total = 0L
        var tooBig = false
        target.outputStream().use { out ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (total < 4) {
                    val copy = minOf(n, 4 - total.toInt())
                    System.arraycopy(buffer, 0, head, total.toInt(), copy)
                }
                total += n
                if (total > FontImportRules.MAX_FONT_BYTES) {
                    tooBig = true
                    break
                }
                out.write(buffer, 0, n)
            }
        }
        if (declaredSize > FontImportRules.MAX_FONT_BYTES) tooBig = true
        val verdict = when {
            tooBig -> FontImportRules.Verdict.Rejected(FontImportRules.Reject.TOO_BIG)
            else -> FontImportRules.validateFont(target.name, total, head)
        }
        if (verdict is FontImportRules.Verdict.Rejected) {
            target.delete()
            rejected += rawName to verdict.reason
            return
        }
        // The platform must be able to parse it (a corrupt table is not a font).
        val parsed = runCatching { android.graphics.Typeface.createFromFile(target) }
        if (parsed.isFailure || parsed.getOrNull() == null) {
            target.delete()
            rejected += rawName to FontImportRules.Reject.CORRUPT
        } else {
            imported += target.name
        }
    }

    private fun importZip(
        input: InputStream,
        dir: File,
        imported: MutableList<String>,
        rejected: MutableList<Pair<String, FontImportRules.Reject>>,
    ) {
        var entries = 0
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val path = entry.name
                try {
                    if (!FontImportRules.isSafeEntryPath(path)) {
                        rejected += path to FontImportRules.Reject.BAD_PATH
                        continue
                    }
                    val base = path.substringAfterLast('/')
                    if (!FontImportRules.isFontFile(base)) continue   // only fonts are extracted
                    if (++entries > FontImportRules.MAX_ZIP_ENTRIES) {
                        rejected += base to FontImportRules.Reject.ZIP_TOO_MANY
                        break
                    }
                    // Each entry is bounded by the per-font cap; the whole
                    // zip by MAX_ZIP_BYTES.
                    val before = imported.size
                    importOne(BoundedStream(zip, FontImportRules.MAX_FONT_BYTES), base, dir, imported, rejected, declaredSize = -1L)
                    if (imported.size == before) continue
                } finally {
                    zip.closeEntry()
                }
            }
        }
        if (entries == 0) rejected += "zip" to FontImportRules.Reject.ZIP_EMPTY
    }

    /** An existing name gets a numeric suffix — never overwrites another font. */
    private fun uniqueName(dir: File, name: String): String {
        var candidate = name
        var i = 2
        val stem = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        while (File(dir, candidate).exists()) {
            candidate = if (ext.isEmpty()) "${stem}_$i" else "${stem}_$i.$ext"
            i++
        }
        return candidate
    }

    /** Deletes an imported font file; its id resolves as MISSING afterwards. */
    fun delete(fileName: String): Boolean {
        val safe = FontImportRules.sanitizeFileName(fileName)
        val deleted = File(fontsDir(), safe).delete()
        return deleted
    }

    /** Reads at most [limit] bytes, then reports EOF (the per-entry cap). */
    private class BoundedStream(private val inner: InputStream, private val limit: Long) : InputStream() {
        private var read = 0L
        override fun read(): Int {
            if (read >= limit) return -1
            val b = inner.read()
            if (b >= 0) read++
            return b
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (read >= limit) return -1
            val n = inner.read(b, off, minOf(len.toLong(), limit - read).toInt())
            if (n > 0) read += n
            return n
        }
    }
}
