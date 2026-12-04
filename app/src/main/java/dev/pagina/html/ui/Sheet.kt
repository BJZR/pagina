package dev.pagina.html.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import dev.pagina.html.R

/** Contenedor con altura máxima para que la hoja nunca tape toda la pantalla. */
class MaxHeightScrollView(context: Context) : ScrollView(context) {
    var maxHeightPx: Int = Int.MAX_VALUE

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val spec = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, spec)
    }
}

/**
 * Hoja inferior nativa, sin Material Components: fondo redondeado, asa,
 * animación y respeto por el inset de navegación.
 */
class Sheet(private val activity: Activity, private val palette: Palette) {

    private var current: Dialog? = null

    fun show(
        title: String?,
        subtitle: String?,
        content: (LinearLayout) -> Unit
    ): Dialog {
        // Evita apilar hojas (podía dejar la pantalla bloqueada).
        current?.takeIf { it.isShowing }?.dismiss()
        val dialog = Dialog(activity, R.style.Pagina_Dialog)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.roundRect(palette.surface, 26f)
            setPadding(0, activity.dp(8), 0, 0)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Asa
        panel.addView(View(activity).apply {
            background = activity.roundRect(palette.line, 99f)
            layoutParams = LinearLayout.LayoutParams(activity.dp(38), activity.dp(4)).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
                it.topMargin = activity.dp(2)
                it.bottomMargin = activity.dp(10)
            }
        })

        if (!title.isNullOrBlank()) {
            panel.addView(activity.textView(title, 20f, palette.text, Faces.medium).apply {
                setPadding(activity.dp(24), activity.dp(6), activity.dp(24), 0)
            })
        }
        if (!subtitle.isNullOrBlank()) {
            panel.addView(activity.textView(subtitle, 12.5f, palette.muted).apply {
                setPadding(activity.dp(24), activity.dp(5), activity.dp(24), 0)
            })
        }

        val scroll = MaxHeightScrollView(activity).apply {
            isFillViewport = false
            clipToPadding = false
            maxHeightPx = (activity.resources.displayMetrics.heightPixels * 0.82f).toInt()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(20), activity.dp(14), activity.dp(20), activity.dp(20))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        scroll.addView(body)
        content(body)
        panel.addView(scroll)

        // Inset inferior (barra de gestos)
        panel.setOnApplyWindowInsetsListener { v, insets ->
            val bottom = if (android.os.Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            v.setPadding(0, activity.dp(8), 0, bottom + activity.dp(20))
            insets
        }

        dialog.setContentView(panel)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.52f)
            setWindowAnimations(R.style.Pagina_SheetAnimation)
            attributes = attributes.apply {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = ViewGroup.LayoutParams.WRAP_CONTENT
            }
        }
        dialog.setOnDismissListener {
            if (current === dialog) current = null
        }
        current = dialog
        dialog.show()
        // Mantener compatibilidad con modo inmersivo de la actividad para evitar
        // congelamientos/bloqueos de input al abrir la hoja.
        dialog.window?.let { w ->
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                w.insetsController?.let { ctrl ->
                    ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    ctrl.systemBarsBehavior =
                        android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                w.decorView.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            }
        }
        return dialog
    }
}
