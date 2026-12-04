package dev.pagina.html

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import dev.pagina.html.core.FileRoot
import dev.pagina.html.core.Inspection
import dev.pagina.html.core.LocalServer
import dev.pagina.html.core.PageSource
import dev.pagina.html.core.Prefs
import dev.pagina.html.core.Recent
import dev.pagina.html.core.Recents
import dev.pagina.html.core.SourceResolver
import dev.pagina.html.ui.Faces
import dev.pagina.html.ui.HomeView
import dev.pagina.html.ui.LoadingBar
import dev.pagina.html.ui.Palette
import dev.pagina.html.ui.Sheet
import dev.pagina.html.ui.dp
import dev.pagina.html.ui.borderlessRipple
import dev.pagina.html.ui.iconButton
import dev.pagina.html.ui.roundRect
import dev.pagina.html.ui.textView
import dev.pagina.html.ui.withAlpha
import dev.pagina.html.web.PageLog
import dev.pagina.html.web.PageScripts
import dev.pagina.html.web.WebBridge
import java.io.File

internal fun resolvePalette(context: Context, theme: String): Palette {
    val systemDark = (context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    return when (theme) {
        "dark" -> Palette.Dark
        "light" -> Palette.Light
        else -> if (systemDark) Palette.Dark else Palette.Light
    }
}

class MainActivity : Activity() {

    internal lateinit var prefs: Prefs
    internal lateinit var recents: Recents
    internal lateinit var resolver: SourceResolver
    internal lateinit var palette: Palette
    internal lateinit var sheets: Sheet

    internal lateinit var root: FrameLayout
    internal lateinit var homeHost: FrameLayout
    internal lateinit var home: HomeView
    internal lateinit var pageHost: LinearLayout
    internal lateinit var topBar: LinearLayout
    internal lateinit var titleView: TextView
    internal lateinit var subtitleView: TextView
    internal lateinit var backButton: ImageButton
    internal lateinit var moreButton: ImageButton
    internal lateinit var shareButton: ImageButton
    internal lateinit var loading: LoadingBar
    internal lateinit var webHost: FrameLayout
    internal lateinit var errorHost: FrameLayout
    internal lateinit var findBar: LinearLayout
    internal lateinit var findInput: EditText
    internal lateinit var findCount: TextView
    internal lateinit var busyHost: FrameLayout
    internal lateinit var busyText: TextView
    internal lateinit var snackHost: FrameLayout

    internal var web: WebView? = null
    internal var server: LocalServer? = null
    internal var source: PageSource? = null
    internal var inspection: Inspection? = null
    internal var pageUrl: String? = null
    internal var pageTitle: String? = null
    internal var showingHome = true
    internal var reading = false
    internal var pageDark = false
    internal var darkOverride: Boolean? = null
    internal var findOpen = false
    internal var fileCallback: ValueCallback<Array<Uri>>? = null
    internal var lastError: String? = null
    internal val logs = ArrayList<PageLog>()

    private val ui = Handler(Looper.getMainLooper())
    private var volUpDown = false
    private var volDownDown = false
    private var comboFired = false

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        palette = resolvePalette(this, prefs.theme)
        setTheme(if (palette.dark) R.style.Theme_Pagina else R.style.Theme_Pagina_Light)
        super.onCreate(savedInstanceState)
        recents = Recents(this)
        resolver = SourceResolver(this)
        sheets = Sheet(this, palette)
        buildUi()
        applyBars()
        if (savedInstanceState != null && savedInstanceState.containsKey("src_kind")) {
            restoreState(savedInstanceState)
        } else {
            handleIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.takeIf { prefs.keepScreenOn } ?: 0)
        if (!prefs.keepScreenOn) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onPause() {
        // Evita que una tecla perdida deje la combinación "pegada".
        volUpDown = false
        volDownDown = false
        comboFired = false
        web?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        closeServer()
        web?.let {
            it.loadUrl("about:blank")
            it.destroy()
        }
        web = null
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        when (val current = source) {
            is PageSource.Remote -> {
                outState.putString("src_kind", "remote")
                outState.putString("src_path", current.url)
            }
            is PageSource.Local -> {
                val root = current.root
                val kind = when {
                    root is dev.pagina.html.core.SafRoot -> "tree"
                    current.file != null -> "file"
                    else -> "dir"
                }
                outState.putString("src_kind", kind)
                outState.putString(
                    "src_path",
                    when {
                        root is dev.pagina.html.core.SafRoot -> root.treeUri.toString()
                        current.file != null -> current.file.absolutePath
                        root is FileRoot -> root.directory.absolutePath
                        else -> ""
                    }
                )
                outState.putString("src_entry", current.entryRel)
            }
            null -> Unit
        }
        outState.putInt("scroll_x", web?.scrollX ?: 0)
        outState.putInt("scroll_y", web?.scrollY ?: 0)
    }

    private fun restoreState(state: Bundle) {
        val kind = state.getString("src_kind") ?: return
        val path = state.getString("src_path").orEmpty()
        if (path.isBlank()) return
        showBusy("Restaurando…")
        Thread {
            val result = runCatching {
                when (kind) {
                    "remote" -> resolver.fromRemote(path)
                    "tree" -> resolver.fromTree(Uri.parse(path))
                    else -> resolver.fromFile(File(path))
                }
            }
            ui.post {
                hideBusy()
                result.onSuccess { resolved ->
                    val entry = state.getString("src_entry").orEmpty()
                    val local = resolved.source as? PageSource.Local
                    val adjusted = if (
                        local != null && entry.isNotBlank() &&
                        local.entryRel != entry &&
                        local.root.find(entry)?.isDirectory == false
                    ) {
                        resolved.copy(
                            source = local.copy(entryRel = entry),
                            inspection = runCatching {
                                dev.pagina.html.core.Inspector.inspect(local.root, entry)
                            }.getOrDefault(resolved.inspection)
                        )
                    } else {
                        resolved
                    }
                    openResolved(adjusted)
                    val x = state.getInt("scroll_x", 0)
                    val y = state.getInt("scroll_y", 0)
                    ui.postDelayed({ web?.scrollTo(x, y) }, 400)
                }.onFailure { showFailure(it) }
            }
        }.start()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        goBack()
    }

    // Combinación secreta: volumen arriba + volumen abajo = abrir opciones.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) volUpDown = true
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) volDownDown = true
        if (volUpDown && volDownDown && !comboFired) {
            comboFired = true
            openActions()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            volUpDown = false
            comboFired = false
            if (volDownDown) return true
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            volDownDown = false
            comboFired = false
            if (volUpDown) return true
        }
        return super.onKeyUp(keyCode, event)
    }

    // ---------------------------------------------------------------- layout

    private fun buildUi() {
        // Interfaz mínima: la página ocupa todo. Opciones = VOL_UP + VOL_DOWN.
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        setContentView(root)

        home = HomeView(this, palette, object : HomeView.Listener {
            override fun onOpenFile() = pickFile()
            override fun onOpenFolder() = pickFolder()
            override fun onOpenUrl() = askUrl()
            override fun onOpenRecent(recent: Recent) = openRecent(recent)
            override fun onRemoveRecent(recent: Recent) {
                recents.remove(recent)
                home.render(recents.all(), activeTitle())
                snack("Quitado de recientes")
            }
            override fun onClearRecents() = confirmClearRecents()
            override fun onResumePage() = resumePage()
            override fun onSettings() = openSettings()
        })
        homeHost = FrameLayout(this).apply {
            addView(home, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        root.addView(homeHost, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        pageHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        topBar = buildTopBar()
        loading = LoadingBar(this, palette)
        webHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        errorHost = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        webHost.addView(errorHost, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        findBar = buildFindBar()

        // Barra, loading y buscador se crean por compatibilidad pero no se muestran.
        topBar.visibility = View.GONE
        loading.visibility = View.GONE
        findBar.visibility = View.GONE

        pageHost.addView(topBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        pageHost.addView(loading, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        pageHost.addView(webHost, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        pageHost.addView(findBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(pageHost, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        busyHost = FrameLayout(this).apply {
            setBackgroundColor(0xCC000000.toInt())
            visibility = View.GONE
            isClickable = true
        }
        val busyBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.gravity = Gravity.CENTER }
        }
        busyBox.addView(ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(palette.accent)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
        })
        busyText = textView("Abriendo…", 13f, Color.WHITE, Faces.medium).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        }
        busyBox.addView(busyText)
        busyHost.addView(busyBox)
        root.addView(busyHost, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        snackHost = FrameLayout(this)
        root.addView(snackHost, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        applyInsets()
        showHome()
    }

    private fun buildTopBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), dp(6), dp(5), dp(6))
            setBackgroundColor(palette.bg)
        }
        backButton = iconButton(R.drawable.ic_back, palette.text, palette, 42, 20)
        backButton.setOnClickListener { goBack() }
        bar.addView(backButton)

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(2), 0, dp(6), 0)
            isClickable = true
            setOnClickListener { openDetails() }
        }
        titleView = textView("Página", 14.5f, palette.text, Faces.medium).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        subtitleView = textView("", 11f, palette.muted).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
        }
        titles.addView(titleView)
        titles.addView(subtitleView)
        bar.addView(titles)

        shareButton = iconButton(R.drawable.ic_share, palette.muted, palette, 40, 19)
        shareButton.setOnClickListener { shareCurrent() }
        bar.addView(shareButton)

        moreButton = iconButton(R.drawable.ic_more, palette.text, palette, 42, 20)
        moreButton.setOnClickListener { openActions() }
        bar.addView(moreButton)
        return bar
    }

    private fun buildFindBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(dp(10), dp(6), dp(6), dp(6))
            visibility = View.GONE
        }
        findInput = EditText(this).apply {
            hint = "Buscar en la página"
            setHintTextColor(palette.muted)
            setTextColor(palette.text)
            textSize = 14f
            background = null
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        findInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                val view = web ?: return
                if (query.isBlank()) {
                    view.clearMatches()
                    findCount.text = ""
                } else {
                    findCount.text = "…"
                    view.findAllAsync(query)
                }
            }
        })
        findInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                web?.findNext(true)
                true
            } else false
        }
        bar.addView(findInput)

        findCount = textView("", 11f, palette.muted, Faces.medium).apply {
            setPadding(dp(6), 0, dp(4), 0)
        }
        bar.addView(findCount)

        bar.addView(iconButton(R.drawable.ic_chevron_up, palette.muted, palette, 38, 18).apply {
            setOnClickListener { web?.findNext(false) }
        })
        bar.addView(iconButton(R.drawable.ic_chevron_down, palette.muted, palette, 38, 18).apply {
            setOnClickListener { web?.findNext(true) }
        })
        bar.addView(iconButton(R.drawable.ic_close, palette.muted, palette, 38, 18).apply {
            setOnClickListener { closeFind() }
        })
        return bar
    }

    private fun applyInsets() {
        root.setOnApplyWindowInsetsListener { view, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                top = insets.getInsets(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
                bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            // En modo página: contenido a pantalla completa. En home mantenemos insets.
            homeHost.setPadding(0, top, 0, bottom)
            view.setPadding(0, 0, 0, 0)
            if (prefs.showUnderCutout) {
                pageHost.setPadding(0, 0, 0, 0)
            } else {
                pageHost.setPadding(0, top, 0, 0)
            }
            insets
        }
        root.requestApplyInsets()
    }

    private fun applyCutoutMode() {
        if (Build.VERSION.SDK_INT >= 28) {
            val mode = if (prefs.showUnderCutout) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
            }
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = mode
            }
        }
        root.requestApplyInsets()
    }

    internal fun applyBars() {
        // Pantalla completa: solo el HTML visible.
        applyCutoutMode()
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { ctrl ->
                ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ctrl.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyBars()
    }

    // ---------------------------------------------------------------- intents & pickers

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        val hasPayload = intent.data != null ||
            intent.hasExtra(Intent.EXTRA_STREAM) ||
            intent.hasExtra(Intent.EXTRA_HTML_TEXT) ||
            intent.hasExtra(Intent.EXTRA_TEXT)
        if (action == null || action == Intent.ACTION_MAIN) {
            showHome()
            return
        }
        if (!hasPayload) {
            showHome()
            return
        }
        openIntentAsync(intent)
    }

    internal fun openIntentAsync(intent: Intent) {
        showBusy("Abriendo…")
        Thread {
            val result = runCatching { resolver.fromIntent(intent) }
            ui.post {
                hideBusy()
                result.onSuccess { openResolved(it) }
                    .onFailure { showFailure(it) }
            }
        }.start()
    }

    internal fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "text/html", "application/xhtml+xml", "application/zip",
                    "text/plain", "application/octet-stream", "image/*"
                )
            )
        }
        try {
            startActivityForResult(intent, REQ_OPEN_FILE)
        } catch (_: Exception) {
            try {
                startActivityForResult(
                    Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    },
                    REQ_OPEN_FILE
                )
            } catch (_: Exception) {
                snack("No hay un selector de archivos disponible.")
            }
        }
    }

    internal fun pickFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQ_OPEN_TREE)
        } catch (_: Exception) {
            snack("Este dispositivo no ofrece selector de carpetas.")
        }
    }

    private fun openUriAsync(uri: Uri) {
        showBusy("Abriendo…")
        Thread {
            val result = runCatching { resolver.fromUri(uri) }
            ui.post {
                hideBusy()
                result.onSuccess { openResolved(it) }.onFailure { showFailure(it) }
            }
        }.start()
    }

    private fun openTreeAsync(uri: Uri) {
        showBusy("Leyendo carpeta…")
        Thread {
            val result = runCatching { resolver.fromTree(uri) }
            ui.post {
                hideBusy()
                result.onSuccess { openResolved(it) }.onFailure { showFailure(it) }
            }
        }.start()
    }

    internal fun openRecent(recent: Recent) {
        showBusy("Abriendo…")
        Thread {
            val result = runCatching {
                when (recent.kind) {
                    "remote" -> resolver.fromRemote(recent.path)
                    "tree" -> resolver.fromTree(Uri.parse(recent.path))
                    else -> resolver.fromFile(File(recent.path))
                }
            }
            ui.post {
                hideBusy()
                result.onSuccess { openResolved(it) }.onFailure { showFailure(it) }
            }
        }.start()
    }

    @Deprecated("Compatibilidad con el flujo de selección de archivos")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_FILE) {
            val callback = fileCallback
            fileCallback = null
            if (resultCode == RESULT_OK && data != null) {
                val uris = WebChromeClient.FileChooserParams.parseResult(resultCode, data)
                callback?.onReceiveValue(uris)
            } else {
                callback?.onReceiveValue(null)
            }
            return
        }
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_OPEN_FILE -> openUriAsync(uri)
            REQ_OPEN_TREE -> openTreeAsync(uri)
        }
    }

    // ---------------------------------------------------------------- open & server

    internal fun openResolved(resolved: dev.pagina.html.core.Resolved) {
        closeServer()
        errorHost.visibility = View.GONE
        reading = false
        darkOverride = null
        source = resolved.source
        inspection = resolved.inspection
        pageTitle = resolved.inspection.title

        when (val current = resolved.source) {
            is PageSource.Remote -> {
                pageUrl = current.url
                pageTitle = pageTitle ?: current.displayName
                showPage()
                val view = ensureWeb()
                view.loadUrl(current.url)
                remember(current, resolved)
            }
            is PageSource.Local -> {
                val serve = when (prefs.serve) {
                    "always" -> true
                    "never" -> false
                    else -> resolved.inspection.needsServer ||
                        current.entryRel.isBlank() ||
                        current.root !is FileRoot
                }
                if (serve) {
                    val started = startServer(current)
                    if (!started) loadLocalFile(current)
                } else {
                    loadLocalFile(current)
                }
                remember(current, resolved)
            }
        }
        updateTopBar()
        if (!resolved.warning.isNullOrBlank()) {
            snack(resolved.warning)
        }
    }

    private fun startServer(local: PageSource.Local): Boolean = try {
        val instance = LocalServer(local.root, local.entryRel)
        server = instance
        val url = instance.pageUrl()
        pageUrl = url
        showPage()
        val view = ensureWeb()
        view.loadUrl(url)
        true
    } catch (_: Exception) {
        false
    }

    private fun loadLocalFile(local: PageSource.Local) {
        val root = local.root
        val direct: File? = when {
            local.file != null && local.file.exists() && !local.file.isDirectory -> local.file
            root is FileRoot && local.entryRel.isNotBlank() ->
                File(root.directory, local.entryRel).takeIf { it.isFile }
            else -> null
        }
        if (direct != null) {
            val url = Uri.fromFile(direct).toString()
            pageUrl = url
            showPage()
            ensureWeb().loadUrl(url)
            return
        }
        if (!startServer(local)) {
            showLoadError("No encontré la página de entrada de este proyecto.")
        }
    }

    private fun remember(local: PageSource.Local, resolved: dev.pagina.html.core.Resolved) {
        val path = when (val root = local.root) {
            is dev.pagina.html.core.SafRoot -> root.treeUri.toString()
            is FileRoot -> local.file?.absolutePath ?: root.directory.absolutePath
            else -> local.display
        }
        val kind = when {
            local.container == "saf" -> "tree"
            local.container == "zip" -> "zip"
            else -> "file"
        }
        recents.add(
            Recent(
                kind = kind,
                title = resolved.inspection.title ?: local.displayName,
                detail = local.detail,
                path = path,
                entry = local.entryRel,
                time = System.currentTimeMillis()
            )
        )
        if (showingHome) home.render(recents.all(), activeTitle())
    }

    private fun remember(remote: PageSource.Remote, resolved: dev.pagina.html.core.Resolved) {
        recents.add(
            Recent(
                kind = "remote",
                title = remote.displayName,
                detail = remote.url.substringAfter("://").take(80),
                path = remote.url,
                entry = "",
                time = System.currentTimeMillis()
            )
        )
    }

    internal fun closeServer() {
        server?.close()
        server = null
    }

    internal fun resumePage() {
        if (source == null) return
        showPage()
    }

    // ---------------------------------------------------------------- web engine

    internal fun ensureWeb(): WebView {
        web?.let { return it }
        val view = WebView(this)
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.setBackgroundColor(android.graphics.Color.WHITE)
        view.settings.apply {
            javaScriptEnabled = prefs.javaScript
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = true
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            textZoom = prefs.textZoom
            setGeolocationEnabled(false)
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                v: WebView,
                request: WebResourceRequest
            ): Boolean = handleNavigation(request.url.toString())

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(v: WebView, url: String): Boolean =
                handleNavigation(url)

            override fun onPageStarted(v: WebView, url: String?, favicon: Bitmap?) {
                loading.report(10)
                errorHost.visibility = View.GONE
            }

            override fun onPageFinished(v: WebView, url: String?) {
                loading.report(100)
                injectBase(v)
                val title = v.title
                if (!title.isNullOrBlank() && title != url) {
                    pageTitle = title
                    updateTopBar()
                }
                applyPageDark()
            }

            override fun onReceivedError(
                v: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    val description = if (Build.VERSION.SDK_INT >= 23) {
                        error.description?.toString().orEmpty()
                    } else ""
                    showLoadError(description.ifBlank { "No se pudo conectar con la página." })
                }
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, newProgress: Int) {
                loading.report(newProgress)
            }

            override fun onReceivedTitle(v: WebView, title: String?) {
                if (!title.isNullOrBlank() && title != pageUrl) {
                    pageTitle = title
                    updateTopBar()
                }
            }

            override fun onShowFileChooser(
                v: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val intent = try {
                    params.createIntent()
                } catch (_: Exception) {
                    Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                }
                return try {
                    startActivityForResult(Intent.createChooser(intent, "Elegir archivo"), REQ_FILE)
                    true
                } catch (_: Exception) {
                    fileCallback = null
                    false
                }
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                request.deny()
            }
        }
        view.setFindListener { active, total, _ ->
            if (findOpen) {
                findCount.text = when {
                    total <= 0 -> "0/0"
                    else -> "${active + 1}/$total"
                }
            }
        }
        view.setDownloadListener { url, _, contentDisposition, mimeType, _ ->
            handleDownload(url, contentDisposition, mimeType)
        }
        view.addJavascriptInterface(
            WebBridge { level, message ->
                addLog(level, message)
            },
            "Pagina"
        )
        webHost.addView(view, 0)
        web = view
        return view
    }

    private fun injectBase(view: WebView) {
        view.evaluateJavascript(PageScripts.BASE_JS, null)
    }

    internal fun applyPageDark() {
        val view = web ?: return
        val override = darkOverride
        if (override != null) {
            pageDark = override
            view.evaluateJavascript(PageScripts.darkApply(override), null)
            return
        }
        when (prefs.pageDark) {
            "off" -> {
                pageDark = false
                view.evaluateJavascript(PageScripts.darkApply(false), null)
            }
            "on" -> {
                pageDark = true
                view.evaluateJavascript(PageScripts.darkApply(true), null)
            }
            else -> {
                if (!palette.dark) {
                    pageDark = false
                    view.evaluateJavascript(PageScripts.darkApply(false), null)
                    return
                }
                view.evaluateJavascript(PageScripts.DETECT_JS) { raw ->
                    val light = try {
                        val inner = org.json.JSONTokener(raw).nextValue() as? String ?: "{}"
                        org.json.JSONObject(inner).optBoolean("light", true)
                    } catch (_: Exception) {
                        true
                    }
                    pageDark = light
                    view.evaluateJavascript(PageScripts.darkApply(light), null)
                }
            }
        }
    }

    private fun handleNavigation(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.startsWith("about:") || lower.startsWith("data:") ||
            lower.startsWith("javascript:") || lower.startsWith("blob:")
        ) return false

        val localBase = server?.let { "http://127.0.0.1:${it.port}/" }
        if (localBase != null && lower.startsWith(localBase)) return false

        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            if (source is PageSource.Local) {
                openExternally(url)
                return true
            }
            if (prefs.externalBrowser) {
                openExternally(url)
                return true
            }
            return false
        }

        if (lower.startsWith("mailto:") || lower.startsWith("tel:") ||
            lower.startsWith("sms:") || lower.startsWith("intent:") ||
            lower.startsWith("market:")
        ) {
            return try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                true
            } catch (_: Exception) {
                true
            }
        }

        if (lower.startsWith("file://")) return false
        return try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun handleDownload(url: String, contentDisposition: String?, mimeType: String?) {
        if (source is PageSource.Local) {
            snack("Las descargas locales se quedan en el proyecto.")
            return
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            snack("No puedo descargar este contenido.")
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            snack("No hay app para abrir la descarga.")
        }
    }

    // ---------------------------------------------------------------- navigation

    internal fun goBack() {
        if (findOpen) {
            closeFind()
            return
        }
        val view = web
        if (!showingHome && view != null && view.canGoBack()) {
            view.goBack()
            return
        }
        if (!showingHome) {
            showHome()
            return
        }
        finish()
    }

    internal fun showHome() {
        showingHome = true
        pageHost.visibility = View.GONE
        homeHost.visibility = View.VISIBLE
        busyHost.visibility = View.GONE
        home.render(recents.all(), activeTitle())
    }

    internal fun showPage() {
        showingHome = false
        homeHost.visibility = View.GONE
        pageHost.visibility = View.VISIBLE
        busyHost.visibility = View.GONE
    }

    private fun activeTitle(): String? =
        if (source == null || pageUrl == null) null else pageTitle ?: source?.displayName

    internal fun updateTopBar() {
        val title = pageTitle?.takeIf { it.isNotBlank() } ?: source?.displayName ?: "Página"
        titleView.text = title
        val sub = when {
            reading -> "modo lector"
            source is PageSource.Remote -> hostOf((source as PageSource.Remote).url)
            server != null -> "servidor local · ${server?.port}"
            source is PageSource.Local -> {
                val local = source as PageSource.Local
                when {
                    local.container == "zip" -> "proyecto ZIP"
                    local.entryRel.isBlank() -> "carpeta"
                    else -> "archivo local"
                }
            }
            else -> ""
        }
        subtitleView.text = sub
        subtitleView.visibility = if (sub.isBlank()) View.GONE else View.VISIBLE
    }

    private fun hostOf(url: String): String =
        url.substringAfter("://").substringBefore('/').substringBefore('?')

    internal fun reloadPage() {
        if (reading) {
            reading = false
            updateTopBar()
        }
        val view = web ?: return
        val url = pageUrl
        if (url.isNullOrBlank()) view.reload() else view.loadUrl(url)
    }

    internal fun showBusy(text: String) {
        busyText.text = text
        busyHost.visibility = View.VISIBLE
    }

    internal fun hideBusy() {
        busyHost.visibility = View.GONE
    }

    internal fun showLoadError(message: String) {
        lastError = message
        errorHost.removeAllViews()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(30), dp(30), dp(30), dp(30))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.gravity = Gravity.CENTER }
        }
        box.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_warning)
            imageTintList = ColorStateList.valueOf(palette.danger)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
        })
        box.addView(textView("No se pudo cargar", 18f, palette.text, Faces.medium).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(8))
        })
        box.addView(textView(message, 13f, palette.muted, Faces.sans, 1.35f).apply {
            gravity = Gravity.CENTER
        })
        box.addView(textView("REINTENTAR", 12f, palette.onAccent, Faces.medium).apply {
            gravity = Gravity.CENTER
            background = roundRect(palette.accent, 12f)
            setPadding(dp(20), dp(11), dp(20), dp(11))
            isClickable = true
            setOnClickListener {
                errorHost.visibility = View.GONE
                reloadPage()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = dp(22) }
        })
        box.addView(textView("ABRIR CARPETA", 12f, palette.muted, Faces.medium).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(16), dp(12), dp(4))
            isClickable = true
            setOnClickListener { pickFolder() }
        })
        errorHost.addView(box)
        errorHost.visibility = View.VISIBLE
        loading.report(100)
    }

    internal fun addLog(level: String, message: String) {
        ui.post {
            logs.add(PageLog(level, message))
            while (logs.size > 220) logs.removeAt(0)
        }
    }

    internal fun snack(message: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundRect(palette.raised, 14f)
            setPadding(dp(16), dp(12), dp(10), dp(12))
            elevation = dp(8).toFloat()
            alpha = 0f
            translationY = dp(18).toFloat()
        }
        bar.addView(textView(message, 13f, palette.text, Faces.sans, 1.3f).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (!actionLabel.isNullOrBlank() && action != null) {
            bar.addView(textView(actionLabel.uppercase(), 11f, palette.accent, Faces.medium).apply {
                setPadding(dp(14), dp(6), dp(8), dp(6))
                isClickable = true
                setOnClickListener {
                    action()
                    dismissSnack(bar)
                }
            })
        }
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM
            setMargins(dp(14), dp(14), dp(14), dp(22))
        }
        snackHost.removeAllViews()
        snackHost.addView(bar, params)
        bar.animate().alpha(1f).translationY(0f).setDuration(170).start()
        ui.postDelayed({ dismissSnack(bar) }, 4600)
    }

    private fun dismissSnack(bar: View) {
        if (bar.parent == null) return
        bar.animate().alpha(0f).translationY(dp(18).toFloat()).setDuration(170)
            .withEndAction { snackHost.removeView(bar) }.start()
    }

    internal fun showKeyboard(view: View) {
        val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        manager?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    internal fun hideKeyboard() {
        val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        manager?.hideSoftInputFromWindow(root.windowToken, 0)
    }

    companion object {
        private const val REQ_OPEN_FILE = 401
        private const val REQ_OPEN_TREE = 402
        private const val REQ_FILE = 403
    }
}
