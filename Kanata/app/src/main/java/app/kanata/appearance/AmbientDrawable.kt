package app.kanata.appearance

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.animation.DecelerateInterpolator
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import app.kanata.R
import kotlin.math.max

/**
 * Layer 1 of the material system: the atmosphere's background and its ambient light. It is every screen's window
 * background, so content, glass and sheets all sit over the same lit space.
 *
 * The light is painted once into a bitmap an eighth of the screen's size and stretched: soft gradients lose
 * nothing to that, and a frame then costs one textured quad instead of several full-screen blended gradients.
 * It is repainted only when the bounds or colours change. [tintTo] shifts the light towards a piece of artwork.
 */
class AmbientDrawable(
    @ColorInt private val base: Int,
    @ColorInt private val glowA: Int,
    @ColorInt private val glowB: Int,
    private val style: Int,
    private val strength: Float,
) : Drawable() {

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private var bitmap: Bitmap? = null
    private var currentA = glowA
    private var currentB = glowB
    private var animator: ValueAnimator? = null

    /**
     * Whether light falls on the top of the screen. Screens that open with full-bleed artwork turn it off: the
     * artwork melts into the plain background colour, and light behind that edge would show as a seam
     */
    var topLight = true
        set(value) {
            if (field == value) return
            field = value
            bitmap?.let { paint(it.width, it.height) }
            invalidateSelf()
        }

    override fun onBoundsChange(bounds: Rect) {
        bitmap = null
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        if (strength <= 0f) {
            canvas.drawColor(base)
            return
        }
        val image = bitmap ?: paint(max(1, b.width() / SCALE), max(1, b.height() / SCALE)).also { bitmap = it }
        canvas.drawBitmap(image, null, b, paint)
    }

    private fun glow(canvas: Canvas, w: Int, h: Int, cx: Float, cy: Float, radius: Float, color: Int, alpha: Float) {
        if (!topLight && cy < 0.5f) return
        val start = ColorUtils.setAlphaComponent(color, (255 * alpha * strength).toInt().coerceIn(0, 255))
        brush.shader = RadialGradient(cx * w, cy * h, radius * max(w, h), start, ColorUtils.setAlphaComponent(color, 0), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), brush)
    }

    private fun paint(w: Int, h: Int): Bitmap {
        val image = bitmap?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(base)
        // Light reads stronger on a dark base than the same alpha does on a pale one
        val k = if (ColorUtils.calculateLuminance(base) < 0.5) 1f else 0.7f
        when (style) {
            // Aurora, Ocean: a band of light across the top, a second colour drifting in from the side
            1 -> {
                glow(canvas, w, h, 0.25f, -0.05f, 0.75f, currentA, 0.34f * k)
                glow(canvas, w, h, 0.95f, 0.18f, 0.6f, currentB, 0.26f * k)
                glow(canvas, w, h, 0.1f, 1.02f, 0.5f, currentB, 0.12f * k)
            }
            // Sunset: a low horizon glow, warm gold above it
            2 -> {
                glow(canvas, w, h, 0.5f, 1.08f, 0.85f, currentA, 0.36f * k)
                glow(canvas, w, h, 0.9f, 0.0f, 0.55f, currentB, 0.16f * k)
            }
            // Mist, Editorial: one soft, wide wash, hardly any colour
            3 -> {
                glow(canvas, w, h, 0.5f, 0.0f, 0.9f, currentA, 0.14f * k)
                glow(canvas, w, h, 0.5f, 1.0f, 0.8f, currentB, 0.10f * k)
            }
            // Obsidian: no colour at all, a faint lift at the top like a lit studio backdrop
            4 -> if (topLight) {
                val top = ColorUtils.setAlphaComponent(currentA, (255 * 0.07f * strength).toInt())
                brush.shader = LinearGradient(0f, 0f, 0f, h * 0.6f, top, ColorUtils.setAlphaComponent(currentA, 0), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), brush)
            }
            // Midnight: cinematic key light from the top corner, a cool fill opposite
            else -> {
                glow(canvas, w, h, 0.1f, 0.04f, 0.72f, currentA, 0.26f * k)
                glow(canvas, w, h, 1.0f, 0.82f, 0.7f, currentB, 0.22f * k)
            }
        }
        brush.shader = null
        return image
    }

    /** Shifts the key light towards [color] (pass null to return to the atmosphere's own light) */
    fun tintTo(@ColorInt color: Int?, animate: Boolean = true) {
        val targetA = color ?: glowA
        // The fill keeps a little of the atmosphere so the screen still belongs to it
        val targetB = if (color == null) glowB else ColorUtils.blendARGB(glowB, color, 0.45f)
        if (targetA == currentA && targetB == currentB) return
        animator?.cancel()
        if (!animate || strength <= 0f) {
            currentA = targetA
            currentB = targetB
            bitmap?.let { paint(it.width, it.height) }
            invalidateSelf()
            return
        }
        val fromA = currentA
        val fromB = currentB
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 700
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                currentA = ColorUtils.blendARGB(fromA, targetA, t)
                currentB = ColorUtils.blendARGB(fromB, targetB, t)
                bitmap?.let { b -> paint(b.width, b.height) }
                invalidateSelf()
            }
            start()
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE

    companion object {
        private const val SCALE = 8

        /** The ambient background of [context]'s theme (its atmosphere) */
        fun from(context: Context, strength: Float = if (Appearance.backgroundEffects) 1f else 0f) = AmbientDrawable(
            context.themeColor(R.attr.kanataBackground),
            context.themeColor(R.attr.kanataGlowA),
            context.themeColor(R.attr.kanataGlowB),
            context.themeInt(R.attr.kanataGlowStyle),
            strength,
        )

        /** The ambient background of an atmosphere that isn't the current one, for previews */
        fun preview(context: Context, atmosphere: Atmosphere): AmbientDrawable {
            val attrs = intArrayOf(R.attr.kanataBackground, R.attr.kanataGlowA, R.attr.kanataGlowB, R.attr.kanataGlowStyle).apply { sort() }
            val a = context.obtainStyledAttributes(atmosphere.overlay, attrs)
            fun at(attr: Int) = attrs.indexOf(attr)
            return AmbientDrawable(
                a.getColor(at(R.attr.kanataBackground), Color.BLACK),
                a.getColor(at(R.attr.kanataGlowA), Color.BLACK),
                a.getColor(at(R.attr.kanataGlowB), Color.BLACK),
                a.getInt(at(R.attr.kanataGlowStyle), 0),
                1.6f,
            ).also { a.recycle() }
        }

        /** The ambient background of the window [activity] shows, if it has one */
        fun of(activity: Activity?): AmbientDrawable? = activity?.window?.decorView?.background as? AmbientDrawable
    }
}
