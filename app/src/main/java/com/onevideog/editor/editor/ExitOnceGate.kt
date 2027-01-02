package com.onevideog.editor.editor

import java.util.concurrent.atomic.AtomicBoolean

/**
 * v0.12.1 (RONDA 4, PONTO 5 — crash «Cannot transition entry that is not in
 * the back stack») — the editor-exit RE-ENTRY gate.
 *
 * The exit path is ASYNCHRONOUS ([EditorViewModel.exitAndCleanup] saves on
 * IO and only then pops). During that window the editor screen is still
 * composed, so the BackHandler and the top-bar back arrow BOTH remain
 * live — a second back (gesture double-fire, or arrow + gesture, made
 * more likely by predictive back re-dispatching during the pop-exit
 * transition) launched a SECOND exit that ended in a SECOND
 * `popBackStack()` against the entry the FIRST pop was already removing:
 * `IllegalStateException: Cannot transition entry that is not in the back
 * stack`.
 *
 * The gate: [tryBegin] succeeds EXACTLY ONCE per editing session — the
 * second call is ignored (logged, never crashed). The gate re-arms when a
 * new editing session starts ([EditorViewModel.open] / [newProject]).
 */
class ExitOnceGate {

    private val exiting = AtomicBoolean(false)

    /**
     * True exactly ONCE (the first caller wins the exit); every caller
     * after that gets false until [reset] re-arms a new session.
     */
    fun tryBegin(): Boolean = exiting.compareAndSet(false, true)

    /** Re-arms the gate for a NEW editing session. */
    fun reset() {
        exiting.set(false)
    }

    /** Whether an exit is already in flight (for logging/diagnostics). */
    val isExiting: Boolean get() = exiting.get()
}
