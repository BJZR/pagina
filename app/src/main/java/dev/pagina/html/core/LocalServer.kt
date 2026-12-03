package dev.pagina.html.core

import java.util.Collections
import java.util.concurrent.Executors

/**
 * Servidor HTTP mínimo, privado y efímero.
 *
 * - Escucha solo en 127.0.0.1, en un puerto aleatorio.
 * - Cada instancia usa un token secreto en la ruta; otras apps del dispositivo
 *   no pueden leer los archivos aunque descubran el puerto.
 * - Soporta rangos (vídeo/audio), listados de carpeta, 404 amables y MIME real.
 * - No usa librerías: ServerSocket + un pool de 6 hilos.
 */
class LocalServer(
    private val root: WebRoot,
    private val entryRel: String
) : AutoCloseable {

    private val socket = java.net.ServerSocket(0, 64, java.net.InetAddress.getByName("127.0.0.1"))
    val port: Int = socket.localPort
    val token: String = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 20)
    private val executor = Executors.newFixedThreadPool(6)
    @Volatile
    private var closed = false
    val missing: MutableSet<String> = Collections.synchronizedSet(LinkedHashSet<String>())

    private val acceptor = Thread({ acceptLoop() }, "pagina-http").apply {
        isDaemon = true
        start()
    }

    val label: String get() = root.label

    fun pageUrl(): String = urlFor(entryRel)

    fun urlFor(rel: String): String {
        val clean = rel.trim('/')
        val path = if (clean.isEmpty()) "" else clean.split('/').joinToString("/") { encodeSegment(it) }
        return "http://127.0.0.1:$port/s/$token/$path"
    }

    private fun acceptLoop() {
        while (!closed) {
            val client = try {
                socket.accept()
            } catch (_: Exception) {
                break
            }
            try {
                executor.execute {
                    try {
                        client.use { handle(it) }
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
                runCatching { client.close() }
            }
        }
    }

    private fun handle(client: java.net.Socket) {
        client.soTimeout = 20000
        val input = java.io.BufferedInputStream(client.getInputStream())
        val output = java.io.BufferedOutputStream(client.getOutputStream())
        try {
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                sendText(output, 400, "Solicitud inválida", "La petición HTTP no es válida.")
                return
            }
            val method = parts[0].uppercase()
            val target = parts[1]
            val headers = readHeaders(input)

            val host = headers["host"].orEmpty()
            if (!host.startsWith("127.0.0.1:") && !host.startsWith("localhost:")) {
                sendText(output, 403, "Solo local", "Este servidor solo responde en el dispositivo.")
                return
            }
            if (method != "GET" && method != "HEAD") {
                sendText(output, 405, "Método no permitido", "Solo GET y HEAD.")
                return
            }

            val prefix = "/s/$token"
            val rawPath = target.substringBefore('?')
            val decoded = decodePath(rawPath)
            val tokenized = decoded == prefix || decoded.startsWith("$prefix/")
            val referer = headers["referer"].orEmpty()
            val sameOrigin = headers["sec-fetch-site"] == "same-origin"
            if (!tokenized && !referer.contains(prefix) && !sameOrigin) {
                sendText(
                    output, 403, "Enlace privado",
                    "Este enlace pertenece a Página y solo funciona dentro de la app."
                )
                return
            }

            val relRaw = when {
                decoded == prefix -> ""
                decoded.startsWith("$prefix/") -> decoded.substring(prefix.length + 1)
                else -> decoded.trimStart('/')
            }
            val segments = relRaw.split('/').filter { it.isNotEmpty() }
            if (segments.any { it == "." || it == ".." }) {
                notFound(output, relRaw)
                return
            }
            val rel = segments.joinToString("/")
            val item = root.find(rel)
            if (item == null) {
                notFound(output, rel)
                return
            }

            if (item.isDirectory) {
                if (!decoded.endsWith("/")) {
                    redirect(output, target.substringBefore('?') + "/")
                    return
                }
                val index = listOf("index.html", "index.htm", "index.xhtml", "default.html")
                    .firstNotNullOfOrNull { name -> root.find(if (rel.isEmpty()) name else "$rel/$name") }
                    ?.takeIf { !it.isDirectory }
                if (index != null) {
                    serveFile(output, index, headers, method == "HEAD")
                } else {
                    serveListing(output, rel, method == "HEAD")
                }
            } else {
                serveFile(output, item, headers, method == "HEAD")
            }
        } catch (_: java.net.SocketTimeoutException) {
        } catch (_: Exception) {
        } finally {
            runCatching { output.flush() }
        }
    }

    private fun serveFile(
        output: java.io.OutputStream,
        file: WebFile,
        headers: Map<String, String>,
        headOnly: Boolean
    ) {
        val size = file.size
        val isHtml = Mime.isHtml(file.name, null)
        val isText = Mime.isTextual(Mime.of(file.name))
        val charset = if (isHtml) CharsetSniffer.detect(file.open ?: return) else null
        var mime = Mime.of(file.name)
        if (isHtml && mime == "application/octet-stream") mime = "text/html"
        val contentType = buildString {
            append(mime)
            if (isText || isHtml) append("; charset=").append(charset ?: "UTF-8")
        }

        val responseHeaders = LinkedHashMap<String, String>()
        responseHeaders["Content-Type"] = contentType
        responseHeaders["Accept-Ranges"] = "bytes"
        responseHeaders["Cache-Control"] = "no-cache, no-store, must-revalidate"
        responseHeaders["Pragma"] = "no-cache"
        responseHeaders["Access-Control-Allow-Origin"] = "*"
        responseHeaders["X-Content-Type-Options"] = "nosniff"

        val range = parseRange(headers["range"], size)
        if (range != null && range.start < 0) {
            responseHeaders["Content-Range"] = "bytes */$size"
            responseHeaders["Content-Length"] = "0"
            writeHead(output, 416, "Range Not Satisfiable", responseHeaders)
            return
        }

        if (range != null) {
            val (start, end) = range
            val length = end - start + 1
            responseHeaders["Content-Range"] = "bytes $start-$end/$size"
            responseHeaders["Content-Length"] = length.toString()
            writeHead(output, 206, "Partial Content", responseHeaders)
            if (headOnly) return
            val stream = file.open?.invoke() ?: return
            stream.use { input ->
                skipFully(input, start)
                copyN(input, output, length)
            }
            return
        }

        responseHeaders["Content-Length"] = size.toString()
        writeHead(output, 200, "OK", responseHeaders)
        if (headOnly) return
        val stream = file.open?.invoke() ?: return
        stream.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
            }
        }
    }

    private data class ByteRange(val start: Long, val end: Long)

    private fun parseRange(header: String?, size: Long): ByteRange? {
        if (header.isNullOrBlank() || size <= 0) return null
        if (!header.startsWith("bytes=")) return null
        val spec = header.removePrefix("bytes=").substringBefore(',').trim()
        val startPart = spec.substringBefore('-').trim()
        val endPart = spec.substringAfter('-', "").trim()
        if (startPart.isEmpty() && endPart.isEmpty()) return null
        return try {
            if (startPart.isEmpty()) {
                val suffix = endPart.toLong()
                if (suffix <= 0) return ByteRange(-1, -1)
                val start = (size - suffix).coerceAtLeast(0)
                ByteRange(start, size - 1)
            } else {
                val start = startPart.toLong()
                val end = if (endPart.isEmpty()) size - 1 else endPart.toLong().coerceAtMost(size - 1)
                if (start < 0 || start >= size || end < start) ByteRange(-1, -1) else ByteRange(start, end)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun skipFully(input: java.io.InputStream, count: Long) {
        var remaining = count
        val junk = ByteArray(16 * 1024)
        while (remaining > 0) {
            val read = input.read(junk, 0, minOf(junk.size.toLong(), remaining).toInt())
            if (read <= 0) break
            remaining -= read
        }
    }

    private fun copyN(input: java.io.InputStream, output: java.io.OutputStream, count: Long) {
        var remaining = count
        val buffer = ByteArray(64 * 1024)
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read <= 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun notFound(output: java.io.OutputStream, rel: String) {
        missing.add(rel.ifEmpty { "/" })
        val escaped = escapeHtml("/$rel")
        val html = pageShell(
            "No encontrado",
            "<h1>404</h1><p class=\"lead\">No existe <code>$escaped</code> dentro de esta carpeta.</p>" +
                "<p><a href=\"./\">Volver al índice</a></p>" +
                "<p class=\"hint\">Si el archivo está fuera de la carpeta abierta, ábrela completa con Página.</p>"
        )
        sendHtml(output, 404, html)
    }

    private fun serveListing(output: java.io.OutputStream, rel: String, headOnly: Boolean) {
        val entries = root.children(rel) ?: emptyList()
        val title = if (rel.isEmpty()) root.label else rel.substringAfterLast('/')
        val crumbs = buildString {
            append(escapeHtml(root.label))
            rel.split('/').filter { it.isNotEmpty() }.forEach { part ->
                append(" <span>/</span> ")
                append(escapeHtml(part))
            }
        }
        val rows = StringBuilder()
        if (rel.isNotEmpty()) {
            rows.append("<a class=\"row\" href=\"../\"><span class=\"ic\">↑</span><span class=\"nm\">..</span><span class=\"sz\"></span></a>")
        }
        for (entry in entries) {
            val href = encodeSegment(entry.name) + if (entry.isDirectory) "/" else ""
            val icon = if (entry.isDirectory) "▸" else if (Mime.isHtml(entry.name, null)) "◧" else "·"
            val size = if (entry.isDirectory) "" else human(entry.size)
            rows.append("<a class=\"row\" href=\"").append(href).append("\">")
                .append("<span class=\"ic\">").append(icon).append("</span>")
                .append("<span class=\"nm\">").append(escapeHtml(entry.name)).append("</span>")
                .append("<span class=\"sz\">").append(size).append("</span></a>")
        }
        val body = """
            <header><div class="eyebrow">Índice de carpeta</div><h1>${escapeHtml(title)}</h1><div class="crumbs">$crumbs</div></header>
            <input id="f" placeholder="Filtrar archivos…" autocomplete="off" spellcheck="false">
            <div class="rows" id="rows">$rows</div>
            <footer>Servido por Página · solo en este dispositivo</footer>
            <script>
            (function(){
              var f=document.getElementById('f');
              var rows=document.getElementById('rows');
              f.addEventListener('input',function(){
                var q=f.value.toLowerCase();
                Array.prototype.forEach.call(rows.children,function(r){
                  var n=r.querySelector('.nm');
                  r.style.display=(!q||n.textContent.toLowerCase().indexOf(q)>=0)?'':'none';
                });
              });
            })();
            </script>
        """.trimIndent()
        sendHtml(output, 200, pageShell(title, body))
    }

    private fun pageShell(title: String, body: String): String = """
        <!doctype html>
        <html lang="es"><head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
        <meta name="color-scheme" content="dark light">
        <title>${escapeHtml(title)}</title>
        <style>
          :root{color-scheme:dark light;--bg:#0a0b0d;--fg:#eceef2;--muted:#969eaa;--line:#242832;--accent:#8fa8ff;--card:#15181e}
          @media (prefers-color-scheme:light){:root{--bg:#f7f6f2;--fg:#14161a;--muted:#6d727b;--line:#e3e2da;--accent:#3659e8;--card:#ffffff}}
          *{box-sizing:border-box}
          body{margin:0;background:var(--bg);color:var(--fg);font:15px/1.5 -apple-system,system-ui,"Segoe UI",Roboto,sans-serif;padding:28px 20px 40px;max-width:760px;margin:0 auto;-webkit-text-size-adjust:100%}
          .eyebrow{font-size:11px;letter-spacing:.16em;text-transform:uppercase;color:var(--muted);margin-bottom:6px}
          h1{font-size:26px;line-height:1.2;margin:0 0 10px;letter-spacing:-.02em}
          code{font-family:ui-monospace,monospace;background:var(--card);border:1px solid var(--line);border-radius:8px;padding:2px 6px;font-size:13px;word-break:break-all}
          .crumbs{font-size:13px;color:var(--muted);overflow-wrap:anywhere}
          .crumbs a{color:var(--muted);text-decoration:none}
          .crumbs a:hover{color:var(--accent)}
          .crumbs span{opacity:.5}
          input{width:100%;margin:22px 0 10px;background:var(--card);border:1px solid var(--line);color:var(--fg);border-radius:12px;padding:12px 14px;font-size:15px;outline:none}
          input:focus{border-color:var(--accent)}
          .rows{border:1px solid var(--line);border-radius:14px;overflow:hidden;background:var(--card)}
          .row{display:flex;align-items:center;gap:12px;padding:12px 14px;text-decoration:none;color:var(--fg);border-bottom:1px solid var(--line)}
          .row:last-child{border-bottom:0}
          .row:active{background:rgba(127,127,127,.12)}
          .ic{width:18px;text-align:center;color:var(--accent);flex:none}
          .nm{flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
          .sz{font-size:12px;color:var(--muted);font-variant-numeric:tabular-nums}
          footer{margin-top:26px;font-size:12px;color:var(--muted)}
          .lead{font-size:16px;color:var(--muted);line-height:1.65}
          .hint{font-size:13px;color:var(--muted);margin-top:26px}
          a{color:var(--accent)}
        </style></head>
        <body>$body</body></html>
    """.trimIndent()

    private fun sendHtml(output: java.io.OutputStream, code: Int, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val headers = LinkedHashMap<String, String>()
        headers["Content-Type"] = "text/html; charset=UTF-8"
        headers["Content-Length"] = bytes.size.toString()
        headers["Cache-Control"] = "no-store"
        writeHead(output, code, if (code == 200) "OK" else "Error", headers)
        output.write(bytes)
    }

    private fun sendText(output: java.io.OutputStream, code: Int, title: String, message: String) {
        sendHtml(output, code, pageShell(title, "<h1>${escapeHtml(title)}</h1><p class=\"lead\">${escapeHtml(message)}</p>"))
    }

    private fun redirect(output: java.io.OutputStream, location: String) {
        val headers = LinkedHashMap<String, String>()
        headers["Location"] = location
        headers["Content-Length"] = "0"
        writeHead(output, 301, "Moved Permanently", headers)
    }

    private fun writeHead(
        output: java.io.OutputStream,
        code: Int,
        status: String,
        headers: Map<String, String>
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(code).append(' ').append(status).append("\r\n")
        for ((key, value) in headers) {
            if (value.contains('\r') || value.contains('\n')) continue
            sb.append(key).append(": ").append(value).append("\r\n")
        }
        sb.append("Connection: close\r\n\r\n")
        output.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
    }

    private fun readHeaders(input: java.io.InputStream): Map<String, String> {
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val index = line.indexOf(':')
            if (index > 0) {
                val key = line.substring(0, index).trim().lowercase()
                val value = line.substring(index + 1).trim()
                if (key.isNotEmpty()) headers.putIfAbsent(key, value)
            }
        }
        return headers
    }

    private fun readLine(input: java.io.InputStream): String? {
        val builder = StringBuilder()
        var value = input.read()
        if (value == -1) return null
        while (value != -1 && value != '\n'.code) {
            if (value != '\r'.code) builder.append(value.toChar())
            value = input.read()
        }
        return builder.toString()
    }

    private fun decodePath(raw: String): String = try {
        java.net.URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        raw
    }

    private fun encodeSegment(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun human(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
        else -> String.format(java.util.Locale.US, "%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0)
    }

    override fun close() {
        closed = true
        runCatching { socket.close() }
        runCatching { executor.shutdownNow() }
        acceptor.interrupt()
    }
}
