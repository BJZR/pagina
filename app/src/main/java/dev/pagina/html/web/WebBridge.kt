package dev.pagina.html.web

import android.webkit.JavascriptInterface

data class PageLog(
    val level: String,
    val message: String,
    val time: Long = System.currentTimeMillis()
)

class WebBridge(private val onLog: (String, String) -> Unit) {

    @JavascriptInterface
    fun log(level: String, message: String) {
        onLog(level.take(12), message.take(1200))
    }

    @JavascriptInterface
    fun version(): String = "1.0"
}
