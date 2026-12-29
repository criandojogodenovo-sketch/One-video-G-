package com.onevideog.editor

import com.onevideog.editor.editor.ProjectStateGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CyclicBarrier

/**
 * v0.10.0 (AUDIT d): the commit path (read state -> transform -> history
 * commit -> publish) is invoked from BOTH the Main thread (every UI edit)
 * and Dispatchers.IO ([EditorViewModel.importVideo]/[relinkClip] call
 * commitProject inside viewModelScope.launch(Dispatchers.IO)). The v0.9.4
 * path had NO serialization: two overlapping commits interleaved
 * read-read/write-write, the slower writer silently DISCARDED the faster
 * writer's edit (lost update), and the undo stack received commits in a
 * different order than the published states.
 *
 * Three proofs live here:
 *  1. RACE (deterministic, barrier-forced): the v0.9.4 pattern — a faithful
 *     inline replica of commitProjectOrNull's read-modify-write with a
 *     CyclicBarrier forcing the interleave the two dispatchers produce in
 *     production — loses an update EVERY RUN. The replica is the pre-fix
 *     code, kept as evidence of the bug class the gate closes.
 *  2. ORDER (deterministic): a commit started first holds the gate until
 *     it finishes; a commit started while it runs reads the FIRST writer's
 *     result — never the pre-write value (the exact reordering that loses
 *     updates on the unlocked path).
 *  3. VOLUME: 4 threads x 250 locked commits — every one lands.
 */
class ProjectStateGateTest {

    /** Faithful replica of the pre-v0.10.0 commitProjectOrNull core:
     * unlocked read-transform-commit-publish (no gate, no lock). */
    private class RacyCommitReplica {
        @Volatile var published = 0
        var undoDepth = 0

        fun commit(barrier: CyclicBarrier) {
            val current = published // read state (v0.9.4: _ui.value.project)
            barrier.await() // deterministic interleave: both commits have read
            published = current + 1 // transform + publish (lost update)
            undoDepth += 1
        }
    }

    @Test
    fun `barrier-forced interleave loses an update on the unlocked pattern`() {
        val barrier = CyclicBarrier(2)
        val replica = RacyCommitReplica()
        val threads = (1..2).map {
            Thread { runCatching { replica.commit(barrier) } }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join(5_000) }
        assertEquals(2, replica.undoDepth)
        // The pre-fix pattern cannot apply both commits: one is discarded.
        assertTrue(
            "unlocked pattern lost an update: published=${replica.published}",
            replica.published < 2,
        )
    }

    private class State(@Volatile var published: Int = 0)

    @Test
    fun `gate holds the first writer - the second reads its result`() {
        val gate = ProjectStateGate()
        val state = State()
        val observedBySecond = mutableListOf<Int>()
        val first = Thread {
            gate.withLock {
                val current = state.published // 0
                Thread.sleep(150) // hold the gate; the second commit waits
                state.published = current + 1 // 1
            }
        }
        val second = Thread {
            Thread.sleep(50) // the first writer holds the gate by now
            gate.withLock {
                observedBySecond += state.published // must see 1, never 0
                state.published += 1 // 2
            }
        }
        first.start()
        second.start()
        first.join(5_000)
        second.join(5_000)
        assertEquals(2, state.published)
        assertEquals(listOf(1), observedBySecond)
    }

    @Test
    fun `gate applies every commit under heavy concurrency`() {
        val gate = ProjectStateGate()
        val state = State()
        val threads = (1..4).map {
            Thread {
                repeat(250) {
                    gate.withLock { state.published += 1 }
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join(60_000) }
        assertEquals(1_000, state.published)
    }
}
