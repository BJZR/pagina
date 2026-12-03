package dev.pagina.html.core

import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.Locale

object Mime {
    private val map = mapOf(
        "html" to "text/html",
        "htm" to "text/html",
        "xhtml" to "application/xhtml+xml",
        "css" to "text/css",
        "js" to "text/javascript",
        "mjs" to "text/javascript",
        "json" to "application/json",
        "map" to "application/json",
        "xml" to "application/xml",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "csv" to "text/csv",
        "svg" to "image/svg+xml",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "avif" to "image/avif",
        "bmp" to "image/bmp",
        "ico" to "image/x-icon",
        "mp4" to "video/mp4",
        "webm" to "video/webm",
        "ogv" to "video/ogg",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "m4a" to "audio/mp4",
        "woff" to "font/woff",
        "woff2" to "font/woff2",
        "ttf" to "font/ttf",
        "otf" to "font/otf",
        "eot" to "application/vnd.ms-fontobject",
        "wasm" to "application/wasm",
        "pdf" to "application/pdf",
        "zip" to "application/zip",
        "webmanifest" to "application/manifest+json",
        "manifest" to "text/cache-manifest",
        "vtt" to "text/vtt"
    )

    fun of(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return map[ext] ?: "application/octet-stream"
    }

    fun isHtml(name: String, mime: String?): Boolean {
        if (mime == "text/html" || mime == "application/xhtml+xml") return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext == "html" || ext == "htm" || ext == "xhtml"
    }

    fun isZip(name: String, mime: String?): Boolean {
        if (mime == "application/zip" || mime == "application/x-zip-compressed") return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext == "zip" || ext == "htmz" || ext == "htmlz"
    }

    fun isTextual(mime: String): Boolean =
        mime.startsWith("text/") || mime in setOf(
            "application/javascript", "application/json", "application/xml",
            "image/svg+xml", "application/manifest+json"
        )
}

object CharsetSniffer {

    fun detect(open: () -> InputStream?): String {
        val bytes = try {
            open()?.use { readUpTo(it, 4096) } ?: return "UTF-8"
        } catch (_: Exception) {
            return "UTF-8"
        }
        return detect(bytes)
    }

    fun detect(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return "UTF-8"
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return "UTF-16LE"
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return "UTF-16BE"

        val head = String(bytes, Charsets.ISO_8859_1)
        val regex = Regex(
            """(?i)(?:charset|encoding)\s*=\s*["']?\s*([a-zA-Z0-9_\-:.]+)""",
            RegexOption.IGNORE_CASE
        )
        val found = regex.find(head)?.groupValues?.getOrNull(1)?.trim()?.lowercase(Locale.US)
        if (!found.isNullOrEmpty()) {
            val mapped = when (found) {
                "utf8" -> "UTF-8"
                "latin1", "latin-1", "iso8859-1", "iso-8859-1", "cp1252", "windows-1252" -> "windows-1252"
                "utf16" -> "UTF-16"
                else -> found
            }
            try {
                if (Charset.isSupported(mapped)) return Charset.forName(mapped).name()
            } catch (_: Exception) {
            }
        }
        return "UTF-8"
    }

    fun readUpTo(input: InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(minOf(max, 8192))
        val buffer = ByteArray(4096)
        var total = 0
        while (total < max) {
            val read = input.read(buffer, 0, minOf(buffer.size, max - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    fun decodeRef(value: String): String = try {
        URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        value
    }
}
