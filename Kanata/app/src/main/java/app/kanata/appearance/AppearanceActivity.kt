package app.kanata.appearance

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.updatePadding
import app.kanata.R
import app.kanata.databinding.ActivityAppearanceBinding
import app.kanata.initActivity
import app.kanata.navBarHeight
import app.kanata.px
import app.kanata.statusBarHeight

/**
 * The Appearance Studio. Everything here is applied at once: a choice that changes the theme recreates this
 * one light screen, and the screens underneath pick the change up when they are returned to, so nothing
 * heavy is rebuilt while the user is still trying things out.
 */
class AppearanceActivity : AppCompatActivity() {
    private lateinit var binding: ActivityAppearanceBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppearanceBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initActivity(this)
        binding.appearanceContainer.updatePadding(
            top = statusBarHeight,
            bottom = binding.appearanceContainer.paddingBottom + navBarHeight
        )
        binding.appearanceBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        // These controls show the engine's state, which outlives this screen. Letting the framework restore their
        // old checked state after a recreate would fire their listeners and undo the choice just made
        listOf(
            binding.appearanceDaily, binding.appearanceBackground, binding.appearanceMotion, binding.appearanceHomeAuto,
            binding.appearanceGlassSolid, binding.appearanceGlassBalanced, binding.appearanceGlassClear,
        ).forEach { it.isSaveEnabled = false }

        atmospheres()
        accents()
        glass()
        home()

        binding.appearanceDaily.isChecked = Appearance.autoAtmosphere
        binding.appearanceDaily.setOnCheckedChangeListener { _, checked ->
            if (checked == Appearance.autoAtmosphere) return@setOnCheckedChangeListener
            val before = Appearance.atmosphere
            Appearance.autoAtmosphere = checked
            // Turning rotation back on may bring in today's atmosphere straight away
            if (Appearance.atmosphere != before) restyle() else atmospheres()
        }
        binding.appearanceBackground.isChecked = Appearance.backgroundEffects
        binding.appearanceBackground.setOnCheckedChangeListener { _, checked ->
            if (checked != Appearance.backgroundEffects) {
                Appearance.backgroundEffects = checked
                restyle()
            }
        }
        binding.appearanceMotion.isChecked = Appearance.motionEffects
        binding.appearanceMotion.setOnCheckedChangeListener { _, checked -> Appearance.motionEffects = checked }
    }

    /** Re-creates this screen in the new look, without the slide of a fresh activity */
    private fun restyle() {
        recreate()
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private fun rounded(view: View, radius: Float) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) = outline.setRoundRect(0, 0, v.width, v.height, radius)
        }
        view.clipToOutline = true
    }

    private fun atmospheres() {
        val row = binding.appearanceAtmospheres
        row.removeAllViews()
        val current = Appearance.atmosphere
        val accent = themeColor(androidx.appcompat.R.attr.colorPrimary)
        Atmosphere.values().forEach { atmosphere ->
            val selected = atmosphere == current
            val tile = FrameLayout(this).apply {
                background = AmbientDrawable.preview(this@AppearanceActivity, atmosphere)
                rounded(this, 20f.px.toFloat())
                // The selected atmosphere wears a ring in the accent
                foreground = GradientDrawable().apply {
                    cornerRadius = 20f.px.toFloat()
                    setColor(Color.TRANSPARENT)
                    setStroke(if (selected) 2f.px else 1f.px, if (selected) accent else themeColor(R.attr.kanataHairline))
                }
            }
            val label = TextView(this).apply {
                setText(atmosphere.label)
                textSize = 13f
                typeface = ResourcesCompat.getFont(context, if (selected) R.font.poppins_semi_bold else R.font.poppins)
                setTextColor(ContextCompat.getColor(context, if (selected) R.color.bg_opp else R.color.text_secondary))
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                contentDescription = getString(atmosphere.label) + ". " + getString(atmosphere.blurb)
                isClickable = true
                isFocusable = true
                isSelected = selected
                setPadding(4f.px, 0, 4f.px, 0)
                addView(tile, LinearLayout.LayoutParams(92f.px, 124f.px))
                addView(label, LinearLayout.LayoutParams(92f.px, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8f.px })
                setOnClickListener {
                    if (atmosphere == Appearance.atmosphere && !Appearance.autoAtmosphere) return@setOnClickListener
                    val before = Appearance.atmosphere
                    Appearance.atmosphere = atmosphere
                    if (before != atmosphere) restyle() else {
                        binding.appearanceDaily.isChecked = false
                    }
                }
            }
            row.addView(cell)
            if (selected) binding.appearanceAtmosphereScroll.post {
                binding.appearanceAtmosphereScroll.scrollTo((cell.left - 96f.px).coerceAtLeast(0), 0)
            }
        }
    }

    private fun accentColor(context: Context, accent: Accent): Int {
        if (accent == Accent.AUTO) {
            // What the atmosphere itself would use
            val a = context.obtainStyledAttributes(Appearance.atmosphere.overlay, intArrayOf(R.attr.kanataAccent))
            return a.getColor(0, Color.GRAY).also { a.recycle() }
        }
        val a = context.obtainStyledAttributes(accent.overlay, intArrayOf(R.attr.kanataAccent))
        return a.getColor(0, Color.GRAY).also { a.recycle() }
    }

    private fun accents() {
        val row = binding.appearanceAccents
        row.removeAllViews()
        val current = Appearance.accent
        binding.appearanceAccentName.setText(current.label)
        Accent.values().forEach { accent ->
            val color = accentColor(this, accent)
            val dot = ImageView(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                }
                if (accent == current) {
                    setImageResource(R.drawable.ic_round_done_24)
                    // A tick that reads on both pale and deep accents
                    setColorFilter(if (androidx.core.graphics.ColorUtils.calculateLuminance(color) > 0.5) Color.BLACK else Color.WHITE)
                    scaleType = ImageView.ScaleType.CENTER
                }
            }
            val cell = FrameLayout(this).apply {
                contentDescription = getString(accent.label)
                isClickable = true
                isFocusable = true
                isSelected = accent == current
                addView(dot, FrameLayout.LayoutParams(32f.px, 32f.px, Gravity.CENTER))
                setOnClickListener {
                    if (accent == Appearance.accent) return@setOnClickListener
                    Appearance.accent = accent
                    restyle()
                }
            }
            row.addView(cell, LinearLayout.LayoutParams(0, 48f.px, 1f))
        }
    }

    private fun glass() {
        binding.appearanceGlass.check(
            when (Appearance.glassIntensity) {
                Appearance.GLASS_SOLID -> R.id.appearanceGlassSolid
                Appearance.GLASS_CLEAR -> R.id.appearanceGlassClear
                else                   -> R.id.appearanceGlassBalanced
            }
        )
        binding.appearanceGlass.setOnCheckedStateChangeListener { _, ids ->
            Appearance.glassIntensity = when (ids.firstOrNull()) {
                R.id.appearanceGlassSolid -> Appearance.GLASS_SOLID
                R.id.appearanceGlassClear -> Appearance.GLASS_CLEAR
                else                      -> Appearance.GLASS_BALANCED
            }
        }
    }

    private fun home() {
        val list = binding.appearanceHomeLayouts
        fun render() {
            list.removeAllViews()
            val auto = Appearance.autoHome
            val pinned = Appearance.pinnedHome
            HomeLayout.values().forEach { layout ->
                val row = layoutInflater.inflate(R.layout.item_appearance_option, list, false)
                row.findViewById<TextView>(R.id.optionTitle).setText(layout.label)
                row.findViewById<TextView>(R.id.optionDesc).setText(layout.blurb)
                row.findViewById<View>(R.id.optionCheck).visibility = if (layout == pinned) View.VISIBLE else View.INVISIBLE
                row.isSelected = layout == pinned
                // While Home composes itself the list shows what it can pick from; choosing one pins it
                row.alpha = if (auto) 0.6f else 1f
                row.setOnClickListener {
                    Appearance.pinnedHome = layout
                    binding.appearanceHomeAuto.isChecked = false
                    Appearance.homeChanged()
                    render()
                }
                list.addView(View(this).apply { setBackgroundColor(themeColor(R.attr.kanataHairline)) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1f.px.coerceAtLeast(1)).apply { marginStart = 16f.px })
                list.addView(row)
            }
        }
        binding.appearanceHomeAuto.isChecked = Appearance.autoHome
        binding.appearanceHomeAuto.setOnCheckedChangeListener { _, checked ->
            if (checked != Appearance.autoHome) {
                Appearance.autoHome = checked
                Appearance.homeChanged()
            }
            render()
        }
        render()
    }
}
