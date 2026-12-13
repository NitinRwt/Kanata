package app.kanata.appearance

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import app.kanata.R
import java.util.Calendar
import java.util.Random
import java.util.TimeZone
import java.util.WeakHashMap

/** A curated visual atmosphere: background treatment, ambient lighting, glass tint and accent, as one theme overlay */
enum class Atmosphere(val key: String, @StringRes val label: Int, @StringRes val blurb: Int, @StyleRes val overlay: Int) {
    MIDNIGHT("midnight", R.string.atmosphere_midnight, R.string.atmosphere_midnight_desc, R.style.ThemeOverlay_Kanata_Atmosphere_Midnight),
    AURORA("aurora", R.string.atmosphere_aurora, R.string.atmosphere_aurora_desc, R.style.ThemeOverlay_Kanata_Atmosphere_Aurora),
    SUNSET("sunset", R.string.atmosphere_sunset, R.string.atmosphere_sunset_desc, R.style.ThemeOverlay_Kanata_Atmosphere_Sunset),
    MIST("mist", R.string.atmosphere_mist, R.string.atmosphere_mist_desc, R.style.ThemeOverlay_Kanata_Atmosphere_Mist),
    OBSIDIAN("obsidian", R.string.atmosphere_obsidian, R.string.atmosphere_obsidian_desc, R.style.ThemeOverlay_Kanata_Atmosphere_Obsidian),
    OCEAN("ocean", R.string.atmosphere_ocean, R.string.atmosphere_ocean_desc, R.style.ThemeOverlay_Kanata_Atmosphere_Ocean),
    EDITORIAL("editorial", R.string.atmosphere_editorial, R.string.atmosphere_editorial_desc, R.style.ThemeOverlay_Kanata_Atmosphere_Editorial);

    companion object {
        fun of(key: String?) = values().firstOrNull { it.key == key }
    }
}

/** The accent a user can pin. [AUTO] leaves the atmosphere's own accent in place */
enum class Accent(val key: String, @StringRes val label: Int, @StyleRes val overlay: Int) {
    AUTO("auto", R.string.accent_auto, 0),
    VERMILION("vermilion", R.string.accent_vermilion, R.style.ThemeOverlay_Kanata_Accent_Vermilion),
    INDIGO("indigo", R.string.accent_indigo, R.style.ThemeOverlay_Kanata_Accent_Indigo),
    GOLD("gold", R.string.accent_gold, R.style.ThemeOverlay_Kanata_Accent_Gold),
    JADE("jade", R.string.accent_jade, R.style.ThemeOverlay_Kanata_Accent_Jade),
    ROSE("rose", R.string.accent_rose, R.style.ThemeOverlay_Kanata_Accent_Rose),
    IVORY("ivory", R.string.accent_ivory, R.style.ThemeOverlay_Kanata_Accent_Ivory);

    companion object {
        fun of(key: String?) = values().firstOrNull { it.key == key } ?: AUTO
    }
}

/** How the home screen is composed. The sections are the same; what leads, and how it is shown, changes */
enum class HomeLayout(val key: String, @StringRes val label: Int, @StringRes val blurb: Int) {
    CINEMATIC("cinematic", R.string.home_layout_cinematic, R.string.home_layout_cinematic_desc),
    EDITORIAL("editorial", R.string.home_layout_editorial, R.string.home_layout_editorial_desc),
    ARTWORK("artwork", R.string.home_layout_artwork, R.string.home_layout_artwork_desc),
    CONTINUE("continue", R.string.home_layout_continue, R.string.home_layout_continue_desc),
    DISCOVERY("discovery", R.string.home_layout_discovery, R.string.home_layout_discovery_desc),
    FOR_YOU("for_you", R.string.home_layout_for_you, R.string.home_layout_for_you_desc);

    companion object {
        fun of(key: String?) = values().firstOrNull { it.key == key }
    }
}

/** What the home screen has to work with when a composition is chosen */
data class HomeContent(val hasContinue: Boolean, val hasRecommendations: Boolean, val hasDiscovery: Boolean)

/**
 * The Adaptive Experience Engine. It decides which [Atmosphere] the app wears and how Home is composed, so each
 * opening feels a little different while everything a user has learned stays where it was: only colour, light
 * and the order and presentation of Home's content adapt. Navigation, controls and type never move.
 *
 * Choices are deterministic. The atmosphere is fixed for a calendar day and the home composition for a process,
 * both are persisted, and both are read synchronously from a small preferences file, so nothing flickers and
 * the first frame is not delayed. A user can pin either in the Appearance Studio.
 */
object Appearance {
    private const val PREFS = "appearance"
    private const val AUTO_ATMOSPHERE = "auto_atmosphere"
    private const val ATMOSPHERE = "atmosphere"
    private const val DAY_ATMOSPHERE = "day_atmosphere"
    private const val DAY = "day"
    private const val ACCENT = "accent"
    private const val GLASS = "glass"
    private const val BACKGROUND = "background_effects"
    private const val MOTION = "motion"
    private const val AUTO_HOME = "auto_home"
    private const val HOME = "home"
    private const val LAST_HOME = "last_home"
    private const val LAUNCHES = "launches"
    private const val LAST_TAB = "last_tab"
    private const val WATCHED = "opened_anime"
    private const val READ = "opened_manga"
    private const val PICKS = "picked_"

    const val GLASS_SOLID = 0
    const val GLASS_BALANCED = 1
    const val GLASS_CLEAR = 2

    private lateinit var prefs: SharedPreferences
    private var sessionAtmosphere: Atmosphere? = null
    private var sessionHome: HomeLayout? = null
    private var launch = 0

    // Bumped whenever a setting that needs new themes changes; activities created under an older value recreate on resume
    private var generation = 0
    private val applied = WeakHashMap<Activity, Int>()

    fun init(app: Application) {
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        launch = prefs.getInt(LAUNCHES, 0) + 1
        prefs.edit().putInt(LAUNCHES, launch).apply()
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            // Runs inside Activity.onCreate, before any activity inflates its layout
            override fun onActivityCreated(activity: Activity, state: Bundle?) = applyTo(activity)
            override fun onActivityResumed(activity: Activity) {
                if (applied[activity]?.let { it != generation } == true) activity.recreate()
            }

            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun applyTo(activity: Activity) {
        // Leanback (TV) screens keep their own theme; they still resolve the atmosphere attributes from its parent
        if (activity.javaClass.name.contains(".tv.")) return
        applied[activity] = generation
        activity.theme.applyStyle(atmosphere.overlay, true)
        accent.overlay.takeIf { it != 0 }?.let { activity.theme.applyStyle(it, true) }
        if (immersive(activity)) return
        activity.window.setBackgroundDrawable(AmbientDrawable.from(activity))
    }

    // The player and the readers draw their own dark canvas edge to edge
    private fun immersive(activity: Activity) = activity.javaClass.simpleName.let {
        it == "ExoplayerView" || it == "MangaReaderActivity" || it == "NovelReaderActivity"
    }

    // ─── Atmosphere ───

    var autoAtmosphere: Boolean
        get() = prefs.getBoolean(AUTO_ATMOSPHERE, true)
        set(value) {
            if (value == autoAtmosphere) return
            // Turning rotation off keeps what is on screen instead of jumping to an old manual choice
            if (!value) prefs.edit().putString(ATMOSPHERE, atmosphere.key).apply()
            prefs.edit().putBoolean(AUTO_ATMOSPHERE, value).apply()
            sessionAtmosphere = null
            changed()
        }

    /** The atmosphere in effect. Setting it pins that atmosphere and turns the daily rotation off */
    var atmosphere: Atmosphere
        get() = sessionAtmosphere ?: resolveAtmosphere().also { sessionAtmosphere = it }
        set(value) {
            prefs.edit().putString(ATMOSPHERE, value.key).putBoolean(AUTO_ATMOSPHERE, false)
                .putInt(PICKS + value.key, prefs.getInt(PICKS + value.key, 0) + 1).apply()
            if (sessionAtmosphere == value) return
            sessionAtmosphere = value
            changed()
        }

    private fun today(): Int {
        val now = System.currentTimeMillis()
        return ((now + TimeZone.getDefault().getOffset(now)) / 86_400_000L).toInt()
    }

    private fun resolveAtmosphere(): Atmosphere {
        val pinned = Atmosphere.of(prefs.getString(ATMOSPHERE, null))
        if (!autoAtmosphere) return pinned ?: Atmosphere.MIDNIGHT
        val day = today()
        val previous = Atmosphere.of(prefs.getString(DAY_ATMOSPHERE, null))
        if (prefs.getInt(DAY, -1) == day && previous != null) return previous

        // A new day: never yesterday's atmosphere again. The day seeds the pick, so it is the same however often
        // the app is opened today. The hour of the day's first opening and the atmospheres the user has chosen
        // by hand before lean the odds without deciding them
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val evening = hour >= 19 || hour < 5
        val morning = hour in 5..11
        val candidates = Atmosphere.values().filter { it != previous }
        val weights = candidates.map {
            var w = 10 + 4 * prefs.getInt(PICKS + it.key, 0).coerceAtMost(5)
            if (evening && (it == Atmosphere.MIDNIGHT || it == Atmosphere.OBSIDIAN || it == Atmosphere.AURORA)) w += 8
            if (morning && (it == Atmosphere.MIST || it == Atmosphere.EDITORIAL || it == Atmosphere.OCEAN)) w += 8
            if (!evening && !morning && it == Atmosphere.SUNSET) w += 8
            w
        }
        val picked = candidates[weightedIndex(weights, Random(day * 2654435761L))]
        prefs.edit().putInt(DAY, day).putString(DAY_ATMOSPHERE, picked.key).apply()
        return picked
    }

    private fun weightedIndex(weights: List<Int>, random: Random): Int {
        var roll = random.nextInt(weights.sum().coerceAtLeast(1))
        weights.forEachIndexed { i, w ->
            roll -= w
            if (roll < 0) return i
        }
        return weights.lastIndex
    }

    var accent: Accent
        get() = Accent.of(prefs.getString(ACCENT, null))
        set(value) {
            if (value == accent) return
            prefs.edit().putString(ACCENT, value.key).apply()
            changed()
        }

    /** [GLASS_SOLID], [GLASS_BALANCED] or [GLASS_CLEAR]: how see-through floating glass is */
    var glassIntensity: Int
        get() = prefs.getInt(GLASS, GLASS_BALANCED)
        set(value) {
            if (value == glassIntensity) return
            prefs.edit().putInt(GLASS, value).apply()
            changed()
        }

    /** Ambient light behind the content. Off leaves the atmosphere's flat background colour */
    var backgroundEffects: Boolean
        get() = prefs.getBoolean(BACKGROUND, true)
        set(value) {
            if (value == backgroundEffects) return
            prefs.edit().putBoolean(BACKGROUND, value).apply()
            changed()
        }

    var motionEffects: Boolean
        get() = prefs.getBoolean(MOTION, true)
        set(value) = prefs.edit().putBoolean(MOTION, value).apply()

    /** Whether decorative motion (parallax, ambient shifts, indicator slides) should run: the user's switch and the system's */
    fun motionEnabled(context: Context): Boolean = motionEffects &&
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

    private fun changed() {
        generation++
    }

    // ─── Home composition ───

    var autoHome: Boolean
        get() = prefs.getBoolean(AUTO_HOME, true)
        set(value) {
            if (!value) prefs.edit().putString(HOME, (sessionHome ?: HomeLayout.CINEMATIC).key).apply()
            prefs.edit().putBoolean(AUTO_HOME, value).apply()
            sessionHome = null
        }

    /** The pinned composition, or null while Home rotates on its own */
    var pinnedHome: HomeLayout?
        get() = if (autoHome) null else HomeLayout.of(prefs.getString(HOME, null)) ?: HomeLayout.CINEMATIC
        set(value) {
            prefs.edit().putBoolean(AUTO_HOME, value == null).putString(HOME, value?.key).apply()
            sessionHome = null
        }

    /** The composition Home showed last, for previews */
    val currentHome: HomeLayout get() = pinnedHome ?: sessionHome ?: HomeLayout.of(prefs.getString(LAST_HOME, null)) ?: HomeLayout.CINEMATIC

    private fun HomeLayout.fits(content: HomeContent) = when (this) {
        HomeLayout.CONTINUE  -> content.hasContinue
        HomeLayout.FOR_YOU   -> content.hasRecommendations
        HomeLayout.DISCOVERY -> content.hasDiscovery
        else                 -> true
    }

    /**
     * The composition for this session, chosen the first time Home has its content and kept until the process
     * ends. Only compositions the available content can fill are considered, the one used last time is skipped
     * when there is another, and what the user has been doing leans the odds
     */
    fun homeLayout(content: HomeContent): HomeLayout {
        pinnedHome?.let { return if (it.fits(content)) it else HomeLayout.CINEMATIC }
        sessionHome?.let { if (it.fits(content)) return it }
        val last = HomeLayout.of(prefs.getString(LAST_HOME, null))
        val fitting = HomeLayout.values().filter { it.fits(content) }
        val candidates = fitting.filter { it != last }.ifEmpty { fitting }
        val watched = prefs.getInt(WATCHED, 0)
        val read = prefs.getInt(READ, 0)
        val weights = candidates.map {
            when (it) {
                // Someone in the middle of something most likely came back for it
                HomeLayout.CONTINUE  -> if (watched + read > 3) 18 else 12
                HomeLayout.FOR_YOU   -> 12
                // New users, with little history, get more to explore
                HomeLayout.DISCOVERY -> if (watched + read < 6) 16 else 9
                HomeLayout.ARTWORK   -> if (read > watched) 14 else 10
                else                 -> 10
            }
        }
        val picked = candidates[weightedIndex(weights, Random(today() * 31L + launch))]
        sessionHome = picked
        prefs.edit().putString(LAST_HOME, picked.key).apply()
        return picked
    }

    /** Bumped when the Home layout preference changes; Home recomposes when it next comes to the front */
    var homeGeneration = 0
        private set

    fun homeChanged() {
        homeGeneration++
    }

    // ─── Interaction history (counts only, kept on the device) ───

    fun recordOpened(anime: Boolean) {
        val key = if (anime) WATCHED else READ
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }

    var lastTab: Int
        get() = prefs.getInt(LAST_TAB, -1)
        set(value) = prefs.edit().putInt(LAST_TAB, value).apply()

    /** Forgets the interaction history and today's automatic choices */
    fun resetHistory() {
        prefs.edit().remove(WATCHED).remove(READ).remove(LAST_TAB).remove(LAST_HOME).remove(DAY).remove(DAY_ATMOSPHERE).apply {
            Atmosphere.values().forEach { remove(PICKS + it.key) }
        }.apply()
    }
}

/** A colour from the current theme, e.g. `themeColor(R.attr.kanataBackground)` */
@ColorInt
fun Context.themeColor(@AttrRes attr: Int): Int {
    val value = TypedValue()
    return if (theme.resolveAttribute(attr, value, true)) {
        if (value.resourceId != 0 && value.type !in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT)
            androidx.core.content.ContextCompat.getColor(this, value.resourceId)
        else value.data
    } else 0
}

fun Context.themeInt(@AttrRes attr: Int, default: Int = 0): Int {
    val value = TypedValue()
    return if (theme.resolveAttribute(attr, value, true)) value.data else default
}
