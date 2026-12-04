package dev.pagina.html.core

import android.content.Context

class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("pagina", Context.MODE_PRIVATE)

    var javaScript: Boolean
        get() = sp.getBoolean("js", true)
        set(value) = sp.edit().putBoolean("js", value).apply()

    /** system | light | dark */
    var theme: String
        get() = sp.getString("theme", "system") ?: "system"
        set(value) = sp.edit().putString("theme", value).apply()

    /** auto | on | off - por defecto off para no alterar el diseño original */
    var pageDark: String
        get() = when (sp.getString("pageDark", "off")) {
            "on" -> "on"
            "off" -> "off"
            else -> "off"
        }
        set(value) = sp.edit().putString("pageDark", value).apply()

    /** auto | always | never */
    var serve: String
        get() = sp.getString("serve", "auto") ?: "auto"
        set(value) = sp.edit().putString("serve", value).apply()

    var textZoom: Int
        get() = sp.getInt("textZoom", 100).coerceIn(70, 200)
        set(value) = sp.edit().putInt("textZoom", value.coerceIn(70, 200)).apply()

    var externalBrowser: Boolean
        get() = sp.getBoolean("externalBrowser", false)
        set(value) = sp.edit().putBoolean("externalBrowser", value).apply()

    var keepScreenOn: Boolean
        get() = sp.getBoolean("keepScreenOn", false)
        set(value) = sp.edit().putBoolean("keepScreenOn", value).apply()

    var showHomeOnLaunch: Boolean
        get() = sp.getBoolean("homeOnLaunch", true)
        set(value) = sp.edit().putBoolean("homeOnLaunch", value).apply()

    /** Extiende el contenido por debajo del notch/cámara frontal. */
    var showUnderCutout: Boolean
        get() = sp.getBoolean("showUnderCutout", true)
        set(value) = sp.edit().putBoolean("showUnderCutout", value).apply()
}
