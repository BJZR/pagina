package dev.pagina.html.core

import java.nio.charset.Charset
import java.util.Locale

data class Inspection(
    val title: String?,
    val charset: String,
    val htmlBytes: Long,
    val fileCount: Int,
    val totalBytes: Long,
    val refCount: Int,
    val remoteRefs: Int,
    val missing: List<String>,
    val absoluteRefs: Int,
    val needsServer: Boolean,
    val reasons: List<String>,
    val features: List<String>,
    val isDirectory: Boolean,
    val hasInlineScripts: Boolean
)

/**
 * Analiza el HTML antes de mostrarlo para decidir cómo servirlo y avisar de
 * recursos rotos. Es deliberadamente ligero: regex + heurísticas, sin parser.
 */
object Inspector {

    private val titleRegex = Regex("(?is)<title[^>]*>(.*?)</title>")
    private val attrRegex = Regex(
        "(?i)(?:src|href|poster|data-src|data-href|action)\\s*=\\s*[\"']([^\"']{1,600})[\"']"
    )
    private val cssUrlRegex = Regex("(?i)url\\(\\s*[\"']?([^\"')]{1,600})")
    private val moduleRegex = Regex("(?i)type\\s*=\\s*[\"']?module")
    private val fetchRegex = Regex("(?i)\\bfetch\\s*\\(")
    private val xhrRegex = Regex("(?i)XMLHttpRequest")
    private val workerRegex = Regex("(?i)new\\s+Worker|navigator\\.serviceWorker|importScripts")
    private val baseTagRegex = Regex("(?i)<base\\b")
    private val wasmRegex = Regex("(?i)\\.wasm\\b|WebAssembly")
    private val importMapRegex = Regex("(?i)type\\s*=\\s*[\"']?importmap")
    private val importRegex = Regex("(?im)^\\s*import\\s+[\\w{*'\"]")
    private val scriptRegex = Regex("(?i)<script\\b")
    private val inlineScriptRegex = Regex("(?is)<script\\b(?![^>]*\\bsrc=)[^>]*>.*?</script>")
    private val formRegex = Regex("(?i)<form\\b")
    private val canvasRegex = Regex("(?i)<canvas\\b")
    private val mediaRegex = Regex("(?i)<(video|audio)\\b")
    private val iframeRegex = Regex("(?i)<iframe\\b")
    private val svgRegex = Regex("(?i)<svg\\b")
    private val storageRegex = Regex("(?i)localStorage|sessionStorage|indexedDB")
    private val socketRegex = Regex("(?i)new\\s+WebSocket")
    private val pwaRegex = Regex("(?i)rel\\s*=\\s*[\"']?manifest|serviceWorker")
    private val remoteRegex = Regex("(?i)^(https?:)?//")

    fun inspect(root: WebRoot, entryRel: String): Inspection {
        val stats = root.stats()
        val entry = if (entryRel.isBlank()) null else root.find(entryRel)

        if (entry == null || entry.isDirectory) {
            return Inspection(
                title = null,
                charset = "—",
                htmlBytes = 0,
                fileCount = stats.first,
                totalBytes = stats.second,
                refCount = 0,
                remoteRefs = 0,
                missing = emptyList(),
                absoluteRefs = 0,
                needsServer = false,
                reasons = emptyList(),
                features = emptyList(),
                isDirectory = true,
                hasInlineScripts = false
            )
        }

        val bytes = try {
            entry.open?.invoke()?.use { CharsetSniffer.readUpTo(it, 4 * 1024 * 1024) } ?: ByteArray(0)
        } catch (_: Exception) {
            ByteArray(0)
        }
        val charsetName = CharsetSniffer.detect(bytes)
        val charset = try {
            Charset.forName(charsetName)
        } catch (_: Exception) {
            Charsets.UTF_8
        }
        val html = try {
            String(bytes, charset)
        } catch (_: Exception) {
            String(bytes, Charsets.UTF_8)
        }

        val title = titleRegex.find(html)?.groupValues?.getOrNull(1)
            ?.let { decodeEntities(it.trim()) }
            ?.takeIf { it.isNotBlank() }

        val refs = LinkedHashSet<String>()
        attrRegex.findAll(html).forEach { refs.add(it.groupValues[1].trim()) }
        cssUrlRegex.findAll(html).forEach { refs.add(it.groupValues[1].trim()) }

        val baseRel = entryRel.substringBeforeLast('/', "")
        val missing = ArrayList<String>()
        var localRefs = 0
        var remoteRefs = 0
        var absoluteRefs = 0

        for (rawRef in refs) {
            if (rawRef.isEmpty()) continue
            if (rawRef.startsWith("#")) continue
            if (remoteRegex.containsMatchIn(rawRef)) {
                remoteRefs++
                continue
            }
            val lower = rawRef.lowercase(Locale.US)
            if (lower.startsWith("data:") || lower.startsWith("mailto:") || lower.startsWith("tel:") ||
                lower.startsWith("javascript:") || lower.startsWith("blob:") || lower.startsWith("about:") ||
                lower.startsWith("content:") || lower.startsWith("file:") || lower.startsWith("sms:") ||
                lower.startsWith("ftp:") || lower.startsWith("market:") || lower.startsWith("intent:") ||
                lower.startsWith("android-app:") || lower.startsWith("{{") || lower.startsWith("${'$'}{")
            ) {
                continue
            }
            val clean = rawRef.substringBefore('#').substringBefore('?').trim()
            if (clean.isEmpty()) continue
            val decoded = CharsetSniffer.decodeRef(clean)
            if (decoded.startsWith("/")) {
                absoluteRefs++
                continue
            }
            localRefs++
            val resolved = resolve(baseRel, decoded)
            if (resolved != null && root.find(resolved) == null && missing.size < 60) {
                missing.add(decoded)
            }
        }

        val reasons = ArrayList<String>()
        if (moduleRegex.containsMatchIn(html) || importRegex.containsMatchIn(html)) reasons.add("módulos ES")
        if (fetchRegex.containsMatchIn(html) || xhrRegex.containsMatchIn(html)) reasons.add("fetch/XHR local")
        if (workerRegex.containsMatchIn(html)) reasons.add("web workers")
        if (absoluteRefs > 0) reasons.add("rutas absolutas")
        if (baseTagRegex.containsMatchIn(html)) reasons.add("etiqueta <base>")
        if (wasmRegex.containsMatchIn(html)) reasons.add("WebAssembly")
        if (importMapRegex.containsMatchIn(html)) reasons.add("import maps")

        val features = ArrayList<String>()
        if (moduleRegex.containsMatchIn(html)) features.add("módulos ES")
        if (fetchRegex.containsMatchIn(html) || xhrRegex.containsMatchIn(html)) features.add("fetch/XHR")
        if (workerRegex.containsMatchIn(html)) features.add("workers")
        if (formRegex.containsMatchIn(html)) features.add("formularios")
        if (canvasRegex.containsMatchIn(html)) features.add("canvas")
        if (mediaRegex.containsMatchIn(html)) features.add("audio/vídeo")
        if (iframeRegex.containsMatchIn(html)) features.add("marcos")
        if (svgRegex.containsMatchIn(html)) features.add("SVG")
        if (storageRegex.containsMatchIn(html)) features.add("almacenamiento")
        if (socketRegex.containsMatchIn(html)) features.add("WebSocket")
        if (pwaRegex.containsMatchIn(html)) features.add("PWA")
        if (wasmRegex.containsMatchIn(html)) features.add("WebAssembly")

        return Inspection(
            title = title,
            charset = charsetName,
            htmlBytes = entry.size,
            fileCount = stats.first,
            totalBytes = stats.second,
            refCount = localRefs + remoteRefs,
            remoteRefs = remoteRefs,
            missing = missing.distinct(),
            absoluteRefs = absoluteRefs,
            needsServer = reasons.isNotEmpty(),
            reasons = reasons,
            features = features,
            isDirectory = false,
            hasInlineScripts = inlineScriptRegex.containsMatchIn(html) || scriptRegex.containsMatchIn(html)
        )
    }

    private fun resolve(baseRel: String, ref: String): String? {
        val stack = ArrayList<String>()
        if (baseRel.isNotEmpty()) stack.addAll(baseRel.split('/').filter { it.isNotEmpty() })
        for (segment in ref.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> {
                    if (stack.isEmpty()) return null
                    stack.removeAt(stack.size - 1)
                }
                else -> stack.add(segment)
            }
        }
        return stack.joinToString("/")
    }

    fun decodeEntities(value: String): String = value
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
}
