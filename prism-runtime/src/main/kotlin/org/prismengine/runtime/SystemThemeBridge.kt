// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared constants and safe-boot contracts for AOSP / uwuAOSP system integration.
 */
object PrismSystemConfig {
    /** System-wide read-only theme staging directory written by privileged theme service/studio. */
    const val SYSTEM_ACTIVE_DIR = "/data/system/prism"
    /** Broadcast sent after an atomic replacement of active.prism. */
    const val ACTION_THEME_CHANGED = "org.prismengine.action.THEME_CHANGED"
    /** Optional system property key checked via reflection-free file/override hooks in AOSP builds. */
    const val SAFE_MODE_FLAG_FILE = "safe_mode.flag"
}

/**
 * Crash-loop circuit breaker for privileged AOSP processes (SystemUI, Settings, Launcher).
 *
 * Call [beginLoad] before activating an external `.prism` pack and [markStable] once the first
 * frame commits. If [maxFailures] consecutive loads fail to reach [markStable], external packs
 * are bypassed and the host safely falls back to [org.prismengine.core.BaselineMd3eArchetype].
 */
class SafeBootGuard(
    private val stateFile: File,
    private val maxFailures: Int = 2,
) {
    private val lock = Any()

    fun isTripped(): Boolean = synchronized(lock) { readFailureCount() >= maxFailures }

    /** Records an attempted load and returns true if external themes are allowed. */
    fun beginLoad(): Boolean = synchronized(lock) {
        val current = readFailureCount()
        if (current >= maxFailures) return false
        writeFailureCount(current + 1)
        true
    }

    /** Clears failure counter after the host renders stably. */
    fun markStable() = synchronized(lock) {
        if (stateFile.exists()) stateFile.delete()
    }

    /** Explicitly resets a tripped breaker (e.g. after user switches to a known-good pack). */
    fun reset() = markStable()

    private fun readFailureCount(): Int {
        if (!stateFile.isFile) return 0
        return runCatching { stateFile.readText().trim().toInt() }.getOrDefault(0).coerceAtLeast(0)
    }

    private fun writeFailureCount(count: Int) {
        stateFile.parentFile?.mkdirs()
        stateFile.writeText(count.toString())
    }
}

/**
 * Drop-in system theme observer for AOSP Compose apps and SystemUI surfaces.
 *
 * Watches both the active `.prism` directory (via [PackSubscription]) and
 * [PrismSystemConfig.ACTION_THEME_CHANGED], guarded by [SafeBootGuard] so malformed packs or
 * repeated render crashes never break critical system processes.
 */
class SystemThemeObserver(
    private val context: Context,
    themeDir: File = resolveThemeDirectory(context),
    guardDir: File = File(context.noBackupFilesDir, "prism-guard"),
) : AutoCloseable {
    private val session = PackSession(themeDir)
    private val guard = SafeBootGuard(File(guardDir, "boot_failures.txt"))
    private val safeFlag = File(themeDir, PrismSystemConfig.SAFE_MODE_FLAG_FILE)
    private val mutableSnapshot = MutableStateFlow(loadGuarded())
    val snapshot: StateFlow<PackSnapshot> = mutableSnapshot.asStateFlow()

    private val subscription = runCatching {
        PackSubscription(session, emitInitial = false) { refresh() }
    }.getOrNull()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == PrismSystemConfig.ACTION_THEME_CHANGED) {
                guard.reset()
                refresh()
            }
        }
    }

    init {
        val filter = IntentFilter(PrismSystemConfig.ACTION_THEME_CHANGED)
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
    }

    fun refresh() {
        val latest = loadGuarded()
        if (!latest.matches(mutableSnapshot.value)) {
            mutableSnapshot.value = latest
        }
    }

    fun markFirstFrameStable() {
        guard.markStable()
    }

    private fun loadGuarded(): PackSnapshot {
        if (safeFlag.exists()) {
            return PackSnapshot(diagnostic = "Prism safe mode flag active; using MD3 Expressive baseline")
        }
        if (!guard.beginLoad()) {
            return PackSnapshot(diagnostic = "SafeBootGuard tripped after repeated crashes; bypassed external pack")
        }
        val loaded = session.load()
        if (loaded.pack == null) guard.markStable()
        return loaded
    }

    override fun close() {
        subscription?.close()
        runCatching { context.unregisterReceiver(receiver) }
    }

    companion object {
        fun resolveThemeDirectory(context: Context): File {
            val systemDir = File(PrismSystemConfig.SYSTEM_ACTIVE_DIR)
            if (systemDir.isDirectory && systemDir.canRead()) return systemDir
            return File(context.filesDir, "prism")
        }
    }
}
