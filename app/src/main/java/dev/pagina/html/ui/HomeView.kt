package dev.pagina.html.ui

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.pagina.html.R
import dev.pagina.html.core.Recent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeView(
    context: Context,
    private val palette: Palette,
    private val listener: Listener
) : FrameLayout(context) {

    interface Listener {
        fun onOpenFile()
        fun onOpenFolder()
        fun onOpenUrl()
        fun onOpenRecent(recent: Recent)
        fun onRemoveRecent(recent: Recent)
        fun onClearRecents()
        fun onResumePage()
        fun onSettings()
    }

    private val scroll = ScrollView(context)
    private val column = LinearLayout(context)
    private var activeTitle: String? = null
    private var recents: List<Recent> = emptyList()

    init {
        setBackgroundColor(palette.bg)
        scroll.isFillViewport = true
        scroll.overScrollMode = OVER_SCROLL_NEVER
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(context.dp(22), context.dp(10), context.dp(22), context.dp(36))
        scroll.addView(column, android.widget.FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT,
            LayoutParams.WRAP_CONTENT
        ))
    }

    fun render(recents: List<Recent>, activeTitle: String?) {
        this.recents = recents
        this.activeTitle = activeTitle
        rebuild()
    }

    private fun rebuild() {
        column.removeAllViews()
        val ctx = context

        // Cabecera
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(ctx.dp(46), ctx.dp(46))
        })
        head.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(13), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(ctx.textView("Página", 34f, palette.text, Faces.serifBold).apply {
                letterSpacing = -0.02f
            })
            addView(ctx.textView("HTML como si fuera nativo", 12.5f, palette.muted, Faces.medium).apply {
                setPadding(0, ctx.dp(1), 0, 0)
            })
        })
        head.addView(ctx.textView("Ajustes", 12.5f, palette.muted, Faces.medium).apply {
            setPadding(ctx.dp(10), ctx.dp(8), ctx.dp(4), ctx.dp(8))
            background = borderlessRipple(if (palette.dark) 0x22FFFFFF else 0x14000000)
            isClickable = true
            setOnClickListener { listener.onSettings() }
        })
        column.addView(head)

        // Promesa
        column.addView(ctx.space(26))
        column.addView(ctx.textView(
            "Abre una página y desaparécela.",
            24f,
            palette.text,
            Faces.medium,
            1.12f
        ).apply {
            setPadding(0, 0, 0, ctx.dp(10))
        })
        column.addView(ctx.textView(
            "Página lee el HTML, encuentra sus recursos y elige la mejor forma de mostrarlo. " +
                "Si hace falta servidor, lo levanta aquí mismo.",
            13.8f,
            palette.muted,
            Faces.sans,
            1.4f
        ))

        // Acción principal
        column.addView(ctx.space(24))
        column.addView(primaryButton())

        // Acciones secundarias
        column.addView(ctx.space(10))
        val secondary = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        secondary.addView(secondaryButton(R.drawable.ic_folder, "Carpeta", "proyecto completo") {
            listener.onOpenFolder()
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
            it.rightMargin = ctx.dp(5)
        })
        secondary.addView(secondaryButton(R.drawable.ic_link, "URL", "http o localhost") {
            listener.onOpenUrl()
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
            it.leftMargin = ctx.dp(5)
        })
        column.addView(secondary)

        // En curso
        if (activeTitle != null) {
            column.addView(ctx.space(22))
            column.addView(resumeCard(activeTitle!!))
        }

        // Recientes
        column.addView(ctx.space(30))
        val recentHead = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        recentHead.addView(ctx.label("Recientes", palette), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (recents.isNotEmpty()) {
            recentHead.addView(ctx.textView("Borrar", 11.5f, palette.muted, Faces.medium).apply {
                setPadding(ctx.dp(8), ctx.dp(4), ctx.dp(2), ctx.dp(10))
                isClickable = true
                setOnClickListener { listener.onClearRecents() }
            })
        }
        column.addView(recentHead)

        if (recents.isEmpty()) {
            column.addView(emptyRecents())
        } else {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = ctx.roundRect(palette.surface, 20f, palette.line, 0.8f)
                clipToOutline = true
            }
            recents.take(8).forEachIndexed { index, recent ->
                if (index > 0) card.addView(View(ctx).apply {
                    setBackgroundColor(palette.line)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).also {
                        it.leftMargin = ctx.dp(62)
                    }
                })
                card.addView(recentRow(recent))
            }
            column.addView(card)
        }

        // Cómo funciona
        column.addView(ctx.space(30))
        column.addView(ctx.label("Cómo funciona", palette))
        column.addView(explainCard())

        // Pie
        column.addView(ctx.space(30))
        column.addView(ctx.textView(
            "Página 1.0  ·  sin cuentas  ·  sin nube  ·  sin permisos de más",
            11.5f,
            palette.muted
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, ctx.dp(4), 0, 0)
        })
    }

    private fun primaryButton(): View {
        val ctx = context
        val button = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(withAlpha(palette.onAccent, 0x33)),
                ctx.roundRect(palette.accent, 18f),
                null
            )
            setPadding(ctx.dp(18), ctx.dp(15), ctx.dp(16), ctx.dp(15))
            isClickable = true
            setOnClickListener {
                animatePress(this)
                listener.onOpenFile()
            }
        }
        button.addView(ctx.iconView(R.drawable.ic_file, palette.onAccent, 24))
        val text = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        text.addView(ctx.textView("Abrir archivo", 16f, palette.onAccent, Faces.medium))
        text.addView(ctx.textView("HTML, XHTML o ZIP", 11.5f, withAlpha(palette.onAccent, 0xB0)).apply {
            setPadding(0, ctx.dp(2), 0, 0)
        })
        button.addView(text)
        button.addView(ctx.iconView(R.drawable.ic_chevron_right, withAlpha(palette.onAccent, 0xAA), 20))
        return button
    }

    private fun secondaryButton(icon: Int, title: String, subtitle: String, action: () -> Unit): View {
        val ctx = context
        val button = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(withAlpha(palette.text, 0x22)),
                ctx.roundRect(palette.surface, 16f, palette.line, 0.8f),
                null
            )
            setPadding(ctx.dp(13), ctx.dp(13), ctx.dp(13), ctx.dp(13))
            isClickable = true
            setOnClickListener {
                animatePress(this)
                action()
            }
        }
        button.addView(ctx.iconView(icon, palette.muted, 19))
        val text = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(10), 0, 0, 0)
        }
        text.addView(ctx.textView(title, 14f, palette.text, Faces.medium))
        text.addView(ctx.textView(subtitle, 10.5f, palette.muted).apply {
            setPadding(0, ctx.dp(2), 0, 0)
        })
        button.addView(text)
        return button
    }

    private fun resumeCard(title: String): View {
        val ctx = context
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(withAlpha(palette.accent, 0x22)),
                ctx.roundRect(palette.accentSoft, 16f, withAlpha(palette.accent, 0x44), 0.8f),
                null
            )
            setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(12), ctx.dp(12))
            isClickable = true
            setOnClickListener { listener.onResumePage() }
            addView(ctx.iconView(R.drawable.ic_reader, palette.accent, 20))
            val column = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ctx.dp(11), 0, ctx.dp(8), 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            column.addView(ctx.textView("CONTINUAR LEYENDO", 9.5f, palette.accent, Faces.medium).apply {
                letterSpacing = 0.12f
            })
            column.addView(ctx.textView(title, 13.5f, palette.text, Faces.medium).apply {
                setPadding(0, ctx.dp(3), 0, 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            addView(column)
            addView(ctx.iconView(R.drawable.ic_chevron_right, palette.accent, 18))
        }
    }

    private fun recentRow(recent: Recent): View {
        val ctx = context
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(12), ctx.dp(12))
            background = borderlessRipple(if (palette.dark) 0x1FFFFFFF else 0x0F000000)
            isClickable = true
            setOnClickListener { listener.onOpenRecent(recent) }
            setOnLongClickListener {
                listener.onRemoveRecent(recent)
                true
            }
        }
        val iconRes = when (recent.kind) {
            "remote" -> R.drawable.ic_globe
            "tree" -> R.drawable.ic_folder
            else -> R.drawable.ic_file
        }
        row.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = ctx.roundRect(palette.raised, 12f)
            layoutParams = LinearLayout.LayoutParams(ctx.dp(36), ctx.dp(36))
            addView(ctx.iconView(iconRes, palette.muted, 18))
        })
        val text = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(12), 0, ctx.dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        text.addView(ctx.textView(recent.title, 13.8f, palette.text, Faces.medium).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        val meta = buildString {
            append(relativeTime(recent.time))
            if (recent.detail.isNotBlank()) append("  ·  ").append(recent.detail)
        }
        text.addView(ctx.textView(meta, 10.8f, palette.muted).apply {
            setPadding(0, ctx.dp(3), 0, 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        row.addView(text)
        row.addView(ctx.iconView(R.drawable.ic_chevron_right, withAlpha(palette.muted, 0x88), 16))
        return row
    }

    private fun emptyRecents(): View {
        val ctx = context
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundRect(palette.surface, 18f, palette.line, 0.8f)
            setPadding(ctx.dp(18), ctx.dp(18), ctx.dp(18), ctx.dp(18))
            addView(ctx.textView("Todavía no hay nada aquí.", 14.5f, palette.text, Faces.medium))
            addView(ctx.textView(
                "Cuando abras un HTML, una carpeta o un enlace, aparecerá en esta lista para volver en un toque.",
                12.5f,
                palette.muted,
                Faces.sans,
                1.4f
            ).apply { setPadding(0, ctx.dp(6), 0, 0) })
        }
    }

    private fun explainCard(): View {
        val ctx = context
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundRect(palette.surface, 20f, palette.line, 0.8f)
            setPadding(ctx.dp(18), ctx.dp(8), ctx.dp(18), ctx.dp(8))
        }
        val rows = listOf(
            Triple(R.drawable.ic_search, "Detecta", "Lee el HTML y comprueba cada recurso antes de mostrarlo."),
            Triple(R.drawable.ic_server, "Sirve", "Con módulos, fetch o rutas absolutas levanta un servidor privado en 127.0.0.1."),
            Triple(R.drawable.ic_reader, "Muestra", "Sin barra de navegador. Solo la página, el texto y lo que necesites.")
        )
        rows.forEachIndexed { index, (icon, title, description) ->
            if (index > 0) card.addView(View(ctx).apply {
                setBackgroundColor(palette.line)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).also {
                    it.leftMargin = ctx.dp(34)
                }
            })
            card.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, ctx.dp(14), 0, ctx.dp(14))
                addView(ctx.iconView(icon, palette.accent, 18).apply { alpha = 0.9f })
                val text = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(ctx.dp(14), 0, 0, 0)
                }
                text.addView(ctx.textView(title, 13.5f, palette.text, Faces.medium))
                text.addView(ctx.textView(description, 12f, palette.muted, Faces.sans, 1.35f).apply {
                    setPadding(0, ctx.dp(3), 0, 0)
                })
                addView(text)
            })
        }
        return card
    }

    private fun animatePress(view: View) {
        view.animate().scaleX(0.985f).scaleY(0.985f).setDuration(80).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }.start()
    }

    private fun relativeTime(time: Long): String {
        if (time <= 0) return ""
        val diff = System.currentTimeMillis() - time
        return when {
            diff < 60_000 -> "ahora"
            diff < 3_600_000 -> "hace ${diff / 60_000} min"
            diff < 86_400_000 -> "hace ${diff / 3_600_000} h"
            diff < 172_800_000 -> "ayer"
            diff < 604_800_000 -> "hace ${diff / 86_400_000} días"
            else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(time))
        }
    }
}
