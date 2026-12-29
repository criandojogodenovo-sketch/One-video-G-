package com.onevideog.editor.editor

/**
 * v0.10.0 (AUDIT d): serializes the editor's read-transform-commit-publish
 * path (undo/redo history + the published UiState project).
 *
 * The v0.9.4 path was invoked from BOTH the Main thread (every UI edit —
 * split, trim, overlay edits) and Dispatchers.IO ([EditorViewModel
 * .importVideo] and [EditorViewModel.relinkClip] call commitProject inside
 * `viewModelScope.launch(Dispatchers.IO)`). Two overlapping commits then
 * interleaved read-read/write-write: the slower writer silently DISCARDED the
 * faster writer's edit (lost update) and the undo stack received commits in
 * a different order than the published states. Every commit, undo, redo and
 * history reset in the ViewModel now runs inside [withLock].
 *
 * The critical sections are pure, non-blocking and microseconds long (a
 * transform + a StateFlow store + an in-memory history push), so holding
 * the gate from the IO dispatcher can never meaningfully block the Main
 * thread. Pure — JVM-tested by ProjectStateGateTest, including a
 * deterministic barrier-forced proof of the lost-update class it closes.
 */
class ProjectStateGate {

    private val lock = Any()

    /** Runs [block] holding the gate — the single serialized entry point. */
    fun <T> withLock(block: () -> T): T = synchronized(lock, block)
}
