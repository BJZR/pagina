package dev.pagina.html.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Recent(
    val kind: String,
    val title: String,
    val detail: String,
    val path: String,
    val entry: String,
    val time: Long
)

class Recents(context: Context) {

    private val file = File(context.filesDir, "recents.json")
    private val items = ArrayList<Recent>()

    init {
        load()
    }

    fun all(): List<Recent> = items.toList()

    fun add(recent: Recent) {
        items.removeAll { it.kind == recent.kind && it.path == recent.path && it.entry == recent.entry }
        items.add(0, recent)
        while (items.size > 12) items.removeAt(items.size - 1)
        save()
    }

    fun remove(recent: Recent) {
        items.removeAll { it.kind == recent.kind && it.path == recent.path && it.entry == recent.entry }
        save()
    }

    fun clear() {
        items.clear()
        save()
    }

    private fun load() {
        try {
            if (!file.exists()) return
            val array = JSONArray(file.readText())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                items.add(
                    Recent(
                        kind = obj.optString("kind", "file"),
                        title = obj.optString("title", "Página"),
                        detail = obj.optString("detail", ""),
                        path = obj.optString("path", ""),
                        entry = obj.optString("entry", ""),
                        time = obj.optLong("time", 0)
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun save() {
        try {
            val array = JSONArray()
            for (item in items) {
                array.put(
                    JSONObject()
                        .put("kind", item.kind)
                        .put("title", item.title)
                        .put("detail", item.detail)
                        .put("path", item.path)
                        .put("entry", item.entry)
                        .put("time", item.time)
                )
            }
            file.writeText(array.toString())
        } catch (_: Exception) {
        }
    }
}
