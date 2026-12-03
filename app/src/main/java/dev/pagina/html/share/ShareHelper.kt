package dev.pagina.html.share

import android.content.Context
import android.net.Uri
import dev.pagina.html.core.Archives
import dev.pagina.html.core.FileRoot
import dev.pagina.html.core.Mime
import dev.pagina.html.core.PageSource
import java.io.File

data class SharePayload(val uri: Uri, val mime: String, val label: String, val text: String? = null)

object ShareHelper {

    fun forSource(context: Context, source: PageSource): SharePayload? {
        if (source is PageSource.Remote) {
            return SharePayload(
                uri = Uri.parse(source.url),
                mime = "text/plain",
                label = source.displayName,
                text = source.url
            )
        }
        val local = source as? PageSource.Local ?: return null
        val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
        clean(shareDir)
        val root = local.root
        val entry = if (local.entryRel.isNotBlank()) root.find(local.entryRel) else null

        if (root is FileRoot) {
            val stats = root.stats()
            if (entry != null && !entry.isDirectory && stats.first <= 1) {
                val dest = File(shareDir, safe(local.entryRel.substringAfterLast('/')))
                entry.open?.invoke()?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output, 128 * 1024) }
                }
                return payload(context, dest)
            }
            val dirName = root.directory.name.ifBlank { "pagina" }
            val zip = File(shareDir, "${safe(dirName)}.zip")
            if (Archives.zipDirectory(root.directory, zip)) {
                return payload(context, zip, "Carpeta · $dirName")
            }
        }

        if (entry != null && !entry.isDirectory) {
            val dest = File(shareDir, safe(entry.name))
            entry.open?.invoke()?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output, 128 * 1024) }
            }
            return payload(context, dest)
        }
        return null
    }

    private fun payload(context: Context, file: File, label: String = file.name): SharePayload {
        val uri = Uri.parse("content://${context.packageName}.share/share/${Uri.encode(file.name)}")
        return SharePayload(uri, Mime.of(file.name), label)
    }

    private fun clean(dir: File) {
        try {
            val cutoff = System.currentTimeMillis() - 60 * 60 * 1000
            dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.deleteRecursively() }
        } catch (_: Exception) {
        }
    }

    private fun safe(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "pagina.html" }
}
