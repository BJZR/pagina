package dev.pagina.html.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** Línea de progreso de 2dp hecha a mano (sin ProgressBar). */
class LoadingBar(context: Context, private val palette: Palette) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fraction = 0f
    private var wanted = false

    init {
        layoutParams = android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            context.dp(2)
        )
        alpha = 0f
        setWillNotDraw(false)
    }

    fun report(progress: Int) {
        fraction = (progress.coerceIn(0, 100) / 100f)
        if (progress in 1..99) show()
        invalidate()
        if (progress >= 100) hide()
    }

    fun show() {
        wanted = true
        animate().cancel()
        animate().alpha(1f).setDuration(120).start()
    }

    fun hide() {
        wanted = false
        animate().cancel()
        animate().alpha(0f).setDuration(240).start()
    }

    override fun onDraw(canvas: Canvas) {
        if (!wanted && alpha < 0.05f) return
        paint.color = palette.line
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = palette.accent
        canvas.drawRect(0f, 0f, width * fraction, height.toFloat(), paint)
    }
}
