package com.unoworld.compat

import android.content.pm.PackageInstaller
import android.os.Build

/** An idle setup may still be awaiting confirmation. Never start a second install over it. */
internal fun blocksAnotherInstall(
    expected: String, target: String?, active: Boolean, committed: Boolean
): Boolean = target == expected && (active || committed)

internal fun hasPendingInstall(installer: PackageInstaller, packageName: String): Boolean {
    // Android filters what is visible. No broad package-visibility permission is requested.
    val sessions = runCatching { installer.allSessions }.getOrElse { installer.mySessions }
    return sessions.any { session ->
        if (session.appPackageName != packageName) return@any false
        val committed = when {
            Build.VERSION.SDK_INT >= 29 -> session.isCommitted || session.isSealed
            Build.VERSION.SDK_INT >= 26 -> session.isSealed
            else -> false
        }
        blocksAnotherInstall(packageName, session.appPackageName, session.isActive, committed)
    }
}

internal const val STALL_MS = 90_000L

/** Use elapsed time, never the phone's date or a fixed timeout after confirmation. */
internal class InstallProgress {
    private var id = -1
    private var progress = -1f
    private var unchangedSince = 0L
    private var idleSince: Long? = null

    fun observe(session: Int, value: Float?, active: Boolean?, now: Long): Boolean {
        if (value == null || !value.isFinite() || active == null) {
            reset()
            return false
        }
        if (session != id || value != progress) {
            id = session
            progress = value
            unchangedSince = now
            idleSince = null
        }
        if (active) idleSince = null
        else if (idleSince == null) idleSince = now
        return now - unchangedSince >= STALL_MS
    }

    fun mayCancel(session: Int, value: Float, active: Boolean, now: Long): Boolean {
        val start = idleSince ?: return false
        return session >= 0 && session == id && !active && value == progress && now - start >= STALL_MS
    }

    fun reset() {
        id = -1
        idleSince = null
    }
}
