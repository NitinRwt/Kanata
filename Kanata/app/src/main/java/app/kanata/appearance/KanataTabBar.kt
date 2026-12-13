package app.kanata.appearance

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.ImageViewCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import app.kanata.R

/**
 * The main tab bar: icon and label per tab, with a soft lens that slides under the selected one. It sits inside
 * a GlassBottomBar, which supplies the glass. Tabs never move or change; only the lens does.
 */
class KanataTabBar @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    private class Tab(val view: LinearLayout, val icon: ImageView, val label: TextView)

    private val tabs = ArrayList<Tab>()
    private val accent = context.themeColor(androidx.appcompat.R.attr.colorPrimary)
    private val idle = ContextCompat.getColor(context, R.color.text_secondary)
    private val lens = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(accent, 36) }
    private val lensRect = RectF()
    private val inset = resources.getDimension(R.dimen.space_xs) + resources.getDimension(R.dimen.space_xxs)
    private var lensX = -1f
    private var animator: ValueAnimator? = null

    var selectedIndex = -1
        private set
    var onTabSelected: ((Int) -> Unit)? = null
    var onTabReselected: ((Int) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        setWillNotDraw(false)
        clipChildren = false
    }

    fun addTab(@DrawableRes icon: Int, @StringRes title: Int) {
        val index = tabs.size
        val image = ImageView(context).apply {
            setImageResource(icon)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val text = TextView(context).apply {
            setText(title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
            includeFontPadding = false
            maxLines = 1
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val size = resources.getDimensionPixelSize(R.dimen.space_2xl)
        val view = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = context.getString(title)
            addView(image, LayoutParams(size, size))
            addView(text, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = resources.getDimensionPixelSize(R.dimen.space_xxs)
            })
            setOnClickListener {
                if (index == selectedIndex) onTabReselected?.invoke(index)
                else {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    selectTabAt(index)
                }
            }
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = "android.widget.Button"
                    info.isSelected = index == selectedIndex
                }
            }
        }
        tabs += Tab(view, image, text)
        addView(view, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        tint(index, false)
    }

    private fun tint(index: Int, selected: Boolean) = tabs[index].run {
        val color = if (selected) accent else idle
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(color))
        label.setTextColor(color)
        view.isSelected = selected
    }

    /** Selects a tab and tells the listener, as a tap would */
    fun selectTabAt(index: Int, animate: Boolean = true) {
        if (index !in tabs.indices || index == selectedIndex) return
        if (selectedIndex in tabs.indices) tint(selectedIndex, false)
        selectedIndex = index
        tint(index, true)
        moveLens(animate && isLaidOut && lensX >= 0f && Appearance.motionEnabled(context))
        onTabSelected?.invoke(index)
    }

    private fun targetX() = tabs.getOrNull(selectedIndex)?.view?.left?.toFloat() ?: -1f

    private fun moveLens(animate: Boolean) {
        animator?.cancel()
        val target = targetX()
        if (!animate) {
            lensX = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(lensX, target).apply {
            duration = resources.getInteger(R.integer.motion_medium).toLong()
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener {
                lensX = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (animator?.isRunning != true) lensX = targetX()
    }

    override fun onDraw(canvas: Canvas) {
        val tab = tabs.getOrNull(selectedIndex)?.view ?: return
        if (lensX < 0f) return
        lensRect.set(lensX + inset, inset, lensX + tab.width - inset, height - inset)
        val radius = lensRect.height() / 2
        canvas.drawRoundRect(lensRect, radius, radius, lens)
    }
}
