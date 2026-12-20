// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import android.os.FileObserver
import java.io.File
import java.io.InputStream
import java.nio.file.Files

data class PackSnapshot(val pack: PrismPack? = null, val diagnostic: String? = null) {
    fun matches(other: PackSnapshot): Boolean =
        diagnostic == other.diagnostic && (pack === other.pack || pack != null && other.pack != null && pack.matches(other.pack))
}

class PackSession(directory: File) {
    internal val activeFile = File(directory, "active.prism")

    @Synchronized
    fun load(): PackSnapshot = if (activeFile.isFile) readSafely { PackIo.read(activeFile) } else PackSnapshot()

    @Synchronized
    fun activate(pack: PrismPack): PackSnapshot {
        PackIo.write(pack, activeFile)
        return PackSnapshot(pack)
    }

    @Synchronized
    fun reset(): PackSnapshot {
        Files.deleteIfExists(activeFile.toPath())
        return PackSnapshot()
    }

    @Synchronized
    fun import(input: InputStream): PackSnapshot {
        val snapshot = readSafely { PackIo.import(input, activeFile.parentFile!!) }
        if (snapshot.pack != null) return activate(snapshot.pack)
        reset()
        return snapshot
    }

    private fun readSafely(reader: () -> PrismPack): PackSnapshot = try {
        PackSnapshot(reader())
    } catch (failure: Exception) {
        PackSnapshot(diagnostic = failure.message ?: failure.javaClass.simpleName)
    }
}

/** Watches commit events only. A replacement or removal is visible as one complete generation. */
class PackSubscription(
    private val session: PackSession,
    emitInitial: Boolean = true,
    private val onChanged: () -> Unit,
) : AutoCloseable {
    private val file = session.activeFile
    private val observer = object : FileObserver(
        file.parentFile!!.apply { mkdirs() },
        MOVED_TO or CLOSE_WRITE or DELETE,
    ) {
        override fun onEvent(event: Int, path: String?) {
            if (path == file.name) onChanged()
        }
    }

    init {
        observer.startWatching()
        if (emitInitial) onChanged()
    }

    override fun close() = observer.stopWatching()
}
