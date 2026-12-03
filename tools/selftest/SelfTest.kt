package selftest

import dev.pagina.html.core.Archives
import dev.pagina.html.core.CharsetSniffer
import dev.pagina.html.core.FileRoot
import dev.pagina.html.core.Inspector
import dev.pagina.html.core.LocalServer
import dev.pagina.html.core.Mime
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private var failures = 0

private fun check(name: String, condition: Boolean, detail: String = "") {
    if (condition) {
        println("ok   $name")
    } else {
        failures++
        println("FAIL $name ${detail}")
    }
}

private fun request(
    url: String,
    headers: Map<String, String> = emptyMap(),
    method: String = "GET"
): Triple<Int, ByteArray, Map<String, List<String>>> {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.requestMethod = method
    connection.connectTimeout = 4000
    connection.readTimeout = 4000
    connection.instanceFollowRedirects = false
    connection.setRequestProperty("Host", "127.0.0.1:${URL(url).port}")
    headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
    val code = connection.responseCode
    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
    val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
    val responseHeaders = connection.headerFields
    connection.disconnect()
    return Triple(code, bytes, responseHeaders)
}

fun main() {
    val base = File(System.getProperty("java.io.tmpdir"), "pagina-selftest-${System.currentTimeMillis()}")
    base.mkdirs()
    base.resolve("assets").mkdirs()
    base.resolve("index.html").writeText(
        """
        <!doctype html><html><head><meta charset="utf-8"><title>Hola Página</title>
        <link rel="stylesheet" href="styles.css">
        <script type="module" src="app.js"></script></head>
        <body><h1>Prueba</h1><img src="assets/logo.png"><img src="missing.png">
        <script>fetch('data.json')</script></body></html>
        """.trimIndent()
    )
    base.resolve("styles.css").writeText("body{background:#fff}")
    base.resolve("app.js").writeText("export const x = 1;")
    base.resolve("data.json").writeText("""{"ok":true}""")
    base.resolve("assets/logo.png").writeBytes(ByteArray(64) { (it % 256).toByte() })
    base.resolve("big.bin").writeBytes(ByteArray(4096) { it.toByte() })

    val root = FileRoot(base)
    val inspection = Inspector.inspect(root, "index.html")
    check("título detectado", inspection.title == "Hola Página", inspection.title ?: "null")
    check("charset UTF-8", inspection.charset == "UTF-8", inspection.charset)
    check("necesita servidor", inspection.needsServer, inspection.reasons.toString())
    check("detecta módulos", inspection.features.contains("módulos ES"), inspection.features.toString())
    check("detecta fetch", inspection.features.contains("fetch/XHR"), inspection.features.toString())
    check("detecta faltante", inspection.missing.contains("missing.png"), inspection.missing.toString())
    check("archivos contados", inspection.fileCount >= 6, inspection.fileCount.toString())

    check("MIME html", Mime.of("a.html") == "text/html")
    check("MIME wasm", Mime.of("a.WASM") == "application/wasm")
    check("charset iso", CharsetSniffer.detect("<meta charset=iso-8859-1>".toByteArray()) == "windows-1252")

    val zip = File(base.parentFile, "fixture-${System.nanoTime()}.zip")
    base.resolve("sub").mkdirs()
    base.resolve("sub/nested.txt").writeText("nested")
    check("zip crear", Archives.zipDirectory(base, zip))
    val unzip = File(base.parentFile, "fixture-unzip-${System.nanoTime()}")
    check("zip extraer", Archives.extract(zip, unzip))
    check("zip contenido", File(unzip, "sub/nested.txt").readText() == "nested")

    val server = LocalServer(root, "index.html")
    try {
        val page = server.pageUrl()
        check("url con token", page.contains("/s/${server.token}/index.html"), page)
        val (code, body, headers) = request(page)
        check("GET página 200", code == 200, code.toString())
        check("título en HTML", String(body).contains("Hola Página"))
        check("content-type html", headers["Content-Type"]?.firstOrNull()?.startsWith("text/html") == true,
            headers["Content-Type"].toString())
        check("accept-ranges", headers["Accept-Ranges"]?.firstOrNull() == "bytes")

        val css = request(server.urlFor("styles.css"))
        check("GET css 200", css.first == 200)
        check("MIME css", css.third["Content-Type"]?.firstOrNull()?.startsWith("text/css") == true)

        val denied = request("http://127.0.0.1:${server.port}/index.html")
        check("sin token 403", denied.first == 403, denied.first.toString())

        val range = request(server.urlFor("big.bin"), mapOf("Range" to "bytes=10-19"))
        check("range 206", range.first == 206, range.first.toString())
        check("range 10 bytes", range.second.size == 10, range.second.size.toString())
        check("range content", range.second.contentEquals(ByteArray(10) { (it + 10).toByte() }))

        val suffix = request(server.urlFor("big.bin"), mapOf("Range" to "bytes=-5"))
        check("range sufijo", suffix.first == 206 && suffix.second.size == 5)

        val badRange = request(server.urlFor("big.bin"), mapOf("Range" to "bytes=99999-"))
        check("range inválido 416", badRange.first == 416, badRange.first.toString())

        val missing = request(server.urlFor("no-existe.html"))
        check("404", missing.first == 404)
        check("404 registrado", server.missing.contains("no-existe.html"))

        val traversal = request("http://127.0.0.1:${server.port}/s/${server.token}/../etc/passwd")
        check("traversal bloqueado", traversal.first == 404 || traversal.first == 403, traversal.first.toString())

        val listing = request("http://127.0.0.1:${server.port}/s/${server.token}/")
        check("listado 200", listing.first == 200)
        check("listado muestra carpeta", String(listing.second).contains("assets"))

        val head = request(page, method = "HEAD")
        check("HEAD 200", head.first == 200)
        check("HEAD sin cuerpo", head.second.isEmpty())
    } finally {
        server.close()
    }

    val closed = try {
        request("http://127.0.0.1:${server.port}/").first
    } catch (_: Exception) {
        -1
    }
    check("servidor cerrado", closed == -1, closed.toString())

    base.deleteRecursively()
    unzip.deleteRecursively()
    zip.delete()
    println(if (failures == 0) "TODO OK" else "$failures FALLOS")
    if (failures > 0) kotlin.system.exitProcess(1)
}
