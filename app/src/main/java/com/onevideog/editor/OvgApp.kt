package com.onevideog.editor

import android.app.Application
import com.onevideog.editor.diag.DiagnosticsInstaller
import com.onevideog.editor.diag.DiagnosticsLogger

/**
 * Flame Editor application class.
 *
 * The app is offline-first: no account, no network calls, no telemetry.
 *
 * v0.2.3 (temporary diagnostics): initializes the opt-in, on-device-only
 * diagnostics logger and the crash record hook. Nothing is sent anywhere;
 * logs stay in app-private storage until the user copies/shares them.
 */
class OvgApp : Application() {

    override fun onCreate() {
        super.onCreate()
        DiagnosticsLogger.init(this)
        DiagnosticsInstaller.install()
        // v0.12.2 (RONDA 5, PONTO 9): the cold-start mark of STARTUP_PROJECTS.
        com.onevideog.editor.diag.AppStartup.markProcess(android.os.SystemClock.elapsedRealtime())
        // v0.12.2 (RONDA 5, PONTO 8): the font resolver — nothing is loaded
        // here; the bundled/imported fonts are read the first time a text
        // asks for them (lazy, cached).
        com.onevideog.editor.editor.FontTypefaces.install(this, java.io.File(filesDir, "fonts"))
    }
}
