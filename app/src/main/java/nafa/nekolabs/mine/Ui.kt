package nafa.nekolabs.mine

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView

object Palette {
    val card = Color.parseColor("#2E2E30")
    val raised = Color.parseColor("#6E6E72")
    val green = Color.parseColor("#6CC64A")
    val red = Color.parseColor("#FF6B5E")
    val amber = Color.parseColor("#FFC83D")
    val text = Color.WHITE
    val muted = Color.parseColor("#C9C9CE")
}

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun Context.shape(color: Int) = Bevel(color, dp(2))

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Context.label(value: String, size: Float = 14f, color: Int = Palette.text, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

fun Context.button(value: String, color: Int = Palette.raised, action: () -> Unit) =
    label(value, 14f, Palette.text, true).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setShadowLayer(0.1f, dp(2).toFloat(), dp(2).toFloat(), Color.BLACK)
        gravity = Gravity.CENTER
        minHeight = dp(48)
        setPadding(dp(8), dp(8), dp(8), dp(10))
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), Bevel(color, dp(2), true))
            addState(intArrayOf(), Bevel(color, dp(2)))
        }
        isClickable = true
        isFocusable = true
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            action()
        }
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
    if (title != null) box.addView(context.label(title, 14f, Palette.amber, true))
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
        line.addView(context.label(key, 14f, Palette.muted), LinearLayout.LayoutParams(0, WRAP_CONTENT, 2f))
        line.addView(context.label(value, 14f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 3f))
        line.setPadding(0, context.dp(5), 0, 0)
        addView(line)
    }
}
