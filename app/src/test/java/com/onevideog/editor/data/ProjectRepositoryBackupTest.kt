package com.onevideog.editor.data

import com.onevideog.editor.data.OvgProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * v0.12.1 (RONDA 4, PONTO 6 — «nunca perder trabalho») — the persistence
 * safety net, driven on the JVM with REAL files (the repository takes a
 * directory, so no Android context is needed):
 *
 *  1. every save keeps the PREVIOUS generation as `project.bak`;
 *  2. a CORRUPTED project.json loads from the .bak (the project used to
 *     silently vanish from the home list);
 *  3. both generations corrupt → null (the explicit failure, not a crash);
 *  4. a corrupted project still appears in `list()` (via the backup).
 */
class ProjectRepositoryBackupTest {

    private fun repo(): Pair<ProjectRepository, File> {
        val dir = Files.createTempDirectory("ovg-repo").toFile()
        return ProjectRepository(dir) to dir
    }

    private fun project(id: String, name: String, marker: Int = 0) = OvgProject(
        id = id,
        name = name,
        createdAtEpochMs = marker * 1_000L,
        updatedAtEpochMs = marker * 1_000L,
    )

    @Test
    fun `every save keeps the PREVIOUS generation as project-backup`() {
        val (repo, _) = repo()
        val p = project("p1", "first")
        repo.save(p)                                  // generation 1
        repo.save(p.copy(name = "second"))           // generation 2
        // The CURRENT file is generation 2…
        assertEquals("second", repo.load("p1")?.name)
        // …and the .bak holds generation 1 (the version BEFORE the save).
        val bak = File(repoDir(repo, "p1"), "project.bak")
        assertTrue("project.bak must exist", bak.isFile)
        val recoveredFromBak = projectJson.decodeFromString<OvgProject>(bak.readText())
        assertEquals("first", recoveredFromBak.name)
    }

    @Test
    fun `the backup lags exactly one generation behind`() {
        val (repo, _) = repo()
        val p = project("p1", "g1")
        repo.save(p)
        repo.save(p.copy(name = "g2"))
        repo.save(p.copy(name = "g3"))
        assertEquals("g3", repo.load("p1")?.name)
        val bak = projectJson.decodeFromString<OvgProject>(
            File(repoDir(repo, "p1"), "project.bak").readText(),
        )
        // The .bak is g2 — the generation before the CURRENT file (g3).
        assertEquals("g2", bak.name)
    }

    @Test
    fun `a CORRUPTED project-json loads from the backup`() {
        val (repo, _) = repo()
        val p = project("p1", "good-generation")
        repo.save(p)
        repo.save(p.copy(name = "risky-generation"))   // .bak = good
        // Corrupt the primary file (a torn write / disk corruption).
        File(repoDir(repo, "p1"), "project.json").writeText("{ this is not json")
        // The load falls back to the .bak — the project is NOT lost.
        val loaded = repo.load("p1")
        assertNotNull("the corrupted primary must load from the backup", loaded)
        assertEquals("good-generation", loaded!!.name)
    }

    @Test
    fun `both generations corrupt gives null — no crash`() {
        val (repo, _) = repo()
        val p = project("p1", "any")
        repo.save(p)
        val dir = repoDir(repo, "p1")
        File(dir, "project.json").writeText("not json")
        File(dir, "project.bak").writeText("also not json")
        assertNull(repo.load("p1"))
    }

    @Test
    fun `a corrupted project still appears in list via the backup`() {
        val (repo, _) = repo()
        // Two saves so the .bak holds a full generation (the first save
        // has no previous version to keep).
        repo.save(project("p1", "visible"))
        repo.save(project("p1", "second-generation"))
        File(repoDir(repo, "p1"), "project.json").writeText("<corrupt/>")
        // list() loads through the same .bak fallback — the project no
        // longer vanishes from the home screen.
        assertEquals(1, repo.list().size)
        assertEquals("visible", repo.list().first().name)
    }

    @Test
    fun `delete removes everything including the backup`() {
        val (repo, _) = repo()
        repo.save(project("p1", "x"))
        repo.save(project("p1", "y"))
        val dir = repoDir(repo, "p1")
        assertTrue(File(dir, "project.bak").isFile)
        repo.delete("p1")
        assertTrue(!dir.exists())
        assertNull(repo.load("p1"))
    }

    @Test
    fun `create writes generation 1 with no backup yet`() {
        val (repo, _) = repo()
        val created = repo.create("new", nowEpochMs = 42L)
        assertEquals("new", repo.load(created.id)?.name)
        assertTrue(!File(repoDir(repo, created.id), "project.bak").isFile)
    }

    @Test
    fun `a missing project is null`() {
        val (repo, _) = repo()
        assertNull(repo.load("nope"))
    }

    // ---------------------------------------------------------------- helpers

    /** The repository's on-disk directory for [id] (white-box helper). */
    private fun repoDir(repo: ProjectRepository, id: String): File {
        val field = ProjectRepository::class.java.getDeclaredField("projectsDir")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val dir = field.get(repo) as File
        return File(dir, id)
    }
}
