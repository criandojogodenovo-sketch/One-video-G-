package com.onevideog.editor.diag

import java.io.File

/**
 * v0.12.2 (RONDA 5, PONTO 10 — «a falha exp-69ada46c (FINALIZE) perdeu-se no
 * log. Guardar o último export falhado FORA DA rotação, mostrar o erro e
 * investigar»).
 *
 * The rotating diagnostic store (DiagLogStore — 1 MB files, a few
 * previous slots) drops the OLDEST lines first; a long export session writes
 * thousands of lines, so by the time the user opens the report the FAILED
 * export's own lines had rotated away — the report only said
 * `state=FAILED stage=FINALIZE` with nothing to investigate.
 *
 * This store keeps the LAST export failure in ONE file that the rotation
 * never touches (filesDir/diagnostics/last-export-failure.txt): the state
 * line (op id, stage, category, detail) plus the export's own log lines
 * captured at the moment of failure (while they are still the newest in
 * the store), capped at [MAX_LINES]. Written atomically (tmp + rename),
 * never throws. Pure java.io — JVM-tested with a temp directory
 * (LastExportFailureTest).
 */
class LastExportFailure(private val file: File) {

    data class Record(
        val opId: String,
        val atEpochMs: Long,
        val stateLine: String,
        val stage: String?,
        val category: String?,
        val detail: String?,
        val logLines: List<String>,
    ) {
        val hasDetail: Boolean get() = !detail.isNullOrBlank() && detail != "-"

        /** One line for the UI: `op · stage · category · detail`. */
        fun summary(): String = buildString {
            append(opId)
            stage?.let { append(" · ").append(it) }
            category?.let { append(" · ").append(it) }
            if (hasDetail) append(" · ").append(detail)
        }
    }

    fun save(record: Record): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(render(record))
        if (!tmp.renameTo(file)) {
            file.writeText(render(record))
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    fun load(): Record? = runCatching {
        if (!file.isFile) null else parse(file.readText())
    }.getOrNull()

    fun clear() {
        runCatching { file.delete() }
    }

    companion object {
        const val MAX_LINES = 200
        private const val HEADER_END = "--- log ---"

        /** The file/report format: key=value header, then the export's lines. */
        fun render(record: Record): String = buildString {
            appendLine("opId=${record.opId}")
            appendLine("atEpochMs=${record.atEpochMs}")
            appendLine("state=${record.stateLine}")
            appendLine("stage=${record.stage ?: "-"}")
            appendLine("category=${record.category ?: "-"}")
            appendLine("detail=${record.detail ?: "-"}")
            appendLine("lines=${record.logLines.size}")
            appendLine(HEADER_END)
            record.logLines.take(MAX_LINES).forEach { appendLine(it) }
        }

        fun parse(text: String): Record? {
            val lines = text.lines()
            val split = lines.indexOfFirst { it == HEADER_END }
            if (split < 0) return null
            val header = lines.take(split)
            fun value(key: String): String? = header.firstOrNull { it.startsWith("$key=") }
                ?.substringAfter('=')?.takeIf { it != "-" && it.isNotEmpty() }
            val opId = value("opId") ?: return null
            return Record(
                opId = opId,
                atEpochMs = value("atEpochMs")?.toLongOrNull() ?: 0L,
                stateLine = value("state") ?: "",
                stage = value("stage"),
                category = value("category"),
                detail = value("detail"),
                logLines = lines.drop(split + 1).filter { it.isNotBlank() },
            )
        }

        /** Extracts `stage=` / `cat=` / `detail=` from the state line the export writes. */
        fun fromStateLine(opId: String, stateLine: String, atEpochMs: Long, logLines: List<String>): Record {
            val fields = parseFields(stateLine)
            fun field(name: String): String? = fields[name]?.takeIf { it != "-" && it.isNotBlank() }
            return Record(
                opId = opId,
                atEpochMs = atEpochMs,
                stateLine = stateLine,
                stage = field("stage"),
                category = field("cat"),
                detail = field("detail"),
                logLines = logLines.take(MAX_LINES),
            )
        }

        /**
         * `k=v k=v …` with values that may contain spaces: a new key starts
         * at a space followed by `name=`. Pure — used for the export's state
         * lines (`state=FAILED stage=FINALIZE cat=COPY_ERROR detail=…`).
         */
        fun parseFields(line: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for (token in line.split(Regex(" (?=[A-Za-z_]+=)"))) {
                val eq = token.indexOf('=')
                if (eq > 0) out[token.substring(0, eq)] = token.substring(eq + 1)
            }
            return out
        }

        /** The state line of a FAILED export starts with this. */
        const val FAILED_PREFIX = "state=FAILED"
    }
}
