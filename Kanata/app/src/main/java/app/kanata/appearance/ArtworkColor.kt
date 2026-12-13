package app.kanata.appearance

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.ColorInt
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition

/**
 * The colour a piece of artwork lights the screen with. The image is decoded at 24px through Glide (which
 * reuses its disk cache, so there is no second download), its pixels are sorted into twelve hue buckets
 * weighted by how colourful they are, and the heaviest bucket's average wins. Results are cached per URL.
 */
object ArtworkColor {
    private const val SIZE = 24
    private val cache = LruCache<String, Int>(200)

    fun cached(url: String?): Int? = url?.let { cache.get(it) }

    /** Calls [onColor] on the main thread with the artwork's ambient colour, straight away if it is cached */
    fun load(view: ImageView, url: String?, onColor: (Int) -> Unit) {
        if (url.isNullOrEmpty()) return
        cache.get(url)?.let { onColor(it); return }
        val context = view.context.applicationContext
        Glide.with(context).asBitmap().load(url).override(SIZE).diskCacheStrategy(DiskCacheStrategy.ALL)
            .into(object : CustomTarget<Bitmap>(SIZE, SIZE) {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    val color = extract(resource)
                    cache.put(url, color)
                    if (view.isAttachedToWindow) onColor(color)
                }

                override fun onLoadCleared(placeholder: Drawable?) {}
            })
    }

    @ColorInt
    fun extract(bitmap: Bitmap): Int {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val weight = FloatArray(12)
        val r = FloatArray(12)
        val g = FloatArray(12)
        val b = FloatArray(12)
        val hsv = FloatArray(3)
        for (p in pixels) {
            Color.colorToHSV(p, hsv)
            // Greys, near-blacks and blown highlights say nothing about the artwork's mood
            if (hsv[1] < 0.18f || hsv[2] < 0.2f) continue
            val bucket = (hsv[0] / 30f).toInt().coerceIn(0, 11)
            val wgt = hsv[1] * (0.4f + hsv[2] * 0.6f)
            weight[bucket] += wgt
            r[bucket] += Color.red(p) * wgt
            g[bucket] += Color.green(p) * wgt
            b[bucket] += Color.blue(p) * wgt
        }
        val best = weight.indices.maxByOrNull { weight[it] } ?: 0
        if (weight[best] <= 0f) return Color.GRAY
        val color = Color.rgb((r[best] / weight[best]).toInt(), (g[best] / weight[best]).toInt(), (b[best] / weight[best]).toInt())
        // Even out brightness so pale and very dark covers light the screen about as much as each other
        Color.colorToHSV(color, hsv)
        hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.6f, 0.9f)
        return Color.HSVToColor(hsv)
    }
}
