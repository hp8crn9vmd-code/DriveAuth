// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.roundToInt

/** Colours and small view helpers for the car screens: dark navy with a cyan accent. */
internal object Ui {
    val BG = Color.rgb(11, 18, 32)
    val SURFACE = Color.rgb(16, 26, 46)
    val RAISED = Color.rgb(28, 42, 68)
    val ACTIVE = Color.rgb(31, 51, 84)
    val LINE = Color.rgb(28, 42, 68)
    val TEXT = Color.rgb(230, 237, 247)
    val MUTED = Color.rgb(159, 176, 200)
    val ACCENT = Color.rgb(56, 189, 248)
    val ON_ACCENT = Color.rgb(11, 18, 32)
    val OK = Color.rgb(52, 211, 153)

    fun dp(context: Context, value: Number): Int = (value.toFloat() * context.resources.displayMetrics.density).roundToInt()

    fun shape(context: Context, color: Int, radiusDp: Number, outline: Boolean = false) = GradientDrawable().apply {
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(color)
        if (outline) setStroke(dp(context, 1), LINE)
    }

    fun card(context: Context) = shape(context, SURFACE, 16, outline = true)

    fun text(context: Context, value: CharSequence, sp: Float, color: Int = TEXT, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = sp
        setTextColor(color)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    /** A caption in small capitals, as used above widgets. */
    fun caption(context: Context, value: String) = text(context, value.uppercase(), 11f, MUTED).apply { letterSpacing = 0.08f }

    fun iconButton(
        context: Context,
        icon: Int,
        description: String,
        sizeDp: Int,
        background: Int = Color.TRANSPARENT,
        tint: Int = MUTED,
        radiusDp: Number = 14,
    ) = ImageButton(context).apply {
        setImageResource(icon)
        contentDescription = description
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val pad = dp(context, sizeDp) / 4
        setPadding(pad, pad, pad, pad)
        this.background = shape(context, background, radiusDp)
        minimumWidth = dp(context, sizeDp)
        minimumHeight = dp(context, sizeDp)
    }

    /** A pill-shaped text button. */
    fun pill(context: Context, value: String, filled: Boolean) = TextView(context).apply {
        text = value
        textSize = 13f
        gravity = android.view.Gravity.CENTER
        setTextColor(if (filled) ON_ACCENT else TEXT)
        background = if (filled) shape(context, ACCENT, 20) else shape(context, SURFACE, 20, outline = true)
        val h = dp(context, 14)
        setPadding(h, 0, h, 0)
        minHeight = dp(context, 40)
        isClickable = true
        isFocusable = true
    }
}
