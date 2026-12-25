package nafa.nekolabs.mine

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView

object Palette {
    val background = Color.parseColor("#0F1512")
    val card = Color.parseColor("#18211C")
    val raised = Color.parseColor("#243129")
    val green = Color.parseColor("#4ADE80")
    val red = Color.parseColor("#F87171")
    val amber = Color.parseColor("#FBBF24")
    val text = Color.parseColor("#E7F0EA")
    val muted = Color.parseColor("#8FA398")
}

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun Context.shape(color: Int, radius: Int = 14) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Context.label(value: String, size: Float = 14f, color: Int = Palette.text, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

fun Context.button(value: String, color: Int = Palette.raised, action: () -> Unit) =
    label(value, 14f, if (color == Palette.raised) Palette.text else Palette.background, true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(44)
        setPadding(dp(8), dp(8), dp(8), dp(8))
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape(color, 12), null)
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

fun TextView.enable(value: Boolean) {
    isEnabled = value
    alpha = if (value) 1f else 0.35f
}

fun LinearLayout.card(title: String? = null): LinearLayout {
    val box = context.column().apply {
        background = context.shape(Palette.card)
        setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(14))
    }
    if (title != null) box.addView(context.label(title, 12f, Palette.muted, true))
    addView(box, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = context.dp(10) })
    return box
}

/** Tombol sejajar dengan lebar sama. */
fun LinearLayout.row(vararg views: TextView) {
    val line = LinearLayout(context)
    views.forEachIndexed { i, view ->
        line.addView(view, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            if (i > 0) marginStart = context.dp(8)
        })
    }
    addView(line, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(8) })
}

fun LinearLayout.pairs(values: List<Pair<String, String>>) {
    values.forEach { (key, value) ->
        val line = LinearLayout(context)
        line.addView(context.label(key, 13f, Palette.muted), LinearLayout.LayoutParams(0, WRAP_CONTENT, 2f))
        line.addView(context.label(value, 13f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 3f))
        line.setPadding(0, context.dp(5), 0, 0)
        addView(line)
    }
}
