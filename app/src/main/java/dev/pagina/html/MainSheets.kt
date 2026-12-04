package dev.pagina.html

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import dev.pagina.html.core.CharsetSniffer
import dev.pagina.html.core.PageSource
import dev.pagina.html.core.Recent
import dev.pagina.html.core.ResolveException
import dev.pagina.html.share.ShareHelper
import dev.pagina.html.ui.Faces
import dev.pagina.html.ui.Palette
import dev.pagina.html.ui.actionRow
import dev.pagina.html.ui.borderlessRipple
import dev.pagina.html.ui.cardBlock
import dev.pagina.html.ui.dp
import dev.pagina.html.ui.label
import dev.pagina.html.ui.roundRect
import dev.pagina.html.ui.segmented
import dev.pagina.html.ui.space
import dev.pagina.html.ui.switchRow
import dev.pagina.html.ui.textView
import dev.pagina.html.ui.withAlpha
import dev.pagina.html.web.PageScripts
import org.json.JSONTokener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- acciones

fun MainActivity.openActions() {
    val local = source as? PageSource.Local
    val remote = source as? PageSource.Remote
    val subtitle = when {
        remote != null -> remote.url
        server != null -> "Servida en 127.0.0.1:${server?.port} · enlace privado"
        local != null -> local.display
        else -> null
    }
    var close: (() -> Unit)? = null
    val dialog = sheets.show(pageTitle ?: "Página", subtitle) { body ->
        val dismiss = {
            close?.invoke()
        }
        body.addView(actionRow(
            R.drawable.ic_search, "Buscar en la página",
            "Encuentra texto dentro de la página", palette
        ) {
            dismiss()
            showFind()
        })
        body.addView(actionRow(
            R.drawable.ic_reader, "Modo lector",
            "Solo el texto, sin distracciones", palette,
            trailing = if (reading) "activo" else null
        ) {
            dismiss()
            toggleReader()
        })
        body.addView(actionRow(
            R.drawable.ic_dark, "Modo oscuro de la página",
            "Invierte páginas claras cuando la app es oscura", palette,
            trailing = when {
                darkOverride == true -> "forzado"
                darkOverride == false -> "no"
                prefs.pageDark == "on" -> "siempre"
                prefs.pageDark == "off" -> "nunca"
                else -> "auto"
            }
        ) {
            dismiss()
            toggleDark()
        })
        body.addView(actionRow(
            R.drawable.ic_code, "Ver código fuente",
            "HTML tal y como está en disco", palette
        ) {
            dismiss()
            openSource()
        })
        body.addView(actionRow(
            R.drawable.ic_info, "Consola y errores",
            "Mensajes capturados de la página", palette,
            trailing = if (logs.isEmpty()) null else "${logs.size}"
        ) {
            dismiss()
            openConsole()
        })
        body.addView(actionRow(
            R.drawable.ic_share, "Compartir",
            if (local != null && local.entryRel.isNotBlank()) "HTML suelto o proyecto en ZIP" else "Enlace o página",
            palette
        ) {
            dismiss()
            shareCurrent()
        })
        body.addView(actionRow(
            R.drawable.ic_external, "Abrir en el navegador",
            if (remote != null) remote.url.substringAfter("://").take(46) else "Solo disponible para direcciones web",
            palette
        ) {
            dismiss()
            if (remote != null) openExternally(remote.url)
            else snack("Las páginas locales solo existen dentro de Página.")
        })
        body.addView(actionRow(
            R.drawable.ic_refresh, "Recargar página",
            "Vuelve a leer el archivo y sus recursos", palette
        ) {
            dismiss()
            reloadPage()
        })
        body.addView(actionRow(
            R.drawable.ic_file, "Detalles",
            "Origen, tamaño, codificación y recursos", palette
        ) {
            dismiss()
            openDetails()
        })
        body.addView(actionRow(
            R.drawable.ic_settings, "Ajustes",
            "Tema, servidor, zoom y privacidad", palette
        ) {
            dismiss()
            openSettings()
        })
        body.addView(space(6))
        body.addView(actionRow(
            R.drawable.ic_close, "Cerrar página",
            "Vuelve al inicio sin detener la app", palette
        ) {
            dismiss()
            closePage()
        })
    }
    close = { dialog.dismiss() }
}

fun MainActivity.closePage() {
    closeServer()
    web?.loadUrl("about:blank")
    source = null
    inspection = null
    pageUrl = null
    pageTitle = null
    reading = false
    darkOverride = null
    errorHost.visibility = View.GONE
    showHome()
}

// ---------------------------------------------------------------- detalles

fun MainActivity.openDetails() {
    val local = source as? PageSource.Local
    val remote = source as? PageSource.Remote
    val insp = inspection
    sheets.show("Detalles", pageTitle) { body ->
        body.addView(detailRow("Título", pageTitle ?: local?.displayName ?: "—", palette))
        body.addView(detailRow(
            "Origen",
            when {
                remote != null -> "Dirección web"
                local?.container == "zip" -> "Proyecto ZIP descomprimido"
                local?.container == "import" -> "Archivo importado"
                local?.container == "saf" -> "Carpeta del sistema (SAF)"
                local?.entryRel?.isBlank() == true -> "Carpeta local"
                else -> "Archivo local"
            },
            palette
        ))
        body.addView(detailRow(
            "Ruta",
            remote?.url ?: local?.display ?: "—",
            palette
        ))
        if (local != null) {
            body.addView(detailRow("Carpeta raíz", local.root.label, palette))
            body.addView(detailRow("Entrada", local.entryRel.ifBlank { "(índice)" }, palette, mono = true))
        }
        if (insp != null && !insp.isDirectory) {
            body.addView(detailRow("Tamaño del HTML", humanBytes(insp.htmlBytes), palette))
            body.addView(detailRow("Codificación", insp.charset, palette))
            body.addView(detailRow(
                "Proyecto",
                "${insp.fileCount} archivos · ${humanBytes(insp.totalBytes)}",
                palette
            ))
            body.addView(detailRow(
                "Recursos",
                "${insp.refCount} referencias · ${insp.remoteRefs} externas · ${insp.absoluteRefs} absolutas",
                palette
            ))
            if (insp.features.isNotEmpty()) {
                body.addView(detailRow("Detectado", insp.features.joinToString(" · "), palette))
            }
        }
        body.addView(detailRow(
            "Servidor",
            when {
                server != null -> "127.0.0.1:${server?.port}  (privado)"
                local != null -> "file:// directo"
                else -> "—"
            },
            palette,
            mono = server != null
        ))
        if (insp != null && insp.missing.isNotEmpty()) {
            body.addView(space(8))
            body.addView(textView("Recursos no encontrados", 13f, palette.danger, Faces.medium))
            val list = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundRect(palette.codeBg, 12f)
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            insp.missing.take(14).forEach { missing ->
                list.addView(textView("· $missing", 11.5f, palette.muted, Faces.mono).apply {
                    setPadding(0, dp(3), 0, dp(3))
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                })
            }
            if (insp.missing.size > 14) {
                list.addView(textView("y ${insp.missing.size - 14} más…", 11.5f, palette.muted))
            }
            body.addView(list, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = dp(8) })
            body.addView(textView(
                "Abre la carpeta completa para que Página pueda cargar estos archivos.",
                12f, palette.muted, Faces.sans, 1.35f
            ).apply { setPadding(0, dp(10), 0, 0) })
            body.addView(sheetAction("Abrir carpeta del proyecto", palette.raised, palette.text) {
                pickFolder()
            }.apply {
                setPadding(dp(14), dp(13), dp(14), dp(13))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).also { it.topMargin = dp(10) }
            })
        }
        if (server != null) {
            body.addView(space(16))
            body.addView(textView(
                "El enlace del servidor incluye un token privado: solo funciona mientras esta página está abierta en Página.",
                11.5f, palette.muted, Faces.sans, 1.35f
            ))
            body.addView(sheetAction("Copiar enlace del servidor", palette.raised, palette.text) {
                copyText(server?.pageUrl() ?: "", "Enlace copiado")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).also { it.topMargin = dp(10) }
            })
        }
        body.addView(space(14))
        body.addView(sheetAction("Compartir", palette.accent, palette.onAccent) {
            shareCurrent()
        })
    }
}

// ---------------------------------------------------------------- ajustes

fun MainActivity.openSettings() {
    val themes = listOf("Sistema", "Claro", "Oscuro")
    val themeValues = listOf("system", "light", "dark")
    val darkOptions = listOf("Auto", "Siempre", "Nunca")
    val darkValues = listOf("auto", "on", "off")
    val serveOptions = listOf("Auto", "Siempre", "Nunca")
    val serveValues = listOf("auto", "always", "never")

    var close: (() -> Unit)? = null
    val dialog = sheets.show("Ajustes", "Todo se guarda solo en este dispositivo") { body ->
        body.addView(label("Tema de la app", palette))
        body.addView(segmented(themes, themeValues.indexOf(prefs.theme).coerceAtLeast(0), palette) {
            prefs.theme = themeValues[it]
            recreate()
        })
        body.addView(space(20))

        body.addView(label("Oscuro en la página", palette))
        body.addView(segmented(darkOptions, darkValues.indexOf(prefs.pageDark).coerceAtLeast(0), palette) {
            prefs.pageDark = darkValues[it]
            applyPageDark()
        })
        body.addView(helpText("Auto invierte solo las páginas claras cuando el tema de la app es oscuro. Respeta imágenes y vídeo.", palette))
        body.addView(space(20))

        body.addView(label("Servidor local", palette))
        body.addView(segmented(serveOptions, serveValues.indexOf(prefs.serve).coerceAtLeast(0), palette) {
            prefs.serve = serveValues[it]
            snack("Se aplicará la próxima vez que abras una página.")
        })
        body.addView(helpText("Auto levanta un servidor privado solo si la página usa módulos ES, fetch, workers o rutas absolutas. Si no, abre el archivo directamente.", palette))
        body.addView(space(14))

        body.addView(switchRow(
            "JavaScript",
            "Desactivarlo recarga la página sin scripts",
            prefs.javaScript, palette
        ) { enabled ->
            prefs.javaScript = enabled
            web?.settings?.javaScriptEnabled = enabled
            web?.reload()
            snack(if (enabled) "JavaScript activado" else "JavaScript desactivado")
        })
        body.addView(switchRow(
            "Abrir enlaces externos fuera",
            "Los enlaces a otros dominios se abren en el navegador",
            prefs.externalBrowser, palette
        ) { enabled ->
            prefs.externalBrowser = enabled
        })
        body.addView(switchRow(
            "Mantener pantalla encendida",
            "Útil para leer o seguir un tutorial",
            prefs.keepScreenOn, palette
        ) { enabled ->
            prefs.keepScreenOn = enabled
            if (enabled) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        })
        body.addView(switchRow(
            "Contenido bajo la cámara",
            "Extiende el HTML por debajo del notch; desactívalo si tapa algo",
            prefs.showUnderCutout, palette
        ) { enabled ->
            prefs.showUnderCutout = enabled
            applyBars()
            snack(if (enabled) "La página ocupa toda la pantalla" else "Contenido bajo la cámara desactivado")
        })

        body.addView(space(10))
        val zoomTitle = textView("Zoom de texto · ${prefs.textZoom}%", 14.5f, palette.text, Faces.medium)
        body.addView(zoomTitle)
        body.addView(helpText("Afecta al tamaño del texto sin cambiar el diseño responsive.", palette))
        val seek = SeekBar(this).apply {
            max = 130
            progress = prefs.textZoom - 70
            progressTintList = ColorStateList.valueOf(palette.accent)
            thumbTintList = ColorStateList.valueOf(palette.accent)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                zoomTitle.text = "Zoom de texto · ${value + 70}%"
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit

            override fun onStopTrackingTouch(bar: SeekBar) {
                prefs.textZoom = bar.progress + 70
                web?.settings?.textZoom = prefs.textZoom
            }
        })
        body.addView(seek)

        body.addView(space(14))
        body.addView(actionRow(
            R.drawable.ic_trash, "Borrar recientes",
            "Solo la lista, nunca los archivos", palette
        ) {
            confirmClearRecents()
        })

        body.addView(space(16))
        body.addView(cardBlock(palette) { card ->
            card.addView(textView("Página 1.0", 15f, palette.text, Faces.serifBold))
            card.addView(textView(
                "Un visor de HTML local. Sin cuentas, sin nube, sin librerías externas. " +
                    "El servidor solo escucha en 127.0.0.1 con un token aleatorio.",
                12.5f, palette.muted, Faces.sans, 1.4f
            ).apply { setPadding(0, dp(6), 0, 0) })
        })

        body.addView(space(16))
        body.addView(sheetAction("Listo", palette.accent, palette.onAccent) {
            close?.invoke()
            snack("Ajustes guardados")
        })
        body.addView(space(10))
        body.addView(actionRow(
            R.drawable.ic_close, "Salir de Página",
            "Cierra el visor por completo", palette
        ) {
            close?.invoke()
            finishAndRemoveTask()
        })
    }
    close = { dialog.dismiss() }
}

// ---------------------------------------------------------------- consola

fun MainActivity.openConsole() {
    sheets.show("Consola", "Errores, avisos y mensajes de la página") { body ->
        if (logs.isEmpty()) {
            body.addView(textView(
                "Sin mensajes por ahora. Página captura errores de JavaScript, recursos que fallan y avisos de consola.",
                13f, palette.muted, Faces.sans, 1.45f
            ))
        } else {
            val list = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundRect(palette.codeBg, 14f)
                setPadding(dp(12), dp(6), dp(12), dp(6))
            }
            val format = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            logs.takeLast(160).reversed().forEach { entry ->
                val color = when (entry.level) {
                    "error" -> palette.danger
                    "warn" -> 0xFFE0B252.toInt()
                    "resource" -> 0xFFB58CFF.toInt()
                    else -> palette.muted
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                }
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(textView(entry.level.uppercase(), 9f, color, Faces.medium).apply {
                        letterSpacing = 0.1f
                    })
                    addView(textView(format.format(Date(entry.time)), 9f, palette.muted).apply {
                        setPadding(dp(8), 0, 0, 0)
                    })
                })
                row.addView(textView(entry.message, 11.5f, palette.text, Faces.mono).apply {
                    setPadding(0, dp(3), 0, 0)
                })
                list.addView(row)
                list.addView(View(this).apply {
                    setBackgroundColor(withAlpha(palette.line, 0x88))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1
                    )
                })
            }
            body.addView(list)
            body.addView(space(14))
            body.addView(sheetAction("Copiar todo", palette.raised, palette.text) {
                val text = logs.joinToString("\n") { "${it.level}: ${it.message}" }
                copyText(text, "Consola copiada")
            })
            body.addView(sheetAction("Limpiar", palette.raised, palette.text) {
                logs.clear()
                snack("Consola limpia")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).also { it.topMargin = dp(8) }
            })
        }
    }
}

// ---------------------------------------------------------------- código fuente

fun MainActivity.openSource() {
    val local = source as? PageSource.Local
    if (local != null) {
        val text = readLocalSource(local)
        if (text == null) {
            snack("No pude leer el código de esta página.")
            return
        }
        showSourceSheet(text)
        return
    }
    val view = web
    if (view == null) {
        snack("No hay ninguna página abierta.")
        return
    }
    view.evaluateJavascript(
        "(function(){try{return document.documentElement.outerHTML}catch(e){return ''}})()"
    ) { raw ->
        val html = try {
            JSONTokener(raw).nextValue() as? String ?: ""
        } catch (_: Exception) {
            ""
        }
        if (html.isBlank()) snack("Esta página no expone su código.")
        else showSourceSheet(html)
    }
}

private fun MainActivity.readLocalSource(local: PageSource.Local): String? = try {
    val file = local.root.find(local.entryRel) ?: return null
    val bytes = file.open?.invoke()?.use {
        CharsetSniffer.readUpTo(it, 700 * 1024)
    } ?: return null
    val charset = try {
        java.nio.charset.Charset.forName(CharsetSniffer.detect(bytes))
    } catch (_: Exception) {
        Charsets.UTF_8
    }
    String(bytes, charset)
} catch (_: Exception) {
    null
}

private fun MainActivity.showSourceSheet(text: String) {
    val limit = 240_000
    val shown = if (text.length > limit) text.take(limit) else text
    sheets.show("Código fuente", "${text.length} caracteres · ${text.count { it == '\n' } + 1} líneas") { body ->
        body.addView(textView(shown, 11f, palette.text, Faces.mono, 1.35f).apply {
            setTextIsSelectable(true)
            background = roundRect(palette.codeBg, 12f)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        })
        if (text.length > limit) {
            body.addView(helpText("Vista limitada a los primeros $limit caracteres.", palette))
        }
        body.addView(sheetAction("Copiar código", palette.raised, palette.text) {
            copyText(text, "Código copiado")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = dp(12) }
        })
    }
}

// ---------------------------------------------------------------- URL

fun MainActivity.askUrl() {
    var close: (() -> Unit)? = null
    var field: EditText? = null
    val dialog = sheets.show("Abrir dirección", "http, https o un servidor local") { body ->
        val input = formField("https://ejemplo.com", "", palette)
        field = input
        body.addView(input)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
            addView(chip("localhost:3000", palette) {
                input.setText("http://localhost:3000")
                input.setSelection(input.text.length)
            })
            addView(chip("localhost:8080", palette) {
                input.setText("http://localhost:8080")
                input.setSelection(input.text.length)
            }.apply { (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(8) })
            addView(chip("Pegar", palette) {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = clipboard?.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    input.setText(clip.getItemAt(0).coerceToText(this@askUrl))
                    input.setSelection(input.text.length)
                }
            }.apply { (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(8) })
        })
        body.addView(helpText("Las direcciones locales se cargan directamente. Página no envía nada a ningún servidor.", palette))
        body.addView(sheetAction("Abrir", palette.accent, palette.onAccent) {
            val value = input.text.toString().trim()
            close?.invoke()
            if (value.isBlank()) {
                snack("Escribe una dirección.")
            } else {
                openUrlValue(value)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = dp(14) }
        })
    }
    close = { dialog.dismiss() }
    field?.post {
        field?.requestFocus()
        showKeyboard(field!!)
    }
}

private fun MainActivity.openUrlValue(raw: String) {
    val url = when {
        raw.startsWith("http://", true) || raw.startsWith("https://", true) -> raw
        raw.startsWith("//") -> "https:$raw"
        else -> "https://$raw"
    }
    showBusy("Conectando…")
    Thread {
        val result = runCatching { resolver.fromRemote(url) }
        runOnUiThread {
            hideBusy()
            result.onSuccess { openResolved(it) }.onFailure { showFailure(it) }
        }
    }.start()
}

// ---------------------------------------------------------------- errores

fun MainActivity.showFailure(error: Throwable) {
    val message = when (error) {
        is ResolveException -> error.message ?: "No se pudo abrir."
        else -> error.message ?: "Ocurrió un error inesperado."
    }
    var close: (() -> Unit)? = null
    val dialog = sheets.show("No se pudo abrir", null) { body ->
        body.addView(textView(message, 14f, palette.muted, Faces.sans, 1.45f))
        body.addView(space(20))
        body.addView(sheetAction("Elegir otro archivo", palette.accent, palette.onAccent) {
            close?.invoke()
            pickFile()
        })
        body.addView(sheetAction("Abrir una carpeta", palette.raised, palette.text) {
            close?.invoke()
            pickFolder()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = dp(8) }
        })
        body.addView(sheetAction("Cerrar", palette.raised, palette.text) {
            close?.invoke()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = dp(8) }
        })
    }
    close = { dialog.dismiss() }
}

// ---------------------------------------------------------------- compartir

fun MainActivity.shareCurrent() {
    val current = source ?: run {
        snack("Abre algo para poder compartirlo.")
        return
    }
    showBusy("Preparando…")
    Thread {
        val payload = runCatching { ShareHelper.forSource(this, current) }.getOrNull()
        runOnUiThread {
            hideBusy()
            if (payload == null) {
                snack("No pude preparar el archivo para compartir.")
                return@runOnUiThread
            }
            val intent = if (payload.text != null) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, payload.text)
                    putExtra(Intent.EXTRA_SUBJECT, payload.label)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = payload.mime
                    putExtra(Intent.EXTRA_STREAM, payload.uri)
                    putExtra(Intent.EXTRA_SUBJECT, payload.label)
                    clipData = ClipData.newUri(contentResolver, payload.label, payload.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            try {
                startActivity(Intent.createChooser(intent, "Compartir «${payload.label}»"))
            } catch (_: Exception) {
                snack("No hay apps disponibles para compartir.")
            }
        }
    }.start()
}

fun MainActivity.openExternally(url: String) {
    val local = server
    if (local != null && url.contains("127.0.0.1:${local.port}")) {
        snack("El servidor local es privado de Página.")
        return
    }
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        snack("No hay ninguna app para abrir este enlace.")
    }
}

// ---------------------------------------------------------------- ver / buscar

fun MainActivity.toggleReader() {
    val view = web ?: run {
        snack("Abre una página primero.")
        return
    }
    if (reading) {
        reading = false
        updateTopBar()
        reloadPage()
        snack("Modo lector desactivado")
        return
    }
    view.evaluateJavascript(PageScripts.reader(palette.dark)) { raw ->
        val json = try {
            JSONTokener(raw).nextValue() as? String ?: ""
        } catch (_: Exception) {
            ""
        }
        if (json.contains("\"ok\":true")) {
            reading = true
            updateTopBar()
            snack("Modo lector")
        } else {
            snack("No pude extraer el texto de esta página.")
        }
    }
}

fun MainActivity.toggleDark() {
    val current = darkOverride ?: pageDark
    darkOverride = !current
    applyPageDark()
    snack(if (!current) "Modo oscuro forzado" else "Oscuro desactivado para esta página")
}

fun MainActivity.showFind() {
    if (web == null) {
        snack("Abre una página primero.")
        return
    }
    findOpen = true
    findBar.visibility = View.VISIBLE
    findInput.requestFocus()
    val query = findInput.text.toString()
    if (query.isNotBlank()) web?.findAllAsync(query)
    findInput.post { showKeyboard(findInput) }
}

fun MainActivity.closeFind() {
    findOpen = false
    web?.clearMatches()
    findBar.visibility = View.GONE
    hideKeyboard()
}

fun MainActivity.copyText(text: String, label: String = "Copiado") {
    if (text.isBlank()) return
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Página", text))
    snack(label)
}

fun MainActivity.confirmClearRecents() {
    var close: (() -> Unit)? = null
    val dialog = sheets.show("Borrar recientes", "La lista no incluye tus archivos") { body ->
        body.addView(textView(
            "Se vaciará el historial de páginas abiertas. Los archivos seguirán exactamente donde están.",
            14f, palette.muted, Faces.sans, 1.45f
        ))
        body.addView(space(20))
        body.addView(sheetAction("Borrar todo", withAlpha(palette.danger, 0x22), palette.danger) {
            recents.clear()
            home.render(recents.all(), null)
            close?.invoke()
            snack("Recientes borrados")
        })
        body.addView(sheetAction("Cancelar", palette.raised, palette.text) {
            close?.invoke()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = dp(8) }
        })
    }
    close = { dialog.dismiss() }
}

// ---------------------------------------------------------------- helpers

private fun Context.sheetAction(
    labelText: String,
    bg: Int,
    fg: Int,
    onClick: () -> Unit
): TextView = textView(labelText, 14f, fg, Faces.medium).apply {
    gravity = Gravity.CENTER
    background = android.graphics.drawable.RippleDrawable(
        ColorStateList.valueOf(withAlpha(fg, 0x22)),
        roundRect(bg, 13f),
        null
    )
    setPadding(dp(14), dp(13), dp(14), dp(13))
    isClickable = true
    setOnClickListener { onClick() }
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
}

private fun Context.detailRow(
    labelText: String,
    valueText: String,
    palette: Palette,
    mono: Boolean = false
): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(0, dp(8), 0, dp(8))
    addView(textView(labelText.uppercase(), 9.5f, palette.muted, Faces.medium).apply {
        letterSpacing = 0.1f
    })
    addView(textView(valueText, 13.5f, palette.text, if (mono) Faces.mono else Faces.sans, 1.35f).apply {
        setPadding(0, dp(3), 0, 0)
        setTextIsSelectable(true)
    })
}

private fun Context.helpText(value: String, palette: Palette): TextView =
    textView(value, 11.5f, palette.muted, Faces.sans, 1.4f).apply {
        setPadding(0, dp(7), 0, 0)
    }

private fun Context.formField(hintText: String, initial: String, palette: Palette): EditText =
    EditText(this).apply {
        hint = hintText
        setText(initial)
        setHintTextColor(palette.muted)
        setTextColor(palette.text)
        textSize = 15f
        background = roundRect(palette.raised, 12f)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        maxLines = 1
        isSingleLine = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

private fun Context.chip(value: String, palette: Palette, onClick: () -> Unit): TextView =
    textView(value, 11.5f, palette.text, Faces.medium).apply {
        background = android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(withAlpha(palette.text, 0x22)),
            roundRect(palette.raised, 99f),
            null
        )
        setPadding(dp(12), dp(8), dp(12), dp(8))
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

internal fun humanBytes(bytes: Long): String = when {
    bytes <= 0 -> "0 B"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    else -> String.format(Locale.US, "%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0)
}
