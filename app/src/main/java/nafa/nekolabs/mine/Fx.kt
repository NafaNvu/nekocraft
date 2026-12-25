package nafa.nekolabs.mine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.random.Random

/** Tekstur piksel buatan sendiri (16x16), diperbesar tanpa dihaluskan. */
object Blocks {
    private fun tile(seed: Int, colors: List<String>): Bitmap {
        val random = Random(seed)
        val parsed = colors.map { Color.parseColor(it) }
        return Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until 16) for (y in 0 until 16) setPixel(x, y, parsed[random.nextInt(parsed.size)])
        }
    }

    private val dirt by lazy { tile(7, listOf("#2A1D13", "#322317", "#3A291B", "#2E2015", "#26190F")) }
    private val grass by lazy { tile(3, listOf("#5B9B37", "#6BB043", "#4F8A2F", "#7CC24E")) }
    private val soil by lazy { tile(5, listOf("#6F4B2F", "#805737", "#5E3F27", "#8C6240")) }

    private fun paint(bitmap: Bitmap, scale: Float) = Paint().apply {
        shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also {
            it.setLocalMatrix(android.graphics.Matrix().apply { setScale(scale, scale) })
        }
        isFilterBitmap = false
    }

    fun dirt(scale: Float) = paint(dirt, scale)
    fun grass(scale: Float) = paint(grass, scale)
    fun soil(scale: Float) = paint(soil, scale)

    fun background(context: Context): Drawable = object : Drawable() {
        private val brush = dirt(context.dp(3).toFloat())
        override fun draw(canvas: Canvas) = canvas.drawRect(bounds, brush)
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }
}

/** Kotak timbul bergaya blok: garis hitam, sisi terang di atas/kiri, gelap di bawah/kanan. */
class Bevel(private val color: Int, private val edge: Int, private val pressed: Boolean = false) : Drawable() {
    private val paint = Paint()

    private fun shade(amount: Float): Int {
        val target = if (amount > 0) 255 else 0
        val t = kotlin.math.abs(amount)
        fun mix(c: Int) = (c + (target - c) * t).toInt()
        return Color.rgb(mix(Color.red(color)), mix(Color.green(color)), mix(Color.blue(color)))
    }

    private fun Canvas.box(c: Int, l: Int, t: Int, r: Int, b: Int) {
        paint.color = c
        drawRect(Rect(l, t, r, b), paint)
    }

    override fun draw(canvas: Canvas) {
        val (l, t, r, b) = listOf(bounds.left, bounds.top, bounds.right, bounds.bottom)
        val e = edge
        canvas.box(Color.BLACK, l, t, r, b)
        canvas.box(shade(if (pressed) -0.4f else 0.35f), l + e, t + e, r - e, b - e)
        canvas.box(shade(if (pressed) 0.2f else -0.45f), l + 2 * e, t + 2 * e, r - e, b - e)
        canvas.box(if (pressed) shade(-0.15f) else color, l + 2 * e, t + 2 * e, r - 2 * e, b - 2 * e)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

/**
 * Pemandangan di atas: awan berjalan, tanah berumput, kucing, dan partikel saat server hidup.
 * Animasi hanya jalan selama terlihat dan efek dinyalakan (~15 fps).
 */
class Scene(context: Context) : View(context) {
    var running = false
        set(value) {
            field = value
            invalidate()
        }
    var effects = true
        set(value) {
            field = value
            invalidate()
        }

    private val unit = context.dp(4).toFloat()
    private val grass = Blocks.grass(unit)
    private val soil = Blocks.soil(unit)
    private val cat = BitmapFactory.decodeResource(resources, R.drawable.neko_cat)
    private val flat = Paint()
    private val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = context.dp(24).toFloat()
        color = Color.WHITE
        setShadowLayer(0.1f, context.dp(3).toFloat(), context.dp(3).toFloat(), Color.parseColor("#3F3F3F"))
    }
    private val sparks = FloatArray(14 * 3) { Random.nextFloat() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val ground = h - unit * 7
        val time = if (effects) (System.currentTimeMillis() % 600_000) / 1000f else 0f
        canvas.drawColor(Color.parseColor("#548CE6"))

        flat.color = Color.argb(210, 255, 255, 255)
        for (i in 0..2) {
            val x = (i * w / 2.3f + time * unit * (1.5f + i * 0.4f)) % (w + unit * 16) - unit * 16
            val y = unit * (2 + i * 3)
            canvas.drawRect(x, y, x + unit * 12, y + unit * 2, flat)
            canvas.drawRect(x + unit * 3, y - unit * 2, x + unit * 9, y, flat)
        }

        canvas.drawRect(0f, ground, w, h, soil)
        canvas.drawRect(0f, ground, w, ground + unit * 2.5f, grass)

        val size = h * 0.82f
        val left = w - size * cat.width / cat.height - unit * 3
        val hop = if (running && effects) kotlin.math.abs(kotlin.math.sin(time * 3)) * unit * 2 else 0f
        val target = android.graphics.RectF(left, ground - size + unit * 3 - hop, w - unit * 3, ground + unit * 3 - hop)
        canvas.drawBitmap(cat, null, target, null)

        canvas.drawText("NEKO CRAFT", unit * 4, ground - unit * 4, title)

        if (running && effects) {
            for (i in 0 until 14) {
                val phase = (time * (0.25f + sparks[i * 3] * 0.3f) + sparks[i * 3 + 1]) % 1f
                flat.color = Color.argb((255 * (1 - phase)).toInt(), 128, 255, 32)
                val x = sparks[i * 3 + 2] * w
                val y = ground - phase * ground
                canvas.drawRect(x, y, x + unit * 1.5f, y + unit * 1.5f, flat)
            }
        }
        if (effects && isShown) postInvalidateDelayed(66)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) invalidate()
    }
}

/** Bar kotak-kotak seperti bar XP. */
class BlockBar(context: Context, private val fraction: Float) : View(context) {
    private val paint = Paint()

    override fun onDraw(canvas: Canvas) {
        val count = 20
        val gap = context.dp(2).toFloat()
        val size = (width - gap * (count - 1)) / count
        val filled = (fraction.coerceIn(0f, 1f) * count + 0.5f).toInt()
        val color = if (fraction > 0.85f) Palette.red else if (fraction > 0.65f) Palette.amber else Palette.green
        for (i in 0 until count) {
            paint.color = if (i < filled) color else Color.BLACK
            canvas.drawRect(i * (size + gap), 0f, i * (size + gap) + size, height.toFloat(), paint)
        }
    }
}
