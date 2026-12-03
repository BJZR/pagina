package dev.pagina.html.core

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.InputStream

/** Archivo o carpeta que un servidor/visor puede leer, venga de disco o de SAF. */
data class WebFile(
    val name: String,
    val rel: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val open: (() -> InputStream?)? = null
)

interface WebRoot {
    val label: String
    fun find(rel: String): WebFile?
    fun children(rel: String): List<WebFile>?
    fun stats(): Pair<Int, Long>
}

class FileRoot(dir: File) : WebRoot {
    private val base: File = dir.canonicalFile
    val directory: File get() = base

    override val label: String = when {
        base.name.isNotBlank() -> base.name
        else -> base.path
    }

    override fun find(rel: String): WebFile? {
        val clean = rel.trim('/')
        val file = if (clean.isEmpty()) base else File(base, clean)
        val canonical = try {
            file.canonicalFile
        } catch (_: Exception) {
            return null
        }
        if (canonical != base && !canonical.path.startsWith(base.path + File.separator)) return null
        if (!canonical.exists()) return null
        return WebFile(
            name = if (clean.isEmpty()) label else canonical.name,
            rel = clean,
            isDirectory = canonical.isDirectory,
            size = if (canonical.isDirectory) 0L else canonical.length(),
            lastModified = canonical.lastModified(),
            open = if (canonical.isDirectory) null else ({ runCatching { canonical.inputStream() }.getOrNull() })
        )
    }

    override fun children(rel: String): List<WebFile>? {
        val clean = rel.trim('/')
        val dir = if (clean.isEmpty()) base else File(base, clean)
        if (!dir.isDirectory) return null
        val entries = dir.listFiles() ?: return emptyList()
        return entries
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            .map { entry ->
                val childRel = if (clean.isEmpty()) entry.name else "$clean/${entry.name}"
                WebFile(
                    name = entry.name,
                    rel = childRel,
                    isDirectory = entry.isDirectory,
                    size = if (entry.isDirectory) 0L else entry.length(),
                    lastModified = entry.lastModified(),
                    open = if (entry.isDirectory) null else ({ runCatching { entry.inputStream() }.getOrNull() })
                )
            }
    }

    override fun stats(): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        val stack = ArrayDeque<File>()
        stack.add(base)
        while (stack.isNotEmpty() && count < 8000) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    stack.add(child)
                } else {
                    count++
                    bytes += child.length()
                    if (count >= 8000) break
                }
            }
        }
        return count to bytes
    }
}

/**
 * Raíz respaldada por un árbol SAF (DocumentsProvider). Indexa el árbol una
 * vez en memoria y sirve los archivos sin copiarlos: los cambios se ven al
 * recargar, igual que en un escritorio.
 */
class SafRoot(context: Context, val treeUri: Uri) : WebRoot {

    private data class Doc(
        val rel: String,
        val name: String,
        val uri: Uri,
        val size: Long,
        val modified: Long
    )

    private val resolver = context.contentResolver
    private val docs = LinkedHashMap<String, Doc>()
    private val dirs = LinkedHashSet<String>()
    private var totalBytes = 0L
    private var loaded = false

    override var label: String = "Carpeta"
        private set

    var entryPath: String = ""
        private set

    fun load(): SafRoot {
        if (loaded) return this
        loaded = true
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return this
        }
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        label = queryName(rootUri) ?: "Carpeta"
        walk(rootDocId, "", 0)
        entryPath = pickEntry()
        return this
    }

    private fun walk(parentDocId: String, parentRel: String, depth: Int) {
        if (depth > 14 || docs.size >= 12000) return
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        } catch (_: Exception) {
            return
        }
        val cursor = try {
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                ),
                null, null, null
            )
        } catch (_: Exception) {
            null
        } ?: return

        try {
            cursor.use { c ->
                val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modifiedCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                if (idCol < 0 || nameCol < 0) return
                while (c.moveToNext() && docs.size < 12000) {
                    val docId = c.getString(idCol) ?: continue
                    val rawName = c.getString(nameCol) ?: continue
                    val mime = if (mimeCol >= 0) c.getString(mimeCol) else null
                    val name = safeName(rawName)
                    if (name.isEmpty()) continue
                    val rel = if (parentRel.isEmpty()) name else "$parentRel/$name"
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    if (isDir) {
                        if (dirs.add(rel) && depth < 14) walk(docId, rel, depth + 1)
                    } else {
                        if (docs.containsKey(rel)) continue
                        val size = if (sizeCol >= 0 && !c.isNull(sizeCol)) c.getLong(sizeCol) else 0L
                        val modified = if (modifiedCol >= 0 && !c.isNull(modifiedCol)) c.getLong(modifiedCol) else 0L
                        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        docs[rel] = Doc(rel, name, uri, size, modified)
                        totalBytes += size
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun queryName(uri: Uri): String? = try {
        resolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    private fun pickEntry(): String {
        val preferred = listOf("index.html", "index.htm", "index.xhtml", "default.html", "home.html")
        for (name in preferred) {
            if (docs.containsKey(name)) return name
        }
        val html = docs.keys.filter { key ->
            val lower = key.lowercase()
            lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".xhtml")
        }.sortedWith(compareBy<String>({ it.count { ch -> ch == '/' } }, { it.length }))
        return html.firstOrNull() ?: ""
    }

    override fun find(rel: String): WebFile? {
        val clean = rel.trim('/')
        if (clean.isEmpty()) {
            return WebFile(label, "", true, 0, 0, null)
        }
        val doc = docs[clean]
        if (doc != null) {
            return WebFile(
                name = doc.name,
                rel = clean,
                isDirectory = false,
                size = doc.size,
                lastModified = doc.modified,
                open = ({ runCatching { resolver.openInputStream(doc.uri) }.getOrNull() })
            )
        }
        if (dirs.contains(clean)) {
            return WebFile(
                name = clean.substringAfterLast('/'),
                rel = clean,
                isDirectory = true,
                size = 0,
                lastModified = 0,
                open = null
            )
        }
        return null
    }

    override fun children(rel: String): List<WebFile>? {
        val clean = rel.trim('/')
        if (!clean.isEmpty() && !dirs.contains(clean)) return null
        val prefix = if (clean.isEmpty()) "" else "$clean/"
        val result = ArrayList<WebFile>()
        for (dir in dirs) {
            if (!dir.startsWith(prefix)) continue
            val rest = dir.substring(prefix.length)
            if (rest.isNotEmpty() && !rest.contains('/')) {
                result += WebFile(rest, dir, true, 0, 0, null)
            }
        }
        for (doc in docs.values) {
            if (!doc.rel.startsWith(prefix)) continue
            val rest = doc.rel.substring(prefix.length)
            if (rest.isNotEmpty() && !rest.contains('/')) {
                result += WebFile(doc.name, doc.rel, false, doc.size, doc.modified) {
                    runCatching { resolver.openInputStream(doc.uri) }.getOrNull()
                }
            }
        }
        return result.sortedWith(compareBy<WebFile>({ !it.isDirectory }, { it.name.lowercase() }))
    }

    override fun stats(): Pair<Int, Long> = docs.size to totalBytes

    companion object {
        fun safeName(name: String): String =
            name.replace('/', '_').replace('\\', '_').replace("\u0000", "").trim().ifEmpty { "archivo" }
    }
}
