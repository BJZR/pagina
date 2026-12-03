package dev.pagina.html.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** Control segmentado minimalista. */
fun Context.segmented(
    options: List<String>,
    selected: Int,
    palette: Palette,
    onSelect: (Int) -> Unit
): LinearLayout {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        background = roundRect(palette.raised, 13f)
        setPadding(dp(3), dp(3), dp(3), dp(3))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    val labels = ArrayList<TextView>()
    options.forEachIndexed { index, label ->
        val tv = textView(label, 12.5f, palette.muted, Faces.medium).apply {
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(9), dp(6), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                labels.forEachIndexed { i, item ->
                    val active = i == index
                    item.setTextColor(if (active) palette.text else palette.muted)
                    item.background = if (active) roundRect(palette.surface, 10f) else null
                }
                onSelect(index)
            }
        }
        labels += tv
        row.addView(tv)
    }
    labels.getOrNull(selected)?.let {
        it.setTextColor(palette.text)
        it.background = roundRect(palette.surface, 10f)
    }
    return row
}

/** Fila con título, descripción y switch. */
fun Context.switchRow(
    title: String,
    description: String?,
    checked: Boolean,
    palette: Palette,
    onChange: (Boolean) -> Unit
): LinearLayout {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(11), 0, dp(11))
    }
    val texts = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    texts.addView(textView(title, 14.5f, palette.text, Faces.medium))
    if (!description.isNullOrBlank()) {
        texts.addView(textView(description, 12f, palette.muted).apply {
            setPadding(0, dp(3), 0, 0)
        })
    }
    val sw = Switch(this).apply {
        isChecked = checked
        buttonTintList = ColorStateList.valueOf(palette.accent)
        thumbTintList = ColorStateList.valueOf(if (checked) palette.accent else palette.muted)
        trackTintList = ColorStateList.valueOf(
            if (checked) withAlpha(palette.accent, 0x66) else withAlpha(palette.muted, 0x44)
        )
        setOnCheckedChangeListener { _, value ->
            thumbTintList = ColorStateList.valueOf(if (value) palette.accent else palette.muted)
            trackTintList = ColorStateList.valueOf(
                if (value) withAlpha(palette.accent, 0x66) else withAlpha(palette.muted, 0x44)
            )
            onChange(value)
        }
    }
    row.addView(texts)
    row.addView(sw)
    return row
}

fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

/** Fila de acción con icono, dos líneas y estado opcional. */
fun Context.actionRow(
    iconRes: Int,
    title: String,
    description: String?,
    palette: Palette,
    trailing: String? = null,
    onClick: () -> Unit
): LinearLayout {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = borderlessRipple(if (palette.dark) 0x22FFFFFF else 0x14000000)
        isClickable = true
        setOnClickListener { onClick() }
    }
    row.addView(iconView(iconRes, palette.muted, 21).apply {
        (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(14)
    })
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    column.addView(textView(title, 14.5f, palette.text, Faces.medium))
    if (!description.isNullOrBlank()) {
        column.addView(textView(description, 12f, palette.muted).apply {
            setPadding(0, dp(3), 0, 0)
        })
    }
    row.addView(column)
    if (!trailing.isNullOrBlank()) {
        row.addView(textView(trailing, 12f, palette.muted).apply {
            setPadding(dp(10), 0, dp(2), 0)
        })
    }
    return row
}

fun Context.cardBlock(
    palette: Palette,
    paddingDp: Int = 16,
    builder: (LinearLayout) -> Unit
): LinearLayout {
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundRect(palette.raised, 18f)
        setPadding(dp(paddingDp), dp(paddingDp), dp(paddingDp), dp(paddingDp))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    builder(card)
    return card
}

fun Context.label(text: String, palette: Palette): TextView =
    textView(text.uppercase(), 10.5f, palette.muted, Faces.medium).apply {
        letterSpacing = 0.12f
        setPadding(0, 0, 0, dp(8))
    }

fun View.addTo(parent: LinearLayout, width: Int, height: Int, weight: Float = 0f): View {
    parent.addView(this, LinearLayout.LayoutParams(width, height, weight))
    return this
}
