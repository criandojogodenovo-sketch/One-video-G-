package com.onevideog.editor.diag

/**
 * v0.12.2 (RONDA 5, PONTO 9 — «medir arranque do ecrã Projetos»): the two
 * marks of a cold start — the process (OvgApp.onCreate) and the activity
 * (MainActivity.onCreate). The Projects screen logs STARTUP_PROJECTS when
 * its first layout lands: the ms since each mark and the band
 * ([com.onevideog.editor.editor.PerfProbe.startupBand]).
 */
object AppStartup {
    @Volatile var processStartMs: Long = 0L
        private set
    @Volatile var activityCreateMs: Long = 0L
        private set
    @Volatile var homeFirstFrameLogged: Boolean = false

    fun markProcess(nowMs: Long) { processStartMs = nowMs }
    fun markActivity(nowMs: Long) { activityCreateMs = nowMs }

    /** Logs STARTUP_PROJECTS once per process. */
    fun homeFirstFrame(nowMs: Long) {
        if (homeFirstFrameLogged) return
        homeFirstFrameLogged = true
        val sinceProcess = if (processStartMs != 0L) nowMs - processStartMs else -1L
        val sinceActivity = if (activityCreateMs != 0L) nowMs - activityCreateMs else -1L
        DiagnosticsLogger.i(
            "perf", "STARTUP_PROJECTS", DiagContext.currentOpId(),
            "Projects screen first layout",
            meta = listOf(
                "sinceProcessMs" to sinceProcess.toString(),
                "sinceActivityMs" to sinceActivity.toString(),
                "band" to com.onevideog.editor.editor.PerfProbe.startupBand(sinceProcess).name,
            ),
        )
    }
}
