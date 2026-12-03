package dev.pagina.html.core

import java.io.File
import java.util.zip.ZipFile

object Archives {

    fun isZip(file: File): Boolean {
        if (!file.isFile || file.length() < 4) return false
        return try {
            file.inputStream().use { input ->
                val head = ByteArray(4)
                val read = input.read(head)
                read == 4 &&
                    head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() &&
                    head[2] == 0x03.toByte() && head[3] == 0x04.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    fun extract(zip: File, dest: File): Boolean {
        dest.mkdirs()
        var count = 0
        var total = 0L
        return try {
            ZipFile(zip).use { archive ->
                val entries = archive.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    count++
                    if (count > 6000) return false
                    val declared = entry.size.coerceAtLeast(0)
                    total += declared
                    if (total > 512L * 1024 * 1024) return false

                    val safeName = entry.name.replace('\\', '/').trimStart('/')
                    if (safeName.isEmpty() || safeName.split('/').any { it == ".." }) continue
                    val out = File(dest, safeName)
                    val canonical = out.canonicalFile
                    if (!canonical.path.startsWith(dest.canonicalPath + File.separator)) continue
                    canonical.parentFile?.mkdirs()
                    archive.getInputStream(entry).use { input ->
                        canonical.outputStream().use { output ->
                            input.copyTo(output, 128 * 1024)
                        }
                    }
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun zipDirectory(dir: File, dest: File, maxBytes: Long = 256L * 1024 * 1024): Boolean {
        dest.parentFile?.mkdirs()
        var total = 0L
        return try {
            val rootPath = dir.toPath()
            val paths = ArrayList<java.nio.file.Path>()
            java.nio.file.Files.walk(rootPath).use { stream ->
                stream.filter { java.nio.file.Files.isRegularFile(it) }
                    .forEach { paths.add(it) }
            }
            if (paths.size > 20000) return false
            java.util.zip.ZipOutputStream(dest.outputStream().buffered()).use { zip ->
                for (path in paths) {
                    if (total > maxBytes) return false
                    val file = path.toFile()
                    total += file.length()
                    val rel = rootPath.relativize(path).toString().replace('\\', '/')
                    zip.putNextEntry(java.util.zip.ZipEntry(rel))
                    file.inputStream().use { it.copyTo(zip, 128 * 1024) }
                    zip.closeEntry()
                }
            }
            true
        } catch (_: Exception) {
            runCatching { dest.delete() }
            false
        }
    }
}
