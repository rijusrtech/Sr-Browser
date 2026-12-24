package com.srbrowser.app.logic

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

class ImportException(message: String) : Exception(message)

/** Reads a ZIP into memory with size limits. Nothing is ever extracted to a path chosen by the archive. */
object ZipReader {
    fun read(input: InputStream, maxEntries: Int = 2000, maxBytes: Long = 50L * 1024 * 1024): Map<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        var count = 0
        ZipInputStream(input).use { zip ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++count > maxEntries) throw ImportException("ZIP-এ ফাইলের সংখ্যা অনেক বেশি")
                val name = entry.name.replace('\\', '/')
                if (name.startsWith("/") || name.split('/').any { it == ".." } || name.contains(':')) {
                    throw ImportException("অনিরাপদ ফাইল পাথ: ${entry.name}")
                }
                if (entry.isDirectory) continue
                val out = ByteArrayOutputStream()
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw ImportException("ZIP খোলার পর ৫০ MB-এর বেশি হচ্ছে")
                    out.write(buffer, 0, n)
                }
                files[name] = out.toByteArray()
            }
        }
        if (files.isEmpty()) throw ImportException("ফাইলটি সঠিক ZIP নয় অথবা খালি")
        return files
    }

    /** Path prefix of manifest.json: "" at the root, or "folder/" when the whole package sits in one folder. */
    fun manifestPrefix(files: Map<String, ByteArray>): String {
        if ("manifest.json" in files) return ""
        return files.keys.filter { it.endsWith("/manifest.json") && it.count { c -> c == '/' } == 1 }
            .singleOrNull()?.removeSuffix("manifest.json")
            ?: throw ImportException("manifest.json পাওয়া যায়নি")
    }
}
