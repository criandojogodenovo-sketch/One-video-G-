package com.onevideog.editor.data

import android.content.Context
import android.graphics.Bitmap
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID

/**
 * Local project persistence.
 *
 * Layout:
 *   files/projects/<projectId>/project.json   — serialized OvgProject
 *   files/projects/<projectId>/project.bak    — the PREVIOUS generation
 *                                              (v0.12.1, RONDA 4 PONTO 6)
 *   files/projects/<projectId>/thumb.jpg      — home screen thumbnail
 *   files/projects/<projectId>/thumbs/<clipId>_<i>.jpg — timeline thumbnails
 *
 * All methods perform blocking IO; callers must use a background dispatcher.
 * Writes are atomic (temp file + rename) so a crash can never leave a
 * half-written project file behind.
 *
 * v0.12.1 (RONDA 4, PONTO 6 — «nunca perder trabalho»):
 *  - every save first copies the CURRENT file to `project.bak` — the
 *    previous generation always survives (a save can never be the last
 *    copy of the work);
 *  - [load] of a CORRUPTED project.json falls back to the .bak (the
 *    project used to silently vanish from the list when its file was
 *    corrupt — the fallback keeps the previous generation and logs it);
 *  - the JVM tests (ProjectRepositoryBackupTest) drive both paths with a
 *    real directory, no Android context needed ([ProjectRepository] also
 *    constructs from a directory for that reason).
 */
class ProjectRepository(private val projectsDir: File) {

    constructor(context: Context) : this(File(context.filesDir, "projects"))

    init {
        projectsDir.mkdirs()
    }

    /** Lists all readable projects, newest update first. */
    fun list(): List<OvgProject> =
        projectsDir.listFiles()
            ?.mapNotNull { dir -> runCatching { loadFrom(dir) }.getOrNull() }
            ?.sortedByDescending { it.updatedAtEpochMs }
            ?: emptyList()

    fun create(name: String, nowEpochMs: Long = System.currentTimeMillis()): OvgProject {
        val project = OvgProject(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Project" },
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
        )
        dirFor(project.id).mkdirs()
        save(project)
        return project
    }

    fun load(id: String): OvgProject? = runCatching { loadFrom(dirFor(id)) }.getOrNull()

    fun save(project: OvgProject) {
        val dir = dirFor(project.id)
        dir.mkdirs()
        val target = File(dir, PROJECT_FILE)
        val tmp = File(dir, "$PROJECT_FILE.tmp")
        tmp.writeText(projectJson.encodeToString(project))
        // v0.12.1 (RONDA 4, PONTO 6): KEEP THE PREVIOUS VERSION — before
        // the atomic swap, the CURRENT file becomes the .bak. A crash
        // mid-swap, a later corrupted write or a bug in a future save
        // still leaves one full recoverable generation on disk.
        if (target.isFile) {
            runCatching {
                target.copyTo(File(dir, BACKUP_FILE), overwrite = true)
            }
        }
        if (!tmp.renameTo(target)) {
            target.delete()
            check(tmp.renameTo(target)) { "Could not persist project ${project.id}" }
        }
    }

    fun rename(id: String, name: String): OvgProject? {
        val project = load(id) ?: return null
        val updated = project.copy(name = name, updatedAtEpochMs = System.currentTimeMillis())
        save(updated)
        return updated
    }

    fun delete(id: String) {
        dirFor(id).deleteRecursively()
    }

    /** Saves the home-screen thumbnail (downscaled). */
    fun saveHomeThumbnail(projectId: String, bitmap: Bitmap) {
        val dir = dirFor(projectId)
        dir.mkdirs()
        val out = File(dir, HOME_THUMB_FILE)
        val scaled = if (bitmap.width > 320) {
            val h = bitmap.height * 320 / bitmap.width
            Bitmap.createScaledBitmap(bitmap, 320, h, true)
        } else bitmap
        out.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 80, it) }
    }

    fun homeThumbnailFile(projectId: String): File? {
        val f = File(dirFor(projectId), HOME_THUMB_FILE)
        return if (f.exists() && f.length() > 0) f else null
    }

    fun timelineThumbsDir(projectId: String): File =
        File(dirFor(projectId), "thumbs").apply { mkdirs() }

    private fun dirFor(id: String) = File(projectsDir, id)

    private fun loadFrom(dir: File): OvgProject? {
        val file = File(dir, PROJECT_FILE)
        if (!file.isFile) return null
        val primary = runCatching {
            projectJson.decodeFromString<OvgProject>(file.readText())
        }
        if (primary.isSuccess) return primary.getOrNull()
        // v0.12.1 (RONDA 4, PONTO 6): CORRUPTED project.json — fall back
        // to the .bak (the previous generation) instead of null: the
        // project used to disappear silently from the home list. The
        // recovery is logged so the corruption is visible in diagnostics.
        val backup = File(dir, BACKUP_FILE)
        if (backup.isFile) {
            val recovered = runCatching {
                projectJson.decodeFromString<OvgProject>(backup.readText())
            }
            if (recovered.isSuccess) {
                com.onevideog.editor.diag.DiagnosticsLogger.w(
                    "project", "PROJECT_CORRUPT_RECOVERED", null,
                    "project.json corrupted — recovered the previous generation (.bak)",
                )
                return recovered.getOrNull()
            }
        }
        return null
    }

    companion object {
        private const val PROJECT_FILE = "project.json"
        private const val BACKUP_FILE = "project.bak"
        private const val HOME_THUMB_FILE = "thumb.jpg"
    }
}
