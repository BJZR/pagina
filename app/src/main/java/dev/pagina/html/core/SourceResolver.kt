package dev.pagina.html.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLDecoder
import java.util.Locale

class ResolveException(message: String) : Exception(message)

sealed class PageSource {
    abstract val displayName: String
    abstract val detail: String

    data class Local(
        val root: WebRoot,
        val entryRel: String,
        val display: String,
        val imported: Boolean,
        val file: File?,
        val container: String?
    ) : PageSource() {
        override val displayName: String
            get() = if (entryRel.isBlank()) root.label else entryRel.substringAfterLast('/')
        override val detail: String get() = display
    }

    data class Remote(val url: String) : PageSource() {
        override val displayName: String
            get() = url.substringAfter("://").substringBefore('/').ifBlank { url }
        override val detail: String get() = url
    }
}

data class Resolved(
    val source: PageSource,
    val inspection: Inspection,
    val warning: String?
)

/**
 * Convierte lo que llega (archivo, content://, carpeta SAF, ZIP, URL, texto)
 * en algo que el motor puede mostrar. Todo el trabajo pesado se hace fuera del
 * hilo principal.
 */
class SourceResolver(private val context: Context) {

    private val resolver = context.contentResolver
    private val pagesRoot = File(context.filesDir, "pages").apply { mkdirs() }

    fun fromIntent(intent: Intent): Resolved {
        val uri = intent.data
        if (uri != null) return fromUri(uri)

        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            @Suppress("DEPRECATION")
            val stream: Uri? = intent.getParcelableExtra(Intent.EXTRA_STREAM)
            if (stream != null) return fromUri(stream)
        }

        val html = intent.getStringExtra(Intent.EXTRA_HTML_TEXT)
        if (!html.isNullOrBlank()) return fromInline(html, "Compartido.html")

        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        if (!text.isNullOrBlank()) {
            when {
                text.startsWith("data:", ignoreCase = true) -> return fromDataUri(Uri.parse(text))
                looksLikeHtml(text) -> return fromInline(text, "Compartido.html")
                looksLikeUrl(text) -> return fromRemote(normalizeUrl(text))
                text.startsWith("file:", ignoreCase = true) -> return fromUri(Uri.parse(text))
            }
        }
        throw ResolveException("No hay ningún archivo o enlace que abrir.")
    }

    fun fromUri(uri: Uri): Resolved {
        return when (uri.scheme?.lowercase(Locale.US)) {
            "file" -> {
                val path = uri.path ?: throw ResolveException("Ruta de archivo no válida.")
                fromFile(File(path))
            }
            "content", "android.resource" -> fromContent(uri)
            "http", "https" -> fromRemote(uri.toString())
            "data" -> fromDataUri(uri)
            null -> fromFile(File(uri.toString()))
            else -> fromContent(uri)
        }
    }

    fun fromFile(file: File): Resolved {
        if (!file.exists()) throw ResolveException("El archivo no existe o ya no está disponible.")
        if (file.isDirectory) {
            val root = FileRoot(file)
            return local(root, pickHtml(root), file.absolutePath, false, null, "folder")
        }
        if (!file.canRead()) throw ResolveException("Android no permite leer este archivo.")
        if (Archives.isZip(file)) {
            val dest = newPageDir(file.nameWithoutExtension)
            if (!Archives.extract(file, dest)) {
                throw ResolveException("No se pudo descomprimir el ZIP (dañado o demasiado grande).")
            }
            val root = FileRoot(dest)
            val resolved = local(root, pickHtml(root), file.absolutePath, true, null, "zip")
            return resolved.copy(warning = "ZIP descomprimido (${resolved.inspection.fileCount} archivos).")
        }

        val name = file.name
        if (Mime.isHtml(name, null)) {
            val parent = file.parentFile ?: File("/")
            return local(FileRoot(parent), name, file.absolutePath, false, file, null)
        }

        if (looksLikeHtml(file)) {
            return importAsPage(file, name)
        }

        val text = readTextPreview(file)
        if (text != null) return wrapAsText(name, text)

        throw ResolveException("Este archivo no es HTML ni texto legible.")
    }

    fun fromTree(uri: Uri): Resolved {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        val root = try {
            SafRoot(context, uri).load()
        } catch (error: Exception) {
            throw ResolveException("No se pudo leer la carpeta: ${error.message ?: "permiso denegado"}")
        }
        if (root.stats().first == 0 && root.children("").isNullOrEmpty()) {
            throw ResolveException("La carpeta está vacía o el proveedor no permite leerla.")
        }
        return local(root, root.entryPath, root.label, false, null, "saf")
    }

    fun fromRemote(url: String): Resolved {
        val normalized = normalizeUrl(url)
        if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
            throw ResolveException("Solo puedo abrir direcciones http:// o https://")
        }
        return Resolved(
            PageSource.Remote(normalized),
            Inspection(
                title = null,
                charset = "—",
                htmlBytes = 0,
                fileCount = 0,
                totalBytes = 0,
                refCount = 0,
                remoteRefs = 0,
                missing = emptyList(),
                absoluteRefs = 0,
                needsServer = false,
                reasons = emptyList(),
                features = emptyList(),
                isDirectory = false,
                hasInlineScripts = false
            ),
            null
        )
    }

    fun fromInline(html: String, name: String): Resolved {
        val dir = newPageDir(name.substringBeforeLast('.').ifBlank { "pagina" })
        val file = File(dir, "index.html")
        file.writeText(html, Charsets.UTF_8)
        return local(FileRoot(dir), "index.html", "Texto compartido", true, file, "inline")
    }

    private fun fromDataUri(uri: Uri): Resolved {
        val raw = uri.toString().removePrefix("data:")
        val comma = raw.indexOf(',')
        if (comma < 0) throw ResolveException("El enlace de datos está incompleto.")
        val meta = raw.substring(0, comma)
        val payload = raw.substring(comma + 1)
        val isBase64 = meta.contains(";base64", ignoreCase = true)
        val mime = meta.substringBefore(';').ifBlank { "text/plain" }

        if (mime.startsWith("image/")) {
            val html = """
                <!doctype html><html lang="es"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="color-scheme" content="dark light">
                <title>Imagen</title>
                <style>html,body{margin:0;height:100%;background:#0b0c0e;display:flex;align-items:center;justify-content:center}
                img{max-width:100%;max-height:100%;object-fit:contain}</style></head>
                <body><img src="data:${meta},${payload}" alt="Imagen"></body></html>
            """.trimIndent()
            return fromInline(html, "Imagen.html")
        }

        val bytes = try {
            if (isBase64) Base64.decode(payload, Base64.DEFAULT)
            else URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
        } catch (_: Exception) {
            throw ResolveException("Los datos del enlace no se pueden decodificar.")
        }
        val text = String(bytes, Charsets.UTF_8)
        return when {
            mime.contains("html", ignoreCase = true) || looksLikeHtml(text) -> fromInline(text, "Datos.html")
            Mime.isTextual(mime) || mime == "application/octet-stream" -> wrapAsText("Datos.txt", text)
            else -> throw ResolveException("Tipo de datos no compatible: $mime")
        }
    }

    private fun fromContent(uri: Uri): Resolved {
        if (DocumentsContract.isTreeUri(uri)) return fromTree(uri)

        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        val queried = queryName(uri)
        val guessed = queried ?: guessName(uri, mime)
        val name = sanitizeName(guessed)

        // Optimización: si el proveedor expone una ruta real legible, usamos la
        // carpeta tal cual y conservamos todos los recursos hermanos.
        val real = uriToReadableFile(uri)
        if (real != null) {
            runCatching { fromFile(real) }.getOrNull()?.let { return it }
        }

        val dir = newPageDir(name.substringBeforeLast('.'))
        val target = File(dir, ensureExtension(name, mime))
        copyToFile(uri, target)

        if (Archives.isZip(target)) {
            val zipDir = newPageDir(name.substringBeforeLast('.'))
            if (Archives.extract(target, zipDir)) {
                val root = FileRoot(zipDir)
                return local(root, pickHtml(root), "Importado · $name", true, null, "zip")
            }
        }

        if (Mime.isHtml(target.name, mime) || looksLikeHtml(target)) {
            return local(FileRoot(dir), target.name, "Importado · $name", true, target, "import")
        }

        val text = readTextPreview(target)
        if (text != null) return wrapAsText(name, text)

        throw ResolveException("Este archivo no es una página HTML compatible.")
    }

    private fun local(
        root: WebRoot,
        entryRel: String,
        display: String,
        imported: Boolean,
        file: File?,
        container: String?
    ): Resolved {
        val inspection = try {
            Inspector.inspect(root, entryRel)
        } catch (_: Exception) {
            emptyInspection()
        }
        val warning = when {
            imported && inspection.missing.isNotEmpty() ->
                "Este HTML se abrió suelto y faltan ${inspection.missing.size} recursos. Abre la carpeta del proyecto para cargarlos todos."
            else -> null
        }
        return Resolved(
            PageSource.Local(root, entryRel, display, imported, file, container),
            inspection,
            warning
        )
    }

    private fun importAsPage(file: File, name: String): Resolved {
        val dir = newPageDir(name.substringBeforeLast('.'))
        val target = File(dir, "index.html")
        file.inputStream().use { input ->
            target.outputStream().use { output -> input.copyTo(output, 128 * 1024) }
        }
        return local(FileRoot(dir), "index.html", file.absolutePath, true, target, "import")
    }

    private fun wrapAsText(name: String, text: String): Resolved {
        val title = escapeHtml(name)
        val body = escapeHtml(text.take(2 * 1024 * 1024))
        val html = """
            <!doctype html>
            <html lang="es"><head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
            <meta name="color-scheme" content="dark light">
            <title>$title</title>
            <style>
              :root{color-scheme:dark light}
              html,body{margin:0}
              body{background:#faf9f6;color:#17191d;padding:30px 20px 64px;max-width:840px;margin:0 auto;
                font:15px/1.7 ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;white-space:pre-wrap;
                overflow-wrap:anywhere;-webkit-text-size-adjust:100%}
              @media (prefers-color-scheme:dark){body{background:#0d0e11;color:#e7e9ee}}
              ::selection{background:#8fa8ff;color:#0a0f22}
            </style></head>
            <body>$body</body></html>
        """.trimIndent()
        return fromInline(html, name)
    }

    private fun emptyInspection() = Inspection(
        title = null, charset = "—", htmlBytes = 0, fileCount = 0, totalBytes = 0,
        refCount = 0, remoteRefs = 0, missing = emptyList(), absoluteRefs = 0,
        needsServer = false, reasons = emptyList(), features = emptyList(),
        isDirectory = false, hasInlineScripts = false
    )

    private fun pickHtml(root: WebRoot): String {
        val preferred = listOf("index.html", "index.htm", "index.xhtml", "default.html", "home.html")
        for (name in preferred) {
            val file = root.find(name) ?: continue
            if (!file.isDirectory) return name
        }
        var bestRel: String? = null
        var bestScore = Int.MAX_VALUE
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add("" to 0)
        while (queue.isNotEmpty()) {
            val (rel, depth) = queue.removeFirst()
            if (depth > 4) continue
            val children = root.children(rel) ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    queue.add(child.rel to depth + 1)
                } else if (Mime.isHtml(child.name, null)) {
                    val score = depth * 10 + if (child.name.contains("index", true)) 0 else 1
                    if (score < bestScore) {
                        bestScore = score
                        bestRel = child.rel
                    }
                }
            }
        }
        return bestRel ?: ""
    }

    private fun newPageDir(name: String): File {
        val stem = sanitizeName(name).substringBeforeLast('.').ifBlank { "pagina" }.take(40)
        val dir = File(pagesRoot, "${System.currentTimeMillis()}-$stem")
        dir.mkdirs()
        prune(dir)
        return dir
    }

    private fun prune(keep: File) {
        try {
            val dirs = pagesRoot.listFiles()?.filter { it.isDirectory } ?: return
            val sorted = dirs.sortedByDescending { it.lastModified() }
            sorted.drop(24).forEach { old ->
                if (old.absolutePath != keep.absolutePath) old.deleteRecursively()
            }
        } catch (_: Exception) {
        }
    }

    private fun copyToFile(uri: Uri, target: File) {
        val input = resolver.openInputStream(uri)
            ?: throw ResolveException("No se pudo leer el archivo seleccionado.")
        val max = 512L * 1024 * 1024
        var total = 0L
        try {
            input.use { source ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val read = source.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > max) throw ResolveException("El archivo supera los 512 MB.")
                        output.write(buffer, 0, read)
                    }
                }
            }
        } catch (error: ResolveException) {
            target.delete()
            throw error
        } catch (error: Exception) {
            target.delete()
            throw ResolveException("Error al copiar el archivo: ${error.message ?: "desconocido"}")
        }
        if (total == 0L) {
            target.delete()
            throw ResolveException("El archivo está vacío.")
        }
    }

    private fun queryName(uri: Uri): String? = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    private fun uriToReadableFile(uri: Uri): File? {
        try {
            if (uri.scheme == "file") {
                val file = File(uri.path ?: return null)
                if (file.canRead()) return file
            }
            if (uri.authority == "com.android.externalstorage.documents") {
                val id = DocumentsContract.getDocumentId(uri)
                val parts = id.split(":", limit = 2)
                if (parts.size == 2) {
                    val volume = if (parts[0].equals("primary", true)) {
                        Environment.getExternalStorageDirectory().path
                    } else {
                        "/storage/${parts[0]}"
                    }
                    val file = File(volume, parts[1])
                    if (file.canRead()) return file
                }
            }
            @Suppress("DEPRECATION")
            val projection = arrayOf(MediaStore.MediaColumns.DATA)
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (index >= 0) {
                        val path = cursor.getString(index)
                        if (!path.isNullOrBlank()) {
                            val file = File(path)
                            if (file.canRead()) return file
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return null
    }

    private fun guessName(uri: Uri, mime: String?): String {
        val last = uri.lastPathSegment?.substringAfterLast('/')
        if (!last.isNullOrBlank() && last.contains('.')) return last
        val ext = when {
            mime == null -> "html"
            mime.contains("html") -> "html"
            mime.contains("zip") -> "zip"
            mime.startsWith("image/") -> mime.substringAfter('/')
            mime.startsWith("text/") -> "txt"
            else -> "html"
        }
        return "pagina.$ext"
    }

    private fun ensureExtension(name: String, mime: String?): String {
        if (name.contains('.')) return name
        val ext = when {
            mime == null -> "html"
            mime.contains("html") -> "html"
            mime.contains("zip") -> "zip"
            mime.startsWith("text/") -> "txt"
            else -> "html"
        }
        return "$name.$ext"
    }

    private fun sanitizeName(name: String): String {
        val cleaned = name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001f]"), "")
            .replace(Regex("[:*?\"<>|]"), "_")
            .trim()
            .take(80)
        return cleaned.ifBlank { "pagina.html" }
    }

    private fun normalizeUrl(value: String): String {
        val text = value.trim()
        return when {
            text.startsWith("http://", true) || text.startsWith("https://", true) -> text
            text.startsWith("//") -> "https:$text"
            else -> "https://$text"
        }
    }

    private fun looksLikeUrl(value: String): Boolean {
        if (value.contains(' ') || value.contains('\n') || value.contains('<')) return false
        return value.startsWith("http://", true) || value.startsWith("https://", true) ||
            (value.contains('.') && !value.contains('\\') && !value.startsWith("/"))
    }

    private fun looksLikeHtml(value: String): Boolean {
        val head = value.take(4096).lowercase(Locale.US)
        return head.contains("<html") || head.contains("<!doctype html") ||
            head.contains("<body") || head.contains("<head") || head.contains("<script") ||
            head.contains("<div") || head.contains("<p>") || head.contains("<h1")
    }

    private fun looksLikeHtml(file: File): Boolean {
        if (file.length() > 8L * 1024 * 1024) return false
        return try {
            val head = file.inputStream().use { CharsetSniffer.readUpTo(it, 4096) }
            looksLikeHtml(String(head, Charsets.UTF_8))
        } catch (_: Exception) {
            false
        }
    }

    private fun readTextPreview(file: File): String? {
        if (file.length() > 4L * 1024 * 1024) return null
        return try {
            val bytes = file.inputStream().use { CharsetSniffer.readUpTo(it, 4 * 1024 * 1024) }
            if (bytes.take(1024).any { it == 0.toByte() }) return null
            val charset = CharsetSniffer.detect(bytes)
            val text = String(bytes, java.nio.charset.Charset.forName(charset))
            if (text.count { it.code < 9 } > 8) null else text
        } catch (_: Exception) {
            null
        }
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
