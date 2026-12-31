package com.onevideog.editor

import com.onevideog.editor.diag.DiagLogStore
import com.onevideog.editor.diag.DiagnosticEvent
import com.onevideog.editor.diag.Severity
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Persistence contract: gate, rotation/size cap, concurrency, clear, tolerance. */
class DiagLogStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun event(i: Int, msg: String = "event $i") = DiagnosticEvent(
        epochMs = 1_000_000L + i,
        severity = Severity.INFO,
        subsystem = "test",
        stage = "STAGE",
        opId = "op-$i",
        message = msg,
    )

    @Test
    fun `disabled store drops events and counts drops`() {
        val store = DiagLogStore(tmp.newFolder())
        store.setEnabled(false)
        assertFalse(store.append(event(1)))
        assertEquals(0, store.eventCount())
        assertEquals(1, store.droppedCount())
    }

    @Test
    fun `enabled store writes incrementally`() {
        val store = DiagLogStore(tmp.newFolder())
        store.setEnabled(true)
        assertTrue(store.append(event(1)))
        assertTrue(store.append(event(2)))
        assertEquals(2, store.eventCount())
        val lines = store.readRecentLines(10)
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("event 1"))
        assertTrue(lines[1].contains("event 2"))
    }

    @Test
    fun `rotation keeps current plus one previous and respects the total cap`() {
        val dir = tmp.newFolder()
        val maxFile = 300L
        val store = DiagLogStore(dir, maxFileBytes = maxFile, keepPrevious = 1)
        store.setEnabled(true)
        repeat(30) { assertTrue(store.append(event(it))) }
        assertTrue(store.hasRotated())
        val total = dir.listFiles()!!.filter { it.name.startsWith("diag") }.sumOf { it.length() }
        // strict cap: (keepPrevious + 1) * maxFileBytes + small per-line slack
        assertTrue("total=$total", total <= (maxFile * 2) + 1024)
        // tail must still expose the most recent events
        val tail = store.readRecentLines(5)
        assertEquals(5, tail.size)
        assertTrue(tail.last().contains("event 29"))
    }

    @Test
    fun `rotated file is deleted when keepPrevious is exhausted`() {
        val dir = tmp.newFolder()
        val store = DiagLogStore(dir, maxFileBytes = 200L, keepPrevious = 1)
        store.setEnabled(true)
        repeat(60) { store.append(event(it)) }
        // only current + 1 previous may exist
        val files = dir.listFiles()!!.filter { it.name.startsWith("diag") }
        assertTrue("files=${files.map { it.name }}", files.size <= 2)
    }

    @Test
    fun `clearAll deletes files and resets counters`() {
        val dir = tmp.newFolder()
        val store = DiagLogStore(dir)
        store.setEnabled(true)
        repeat(10) { store.append(event(it)) }
        store.clearAll()
        assertEquals(0, store.eventCount())
        assertEquals(0, store.approximateTotalBytes())
        assertTrue(store.readRecentLines(10).isEmpty())
        assertFalse(store.hasRotated())
    }

    @Test
    fun `concurrent writers never lose events`() {
        val store = DiagLogStore(tmp.newFolder())
        store.setEnabled(true)
        val threads = 4
        val perThread = 250
        val pool = Executors.newFixedThreadPool(threads)
        val ready = CountDownLatch(threads)
        val done = CountDownLatch(threads)
        repeat(threads) { t ->
            pool.submit {
                ready.countDown()
                ready.await()
                repeat(perThread) { i -> store.append(event(t * perThread + i)) }
                done.countDown()
            }
        }
        assertTrue(done.await(30, TimeUnit.SECONDS))
        pool.shutdown()
        assertEquals((threads * perThread).toLong(), store.eventCount())
        val lines = store.readRecentLines(threads * perThread)
        assertEquals(threads * perThread, lines.size)
    }

    @Test
    fun `readRecentLines returns the bounded tail`() {
        val store = DiagLogStore(tmp.newFolder())
        store.setEnabled(true)
        repeat(50) { store.append(event(it)) }
        val tail = store.readRecentLines(10)
        assertEquals(10, tail.size)
        assertTrue(tail.first().contains("event 40"))
        assertTrue(tail.last().contains("event 49"))
    }

    @Test
    fun `io failure never crashes the caller`() {
        // A FILE where the directory should be -> every write must fail softly.
        val notADir = tmp.newFile("notadir")
        val store = DiagLogStore(notADir)
        store.setEnabled(true)
        assertFalse(store.append(event(1)))
        assertTrue(store.lastAppendFailed())
        assertEquals(0, store.eventCount())
        assertEquals(1, store.droppedCount())
    }

    @Test
    fun `approximate size grows with content`() {
        val store = DiagLogStore(tmp.newFolder())
        store.setEnabled(true)
        assertEquals(0, store.approximateTotalBytes())
        repeat(5) { store.append(event(it)) }
        assertTrue(store.approximateTotalBytes() > 0)
    }

    @Test
    fun `restart recount restores the persisted event count (v0_2_5)`() {
        // Root cause of the device report's events_recorded=0: count was
        // RAM-only while files persisted. A NEW store over the SAME dir must
        // recover the real count from disk.
        val dir = tmp.newFolder()
        val first = DiagLogStore(dir)
        first.setEnabled(true)
        repeat(7) { first.append(event(it)) }
        assertEquals(7, first.eventCount())
        // "Process restart": fresh instance, same directory (settings are
        // restored from prefs in production before any append — mirror that).
        val second = DiagLogStore(dir)
        second.setEnabled(true)
        assertEquals(0, second.eventCount()) // RAM counter starts at 0
        second.recountFromDisk()
        assertEquals(7, second.eventCount())
        // Counting continues from the restored value.
        assertTrue(second.append(event(100)))
        assertEquals(8, second.eventCount())
    }

    @Test
    fun `restart recount reports rotation from persisted files`() {
        val dir = tmp.newFolder()
        val tiny = DiagLogStore(dir, maxFileBytes = 64, keepPrevious = 1)
        tiny.setEnabled(true)
        repeat(30) { tiny.append(event(it, "message-with-some-length-$it")) }
        assertTrue(tiny.hasRotated())
        // Fresh instance: rotation flag is restored by the recount too.
        val second = DiagLogStore(dir, maxFileBytes = 64, keepPrevious = 1)
        assertFalse(second.hasRotated())
        second.recountFromDisk()
        assertTrue(second.hasRotated())
        assertTrue(second.eventCount() > 0)
    }

    @Test
    fun `recount on an empty directory keeps zero`() {
        val store = DiagLogStore(tmp.newFolder())
        store.recountFromDisk()
        assertEquals(0, store.eventCount())
        assertFalse(store.hasRotated())
    }

    // ---- v0.11.1 (BUG 6 — crash-03591337): the last-crash scan ----

    private fun crashEvent(id: String, msg: String) = DiagnosticEvent(
        epochMs = 1_000_000L,
        severity = Severity.ERROR,
        subsystem = "crash",
        stage = "UNCAUGHT",
        opId = id,
        message = msg,
    )

    @Test
    fun `lastCrashLine devolve o crash mais recente`() {
        val store = DiagLogStore(tmp.newFolder())
        store.setEnabled(true)
        store.append(event(1))
        store.append(crashEvent("crash-03591337", "uncaught exception on thread=main"))
        store.append(event(2))
        store.append(crashEvent("crash-04448822", "uncaught exception on thread=DefaultDispatcher"))
        store.append(event(3))
        val line = store.lastCrashLine()
        assertTrue(line != null && line.contains("crash-04448822"))
        // O mais recente, não o primeiro.
        assertTrue(line != null && !line.contains("crash-03591337"))
    }

    @Test
    fun `lastCrashLine e null sem crashes`() {
        val store = DiagLogStore(tmp.newFolder())
        store.setEnabled(true)
        store.append(event(1))
        assertEquals(null, store.lastCrashLine())
    }

    @Test
    fun `crashes antigos alem do scan continuam visiveis se estiverem no tail`() {
        val store = DiagLogStore(tmp.newFolder())
        store.setEnabled(true)
        // Muitos eventos ANTES do crash: o crash continua dentro do scan.
        repeat(DiagLogStore.CRASH_SCAN_LINES - 2) { store.append(event(it)) }
        store.append(crashEvent("crash-00000001", "old crash"))
        store.append(event(4))
        val line = store.lastCrashLine()
        assertTrue(line != null && line.contains("crash-00000001"))
    }
}
