// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlinx.serialization.json.*
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val MAX_JSON = 256 * 1024
private const val MAX_SHADER = 32 * 1024
private const val MAX_RESOURCE = 8 * 1024 * 1024
private const val MAX_FONT_RESOURCE = 16 * 1024 * 1024
private const val MAX_BOOTANIM_RESOURCE = 32 * 1024 * 1024
private const val MAX_PACK = 96 * 1024 * 1024
private const val MAX_ENTRIES = 1024
private val ROOT_ENTRIES = setOf("manifest.json", "archetype.json", "motion.json", "tokens.json", "properties.json")
private val RESOURCE_PATH = Regex("resources/([0-9a-f]{64})\\.(png|jpg|webp|ttf|otf|ogg|zip)")
private val SHADER_PATH = Regex("shaders/([a-z0-9_-]{1,48})\\.agsl")
private val APP_OVERRIDE_PATH = Regex("apps/([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z][a-zA-Z0-9_]*)+)/(archetype|motion|tokens|choreography)\\.json")
private val SYSTEM_DOC_PATH = Regex(
    "system/(icons|audio|haptics|qs_header|udfps|wallpaper|lockscreen|glass|motion|volume_panel|power_menu|battery_bar|cutout_ring|dynamic_bar|bootanimation|aod|clock_widget|qs_panel|notifications|choreography)\\.json",
)
private val HEX = "0123456789abcdef"

fun sha256(bytes: ByteArray): String = buildString(64) {
    MessageDigest.getInstance("SHA-256").digest(bytes).forEach {
        append(HEX[(it.toInt() ushr 4) and 15])
        append(HEX[it.toInt() and 15])
    }
}

object PackIo {
    fun read(file: File): PrismPack {
        require(file.length() in 1..MAX_PACK.toLong()) { "Pack archive size is invalid" }
        ZipFile(file).use { zip ->
            require(zip.size() in ROOT_ENTRIES.size..MAX_ENTRIES) { "Invalid ZIP entry count" }
            val entries = zip.entries().asSequence().associateUnique()
            require(entries.keys.containsAll(ROOT_ENTRIES)) { "Missing required pack documents" }
            require(entries.values.none { it.isDirectory }) { "Unexpected directory entry" }
            var total = 0L
            fun bytes(name: String, limit: Int): ByteArray {
                val entry = entries.getValue(name)
                require(entry.size in 1..limit.toLong() && total + entry.size <= MAX_PACK) { "Entry size limit: $name" }
                val content = zip.getInputStream(entry).use { it.readNBytes(limit + 1) }
                require(content.size.toLong() == entry.size && content.size <= limit) { "Entry length mismatch: $name" }
                val crc = CRC32().apply { update(content) }
                require(crc.value == entry.crc) { "Entry checksum mismatch: $name" }
                total += content.size
                return content
            }
            fun json(name: String): JsonElement = parseBoundedJson(bytes("$name.json", MAX_JSON))
            val manifest = PackJson.decodeStrict<PackManifest>(json("manifest"))
            val properties = PackJson.decodeStrict<List<EditorProperty>>(json("properties"))
            val documents = EDITABLE_DOCUMENTS.associateWith { json(it).jsonObject }
            val resources = mutableMapOf<String, ByteArray>()
            val appOverrides = mutableMapOf<String, MutableMap<String, JsonObject>>()
            val systemDocs = mutableMapOf<String, JsonObject>()
            for (name in (entries.keys - ROOT_ENTRIES)) {
                val resMatch = RESOURCE_PATH.matchEntire(name)
                if (resMatch != null) {
                    val ext = resMatch.groupValues[2]
                    val limit = when (ext) {
                        "ttf", "otf" -> MAX_FONT_RESOURCE
                        "zip" -> MAX_BOOTANIM_RESOURCE
                        else -> MAX_RESOURCE
                    }
                    val content = bytes(name, limit)
                    require(sha256(content) == resMatch.groupValues[1]) { "Resource SHA-256 mismatch: $name" }
                    require(staticMedia(content, ext)) { "Invalid static resource: $name" }
                    resources[name] = content
                    continue
                }
                val shaderMatch = SHADER_PATH.matchEntire(name)
                if (shaderMatch != null) {
                    val content = bytes(name, MAX_SHADER)
                    require(content.none { it == 0.toByte() }) { "Binary payload disallowed in AGSL shader: $name" }
                    resources[name] = content
                    continue
                }
                val sysMatch = SYSTEM_DOC_PATH.matchEntire(name)
                if (sysMatch != null) {
                    systemDocs[sysMatch.groupValues[1]] = parseBoundedJson(bytes(name, MAX_JSON)).jsonObject
                    continue
                }
                val appMatch = APP_OVERRIDE_PATH.matchEntire(name)
                if (appMatch != null) {
                    val pkg = appMatch.groupValues[1]
                    val doc = appMatch.groupValues[2]
                    appOverrides.getOrPut(pkg) { mutableMapOf() }[doc] = parseBoundedJson(bytes(name, MAX_JSON)).jsonObject
                    continue
                }
                error("Unsupported ZIP entry: $name")
            }
            return PrismPack.compile(manifest, documents, properties, resources, appOverrides, verifyDefaults = true, systemDocs = systemDocs)
        }
    }

    fun import(input: InputStream, stagingDir: File): PrismPack {
        stagingDir.mkdirs()
        val staging = File.createTempFile("prism-import-", ".tmp", stagingDir)
        try {
            staging.outputStream().use { output ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_PACK) { "Imported archive exceeds size limit" }
                    output.write(buffer, 0, count)
                }
            }
            return read(staging)
        } finally {
            staging.delete()
        }
    }

    fun write(pack: PrismPack, destination: File) {
        val parent = requireNotNull(destination.absoluteFile.parentFile)
        parent.mkdirs()
        val temporary = File.createTempFile("prism-pack-", ".tmp", parent)
        try {
            FileOutputStream(temporary).use { output ->
                writeZip(pack, output)
                output.fd.sync()
            }
            Files.move(temporary.toPath(), destination.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            temporary.delete()
        }
    }

    fun export(pack: PrismPack, output: OutputStream) {
        writeZip(pack, output)
    }

    private fun writeZip(pack: PrismPack, output: OutputStream) {
        val sink = object : OutputStream() {
            override fun write(byte: Int) = output.write(byte)
            override fun write(bytes: ByteArray, offset: Int, length: Int) = output.write(bytes, offset, length)
            override fun flush() = output.flush()
        }
        ZipOutputStream(sink.buffered()).use { zip ->
            var total = 0L
            fun entry(name: String, content: ByteArray, limit: Int) {
                total += content.size
                require(content.size in 1..limit && total <= MAX_PACK) { "Pack size limit exceeded" }
                zip.putNextEntry(ZipEntry(name).apply { time = 0 })
                zip.write(content)
                zip.closeEntry()
            }
            entry("manifest.json", PackJson.encodeToString(pack.manifest).toByteArray(), MAX_JSON)
            for ((document, value) in pack.documents.toSortedMap()) {
                entry("$document.json", value.toString().toByteArray(), MAX_JSON)
            }
            entry("properties.json", PackJson.encodeToString(pack.properties).toByteArray(), MAX_JSON)
            pack.forEachAppOverride { pkg, doc, value ->
                entry("apps/$pkg/$doc.json", value.toString().toByteArray(), MAX_JSON)
            }
            pack.forEachSystemDoc { doc, value ->
                entry("system/$doc.json", value.toString().toByteArray(), MAX_JSON)
            }
            pack.forEachResource { name, content ->
                val limit = when {
                    name.endsWith(".ttf") || name.endsWith(".otf") -> MAX_FONT_RESOURCE
                    name.endsWith(".zip") -> MAX_BOOTANIM_RESOURCE
                    else -> MAX_RESOURCE
                }
                entry(name, content, limit)
            }
        }
    }
}

private fun Sequence<ZipEntry>.associateUnique(): Map<String, ZipEntry> = buildMap {
    for (entry in this@associateUnique) require(put(entry.name, entry) == null) { "Duplicate ZIP entry" }
}

internal fun staticMedia(content: ByteArray, suffix: String): Boolean {
    fun at(index: Int) = content.getOrNull(index)?.toInt()?.and(255)
    fun signature(index: Int, vararg values: Int) = values.indices.all { at(index + it) == values[it] }
    return when (suffix) {
        "png" -> signature(0, 137, 80, 78, 71, 13, 10, 26, 10)
        "jpg" -> signature(0, 255, 216, 255)
        "webp" -> signature(0, 82, 73, 70, 70) && signature(8, 87, 69, 66, 80)
        "ttf" -> signature(0, 0, 1, 0, 0) || signature(0, 116, 114, 117, 101) || signature(0, 79, 84, 84, 79)
        "otf" -> signature(0, 79, 84, 84, 79) || signature(0, 0, 1, 0, 0)
        "ogg" -> signature(0, 79, 103, 103, 83)
        "zip" -> signature(0, 80, 75, 3, 4) && isSafeBootAnimationZip(content)
        else -> false
    }
}

private fun isSafeBootAnimationZip(content: ByteArray): Boolean {
    var hasDesc = false
    var entries = 0
    return runCatching {
        ZipInputStream(ByteArrayInputStream(content)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries++
                if (entries > 512) return false
                val name = entry.name
                if (name.startsWith("/") || name.contains("..")) return false
                if (!entry.isDirectory) {
                    val lower = name.lowercase()
                    if (lower == "desc.txt") {
                        hasDesc = true
                    } else {
                        val ok = lower.endsWith(".png") || lower.endsWith(".jpg") ||
                            lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".wav")
                        if (!ok) return false
                    }
                }
                zis.closeEntry()
            }
        }
        hasDesc && entries in 2..512
    }.getOrDefault(false)
}

private fun parseBoundedJson(content: ByteArray): JsonElement {
    val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(content)).toString()
    require(BoundedJsonStructure(text).isValid()) { "Malformed or excessively nested JSON structure" }
    return PackJson.parseToJsonElement(text)
}

/** Checks depth before the JSON parser recurses and rejects duplicate keys before they can be overwritten. */
private class BoundedJsonStructure(private val text: String) {
    private var position = 0
    private fun peek(): Char? {
        while (text.getOrNull(position)?.isWhitespace() == true) position++
        return text.getOrNull(position)
    }

    private fun take(value: Char): Boolean {
        if (peek() != value) return false
        position++
        return true
    }

    fun isValid() = value(0) && peek() == null

    private fun value(depth: Int): Boolean {
        if (depth >= 32) return false
        return when (peek()) {
            '{' -> {
                position++
                val keys = mutableSetOf<String>()
                if (take('}')) return true
                do {
                    if (peek() != '"') return false
                    val key = quoted() ?: return false
                    if (!keys.add(PackJson.decodeFromString<String>(key)) || !take(':') || !value(depth + 1)) return false
                } while (take(','))
                take('}')
            }
            '[' -> {
                position++
                if (take(']')) return true
                do {
                    if (!value(depth + 1)) return false
                } while (take(','))
                take(']')
            }
            '"' -> quoted() != null
            null, ',', '}', ']', ':' -> false
            else -> {
                val start = position
                while (position < text.length && text[position] !in " \t\r\n,]}") position++
                val token = text.substring(start, position)
                token == "true" || token == "false" || token == "null" || JSON_NUMBER.matches(token)
            }
        }
    }

    private fun quoted(): String? {
        val start = position++
        while (position < text.length) {
            val char = text[position++]
            if (char == '"') return text.substring(start, position)
            if (char == '\\') position++
            else if (char < ' ') return null
        }
        return null
    }

    companion object {
        private val JSON_NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")
    }
}
