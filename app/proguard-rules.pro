# Puente JavaScript -> Kotlin
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class dev.pagina.html.web.WebBridge { *; }
-keep class dev.pagina.html.share.ShareProvider { *; }

# WebView usa reflexión para algunas APIs del cliente
-keep class * extends android.webkit.WebViewClient { *; }
-keep class * extends android.webkit.WebChromeClient { *; }
