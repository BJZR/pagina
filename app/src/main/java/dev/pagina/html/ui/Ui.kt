package dev.pagina.html.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Paleta calculada en tiempo de ejecución: la app puede ser oscura aunque el
 * sistema esté en claro (y viceversa) sin depender de AppCompat.
 */
data class Palette(
    val dark: Boolean,
    val bg: Int,
    val surface: Int,
    val raised: Int,
    val text: Int,
    val muted: Int,
    val line: Int,
    val accent: Int,
    val onAccent: Int,
    val accentSoft: Int,
    val danger: Int,
    val ok: Int,
    val codeBg: Int
) {
    companion object {
        val Dark = Palette(
            dark = true,
            bg = 0xFF0A0B0D.toInt(),
            surface = 0xFF14161A.toInt(),
            raised = 0xFF1D2026.toInt(),
            text = 0xFFEDEEF0.toInt(),
            muted = 0xFF9AA1AC.toInt(),
            line = 0xFF272B33.toInt(),
            accent = 0xFF8FA8FF.toInt(),
            onAccent = 0xFF0A0F22.toInt(),
            accentSoft = 0x268FA8FF,
            danger = 0xFFFF8A80.toInt(),
            ok = 0xFF7BD8A6.toInt(),
            codeBg = 0xFF101216.toInt()
        )

        val Light = Palette(
            dark = false,
            bg = 0xFFF7F6F2.toInt(),
            surface = 0xFFFFFFFF.toInt(),
            raised = 0xFFEFEEE8.toInt(),
            text = 0xFF14161A.toInt(),
            muted = 0xFF6D727B.toInt(),
            line = 0xFFE3E2DA.toInt(),
            accent = 0xFF3659E8.toInt(),
            onAccent = 0xFFFFFFFF.toInt(),
            accentSoft = 0x143659E8,
            danger = 0xFFC43D3D.toInt(),
            ok = 0xFF2E8B62.toInt(),
            codeBg = 0xFFF0EFE9.toInt()
        )
    }
}

object Faces {
    val sans: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val serif: Typeface = Typeface.create("serif", Typeface.NORMAL)
    val serifBold: Typeface = Typeface.create("serif", Typeface.BOLD)
    val mono: Typeface = Typeface.MONOSPACE
}

val Context.density: Float get() = resources.displayMetrics.density

fun Context.dp(value: Float): Int = (value * density + 0.5f).toInt()
fun Context.dp(value: Int): Int = (value * density + 0.5f).toInt()

fun Context.roundRect(
    fill: Int,
    radiusDp: Float,
    strokeColor: Int? = null,
    strokeDp: Float = 0f
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    setColor(fill)
    cornerRadius = dp(radiusDp).toFloat()
    if (strokeColor != null && strokeDp > 0f) setStroke(dp(strokeDp), strokeColor)
}

fun borderlessRipple(color: Int): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(color), null, null)

fun Context.textView(
    text: CharSequence,
    sizeSp: Float,
    color: Int,
    face: Typeface = Faces.sans,
    lineSpacing: Float = 1f
): TextView = TextView(this).apply {
    this.text = text
    textSize = sizeSp
    setTextColor(color)
    typeface = face
    includeFontPadding = false
    setLineSpacing(0f, lineSpacing)
}

fun Context.iconButton(
    res: Int,
    tint: Int,
    palette: Palette,
    sizeDp: Int = 44,
    iconDp: Int = 22
): ImageButton = ImageButton(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(tint)
    background = borderlessRipple(if (palette.dark) 0x33FFFFFF else 0x22000000)
    val pad = dp((sizeDp - iconDp - 6) / 2f)
    setPadding(pad, pad, pad, pad)
    scaleType = ImageView.ScaleType.FIT_CENTER
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    contentDescription = null
}

fun Context.iconView(res: Int, tint: Int, sizeDp: Int): ImageView = ImageView(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(tint)
    scaleType = ImageView.ScaleType.FIT_CENTER
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
}

fun Context.space(heightDp: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        dp(heightDp)
    )
}

fun Context.divider(color: Int, startPadDp: Int = 0): View = View(this).apply {
    setBackgroundColor(color)
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        dp(0.7f).coerceAtLeast(1)
    ).also { it.leftMargin = dp(startPadDp) }
}

fun Context.linear(vertical: Boolean = true): LinearLayout = LinearLayout(this).apply {
    orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
    layoutParams = LinearLayout.LayoutParams(
        if (vertical) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
        if (vertical) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.WRAP_CONTENT
    )
}

fun Context.pill(text: CharSequence, fg: Int, bg: Int, sizeSp: Float = 11f): TextView =
    textView(text, sizeSp, fg, Faces.medium).apply {
        background = roundRect(bg, 99f)
        setPadding(dp(9), dp(4), dp(9), dp(4))
        gravity = Gravity.CENTER
    }

fun View.margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) {
    val lp = layoutParams
    if (lp is ViewGroup.MarginLayoutParams) {
        lp.setMargins(dpCompat(left), dpCompat(top), dpCompat(right), dpCompat(bottom))
        layoutParams = lp
    }
}

private fun View.dpCompat(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.dpF(value: Float): Float = value * density
